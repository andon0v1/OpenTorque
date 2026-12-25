package com.andon0v.opentorque.transport

import java.util.UUID

/**
 * Known or dynamically discovered BLE GATT profile for an ELM327 serial bridge.
 */
data class BleGattProfile(
    val name: String,
    val serviceUuid: UUID,
    val notifyUuid: UUID,
    val writeUuid: UUID
)

/**
 * Pure Kotlin representation of a discovered GATT characteristic (zero Android imports).
 */
data class DiscoveredCharacteristic(
    val uuid: UUID,
    val canNotifyOrIndicate: Boolean,
    val canWrite: Boolean
)

/**
 * Pure Kotlin representation of a discovered GATT service (zero Android imports).
 */
data class DiscoveredService(
    val uuid: UUID,
    val characteristics: List<DiscoveredCharacteristic>
)

/**
 * Registry of common BLE 4.0 ELM327 UART GATT profiles with dynamic fallback discovery.
 */
object BleGattProfiles {

    val CLIENT_CHARACTERISTIC_CONFIG_UUID: UUID =
        UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

    // Standard SIG services to ignore during dynamic fallback discovery.
    private val IGNORED_STANDARD_SERVICES: Set<UUID> = setOf(
        UUID.fromString("00001800-0000-1000-8000-00805F9B34FB"), // Generic Access
        UUID.fromString("00001801-0000-1000-8000-00805F9B34FB"), // Generic Attribute
        UUID.fromString("0000180A-0000-1000-8000-00805F9B34FB"), // Device Information
        UUID.fromString("0000180F-0000-1000-8000-00805F9B34FB")  // Battery Service
    )

    val PROFILE_FFF0 = BleGattProfile(
        name = "ELM327 FFF0",
        serviceUuid = UUID.fromString("0000FFF0-0000-1000-8000-00805F9B34FB"),
        notifyUuid = UUID.fromString("0000FFF1-0000-1000-8000-00805F9B34FB"),
        writeUuid = UUID.fromString("0000FFF2-0000-1000-8000-00805F9B34FB")
    )

    val PROFILE_FFE0 = BleGattProfile(
        name = "ELM327 FFE0/FFE1",
        serviceUuid = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB"),
        notifyUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB"),
        writeUuid = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB")
    )

    val PROFILE_18F0 = BleGattProfile(
        name = "Vgate/OBD 18F0",
        serviceUuid = UUID.fromString("000018F0-0000-1000-8000-00805F9B34FB"),
        notifyUuid = UUID.fromString("00002AF0-0000-1000-8000-00805F9B34FB"),
        writeUuid = UUID.fromString("00002AF1-0000-1000-8000-00805F9B34FB")
    )

    val PROFILE_NORDIC_UART = BleGattProfile(
        name = "Nordic UART",
        serviceUuid = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E"),
        notifyUuid = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E"),
        writeUuid = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
    )

    val KNOWN_PROFILES: List<BleGattProfile> = listOf(
        PROFILE_FFF0,
        PROFILE_FFE0,
        PROFILE_18F0,
        PROFILE_NORDIC_UART
    )

    /**
     * Selects the best matching [BleGattProfile] for the given discovered GATT services.
     *
     * Tries [KNOWN_PROFILES] first (matching exact UUIDs, or allowing single-characteristic
     * bidirectional notify+write variants like `FFF1`). If none match, dynamically picks the
     * first non-standard service providing both a notify/indicate characteristic and a writable
     * characteristic.
     */
    fun selectProfile(services: List<DiscoveredService>): BleGattProfile? {
        for (known in KNOWN_PROFILES) {
            val service = services.firstOrNull { it.uuid == known.serviceUuid } ?: continue
            val notifyChar = service.characteristics.firstOrNull {
                it.uuid == known.notifyUuid && it.canNotifyOrIndicate
            }
            val writeChar = service.characteristics.firstOrNull {
                it.uuid == known.writeUuid && it.canWrite
            } ?: notifyChar?.takeIf { it.canWrite }

            if (notifyChar != null && writeChar != null) {
                return known.copy(
                    notifyUuid = notifyChar.uuid,
                    writeUuid = writeChar.uuid
                )
            }
        }

        // Dynamic fallback across custom/vendor services.
        for (service in services) {
            if (service.uuid in IGNORED_STANDARD_SERVICES) continue
            val notifyChar = service.characteristics.firstOrNull { it.canNotifyOrIndicate } ?: continue
            val writeChar = service.characteristics.firstOrNull {
                it.canWrite && it.uuid != notifyChar.uuid
            } ?: service.characteristics.firstOrNull { it.canWrite } ?: continue

            return BleGattProfile(
                name = "Dynamic (${service.uuid.toString().take(8).uppercase()})",
                serviceUuid = service.uuid,
                notifyUuid = notifyChar.uuid,
                writeUuid = writeChar.uuid
            )
        }

        return null
    }
}
