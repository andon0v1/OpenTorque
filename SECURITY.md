# Security Policy

## Supported Versions

Security fixes are backported on a best-effort basis to the latest minor release line.

| Version | Supported |
| ------- | --------- |
| 0.5.x   | :white_check_mark: |
| 0.4.x   | :white_check_mark: |
| < 0.4   | :x: |

## Reporting a Vulnerability

Please **do not** report security vulnerabilities in public GitHub Issues or pull requests.

1. **Preferred (Private):** Use [GitHub Private Vulnerability Reporting](https://github.com/andon0v1/OpenTorque/security/advisories/new) if enabled on the repository.
2. **Fallback:** Open a minimal contact issue asking for a private channel without including exploit details, proof-of-concept payloads, or credentials.

### What to Include
- Affected version/tag or commit hash (e.g., `v0.5.0`)
- Transport/environment details (Android version, Classic SPP vs. BLE GATT, adapter model)
- Steps to reproduce or impact summary (for example, intent/FileProvider exposure, R8/backup leaks, or parser crashes)

### Response & Disclosure Expectations
- **Acknowledgment:** Within **7 days** of submission.
- **Status updates:** At least every **14 days** while triaging or fixing.
- **If accepted:** We will work on a fix, coordinate a patched release tag, and credit you (unless you prefer anonymity) once published.
- **If declined:** We will explain why (for example, out-of-scope, already fixed on `main`, or requires physical device access outside the threat model).
