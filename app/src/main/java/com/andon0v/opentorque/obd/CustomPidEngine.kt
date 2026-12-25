package com.andon0v.opentorque.obd

import java.util.Locale

data class CustomPidDefinition(
    val id: String,
    val name: String,
    val mode: String = "01",
    val pid: String,
    val txHeader: String? = null,
    val byteCount: Int = 1,
    val unit: String = "",
    val formula: String
)

/**
 * Pure Kotlin validator for user-supplied custom PID definitions.
 */
object CustomPidValidator {

    private val HEX_REGEX = Regex("^[0-9A-Fa-f]+$")
    private val ID_REGEX = Regex("^[A-Za-z0-9_\\-]+$")

    fun validate(definition: CustomPidDefinition): List<String> {
        val errors = mutableListOf<String>()

        if (definition.id.isBlank() || !ID_REGEX.matches(definition.id)) {
            errors.add("Invalid id '${definition.id}' (use letters, digits, '-' or '_').")
        }
        if (definition.name.isBlank()) {
            errors.add("Name must not be blank.")
        }

        val mode = definition.mode.trim().uppercase(Locale.US)
        if (mode.length != 2 || !HEX_REGEX.matches(mode)) {
            errors.add("Mode must be 2 hex digits (e.g., '01' or '22').")
        }

        val pid = definition.pid.trim().uppercase(Locale.US)
        if ((pid.length != 2 && pid.length != 4) || !HEX_REGEX.matches(pid)) {
            errors.add("PID must be 2 or 4 hex digits (e.g., '0C' or '2200').")
        }

        val header = definition.txHeader?.trim()?.takeIf { it.isNotEmpty() }
        if (header != null && ((header.length != 3 && header.length != 8) || !HEX_REGEX.matches(header))) {
            errors.add("TX header must be 3 (11-bit CAN) or 8 (29-bit CAN) hex digits.")
        }

        if (definition.byteCount !in 1..4) {
            errors.add("byteCount must be between 1 and 4.")
        }

        if (definition.formula.isBlank()) {
            errors.add("Formula must not be blank.")
        } else {
            val parseError = CustomPidEvaluator.validateExpression(
                expression = definition.formula,
                byteCount = definition.byteCount.coerceIn(1, 4)
            )
            if (parseError != null) {
                errors.add("Invalid formula: $parseError")
            }
        }

        return errors
    }
}

/**
 * Safe recursive-descent arithmetic expression evaluator for custom PID scaling.
 * Supports only byte variables (`A`..`D`), numeric literals, `+`, `-`, `*`, `/`, and parentheses.
 * Uses zero reflection or code execution.
 */
object CustomPidEvaluator {

    private val ALLOWED_VARS = listOf('A', 'B', 'C', 'D')

    fun validateExpression(expression: String, byteCount: Int): String? {
        return try {
            val parser = ExpressionParser(expression, bytes = null, maxBytes = byteCount)
            parser.parseExpression()
            parser.expectEnd()
            null
        } catch (e: IllegalArgumentException) {
            e.message ?: "Syntax error"
        }
    }

    fun evaluate(expression: String, bytes: List<Int>): Double? {
        if (bytes.isEmpty() || expression.isBlank()) return null
        return try {
            val parser = ExpressionParser(expression, bytes = bytes, maxBytes = bytes.size)
            val result = parser.parseExpression()
            parser.expectEnd()
            if (result.isFinite()) result else null
        } catch (_: Exception) {
            null
        }
    }

