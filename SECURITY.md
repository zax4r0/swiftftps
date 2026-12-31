# Security Policy

Security is a core design goal of **SwiftFTPS**. Both server and client enforce strict Explicit FTPS over TLS 1.3 (with TLS 1.2 fallback), refuse plaintext credentials and unencrypted data transfers, and pin server certificates using Trust-On-First-Use (TOFU).

---

## Supported Versions

| Version | Supported |
| ------- | --------- |
| `1.1.x` | Yes       |
| `< 1.1` | No        |

---

## Security Architecture Summary

- **Mandatory Explicit TLS (`AUTH TLS`)**: Plaintext `USER`/`PASS` attempts are rejected with `534 Policy requires AUTH TLS`.
- **Mandatory Encrypted Data Channel (`PROT P`)**: Unencrypted data transfers are rejected with `522 Policy requires PROT P`.
- **Per-Device ECDSA P-256 Certificate**: Generated locally on-device using Bouncy Castle and stored in app-private storage (`PKCS12`).
- **TOFU Certificate Pinning**: The client verifies the server's leaf certificate SHA-256 fingerprint on every connection after first trust. Any mismatch aborts the handshake.
- **1-Tap Pairing Approval (`XPAIR`)**: Nearby pairing requests always occur inside the TLS tunnel and require explicit user confirmation on the server device.
- **Scoped Folder Sharing**: Uses Android's Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`), defaults to read-only access, and validates path traversal boundaries.

---

## Reporting a Vulnerability

If you discover a security vulnerability in SwiftFTPS, please **do not** disclose it in a public GitHub issue.

Instead, report it privately using **[GitHub Security Advisories](https://github.com/zax4r0/swiftftps/security/advisories/new)**.

Please include:

1. A clear description of the vulnerability and its potential impact.
2. Steps to reproduce or a proof of concept.
3. Affected version(s) and Android OS version.
4. Any suggested fix or mitigation, if you have one.

We will acknowledge receipt within 72 hours and work with you to verify, fix, and coordinate disclosure.