    private class ExpressionParser(
        private val input: String,
        private val bytes: List<Int>?,
        private val maxBytes: Int
    ) {
        private var pos = 0

        fun expectEnd() {
            skipWhitespace()
            if (pos < input.length) {
                throw IllegalArgumentException("Unexpected character '${input[pos]}' at position $pos")
            }
        }

        fun parseExpression(): Double {
            var value = parseTerm()
            while (true) {
                skipWhitespace()
                value = when {
                    match('+') -> value + parseTerm()
                    match('-') -> value - parseTerm()
                    else -> return value
                }
            }
        }

        private fun parseTerm(): Double {
            var value = parseFactor()
            while (true) {
                skipWhitespace()
                value = when {
                    match('*') -> value * parseFactor()
                    match('/') -> {
                        val divisor = parseFactor()
                        if (divisor == 0.0) {
                            if (bytes == null) 0.0 else throw ArithmeticException("Division by zero")
                        } else {
                            value / divisor
                        }
                    }
                    else -> return value
                }
            }
        }

        private fun parseFactor(): Double {
            skipWhitespace()
            if (match('+')) return parseFactor()
            if (match('-')) return -parseFactor()
            if (match('(')) {
                val inner = parseExpression()
                skipWhitespace()
                if (!match(')')) {
                    throw IllegalArgumentException("Missing closing parenthesis ')'")
                }
                return inner
            }

            if (pos >= input.length) {
                throw IllegalArgumentException("Unexpected end of expression")
            }

            val ch = input[pos]
            if (ch.isLetter()) {
                val upper = ch.uppercaseChar()
                pos++
                if (pos < input.length && input[pos].isLetterOrDigit()) {
                    throw IllegalArgumentException("Unsupported identifier near position ${pos - 1}")
                }
                val varIndex = ALLOWED_VARS.indexOf(upper)
                if (varIndex < 0) {
                    throw IllegalArgumentException("Unsupported variable '$ch' (allowed: A, B, C, D)")
                }
                if (varIndex >= maxBytes) {
                    throw IllegalArgumentException("Variable '$upper' exceeds byteCount=$maxBytes")
                }
                return (bytes?.getOrNull(varIndex) ?: 0).and(0xFF).toDouble()
            }

            if (ch.isDigit() || ch == '.') {
                val start = pos
                var seenDot = false
                while (pos < input.length && (input[pos].isDigit() || input[pos] == '.')) {
                    if (input[pos] == '.') {
                        if (seenDot) throw IllegalArgumentException("Invalid number literal at position $pos")
                        seenDot = true
                    }
                    pos++
                }
                val rawNum = input.substring(start, pos)
                return rawNum.toDoubleOrNull()
                    ?: throw IllegalArgumentException("Invalid number '$rawNum'")
            }

            throw IllegalArgumentException("Unsupported character '$ch' at position $pos")
        }

        private fun skipWhitespace() {
            while (pos < input.length && input[pos].isWhitespace()) {
                pos++
            }
        }

        private fun match(expected: Char): Boolean {
            if (pos < input.length && input[pos] == expected) {
                pos++
                return true
            }
            return false
        }
    }
}

/**
 * Pure Kotlin JSON encoder/decoder for [CustomPidDefinition] lists.
 * Zero Android or third-party JSON dependencies.
 */
object CustomPidJsonCodec {

    fun export(definitions: List<CustomPidDefinition>): String {
        if (definitions.isEmpty()) return "[]"
        return buildString {
            appendLine("[")
            definitions.forEachIndexed { index, def ->
                appendLine("  {")
                appendLine("""    "id": "${escape(def.id)}",""")
                appendLine("""    "name": "${escape(def.name)}",""")
                appendLine("""    "mode": "${escape(def.mode.uppercase(Locale.US))}",""")
                appendLine("""    "pid": "${escape(def.pid.uppercase(Locale.US))}",""")
                if (!def.txHeader.isNullOrBlank()) {
                    appendLine("""    "txHeader": "${escape(def.txHeader.uppercase(Locale.US))}",""")
                } else {
                    appendLine("""    "txHeader": null,""")
                }
                appendLine("""    "byteCount": ${def.byteCount},""")
                appendLine("""    "unit": "${escape(def.unit)}",""")
                appendLine("""    "formula": "${escape(def.formula)}"""")
                append("  }")
                if (index < definitions.lastIndex) append(',')
                appendLine()
            }
            append("]")
        }
    }

    fun import(json: String): Result<List<CustomPidDefinition>> {
        return runCatching {
            val parser = SimpleJsonParser(json)
            val root = parser.parseValue()
            parser.expectEnd()

            val array = root as? List<*>
                ?: throw IllegalArgumentException("Root JSON value must be an array of PID objects.")

            val defs = array.mapIndexed { idx, item ->
                val obj = item as? Map<*, *>
                    ?: throw IllegalArgumentException("Entry #$idx must be a JSON object.")

                val def = CustomPidDefinition(
                    id = obj.requireString("id", idx),
                    name = obj.requireString("name", idx),
                    mode = (obj["mode"] as? String) ?: "01",
                    pid = obj.requireString("pid", idx),
                    txHeader = obj["txHeader"] as? String,
                    byteCount = (obj["byteCount"] as? Number)?.toInt() ?: 1,
                    unit = (obj["unit"] as? String) ?: "",
                    formula = obj.requireString("formula", idx)
                )
                val errors = CustomPidValidator.validate(def)
                if (errors.isNotEmpty()) {
                    throw IllegalArgumentException("PID '${def.id}': ${errors.first()}")
                }
                def
            }
            defs
        }
    }

    private fun Map<*, *>.requireString(key: String, index: Int): String {
        val value = this[key] as? String
        if (value.isNullOrBlank()) {
            throw IllegalArgumentException("Entry #$index is missing required string '$key'.")
        }
        return value
    }

    private fun escape(text: String): String {
        return buildString {
            for (ch in text) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> append(ch)
                }
            }
        }
    }

    private class SimpleJsonParser(private val text: String) {
        private var pos = 0

        fun expectEnd() {
            skipWs()
            if (pos < text.length) {
                throw IllegalArgumentException("Unexpected trailing JSON character '${text[pos]}' at $pos")
            }
        }

        fun parseValue(): Any? {
            skipWs()
            if (pos >= text.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (text[pos]) {
                '[' -> parseArray()
                '{' -> parseObject()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected JSON token '${text[pos]}' at $pos")
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = mutableListOf<Any?>()
            skipWs()
            if (peek(']')) {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWs()
                when {
                    peek(',') -> pos++
                    peek(']') -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' in array at $pos")
                }
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWs()
                if (!peek('"')) throw IllegalArgumentException("Expected string key at $pos")
                val key = parseString()
                skipWs()
                if (!peek(':')) throw IllegalArgumentException("Expected ':' after key '$key' at $pos")
                pos++
                map[key] = parseValue()
                skipWs()
                when {
                    peek(',') -> pos++
                    peek('}') -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' in object at $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < text.length) {
                val ch = text[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= text.length) throw IllegalArgumentException("Unterminated escape")
                        val esc = text[pos++]
                        when (esc) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            else -> throw IllegalArgumentException("Unsupported escape '\\$esc'")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek('-')) pos++
            while (pos < text.length && text[pos].isDigit()) pos++
            var isFloat = false
            if (peek('.')) {
                isFloat = true
                pos++
                while (pos < text.length && text[pos].isDigit()) pos++
            }
            val raw = text.substring(start, pos)
            return if (isFloat) {
                raw.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid number '$raw'")
            } else {
                raw.toIntOrNull() ?: raw.toLongOrNull() ?: throw IllegalArgumentException("Invalid integer '$raw'")
            }
        }

        private fun parseLiteral(expected: String, value: Any?): Any? {
            if (!text.startsWith(expected, pos)) {
                throw IllegalArgumentException("Expected '$expected' at $pos")
            }
            pos += expected.length
            return value
        }

        private fun skipWs() {
            while (pos < text.length && text[pos].isWhitespace()) pos++
        }

        private fun peek(expected: Char): Boolean = pos < text.length && text[pos] == expected
    }
}
