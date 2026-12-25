# Security Policy

## Supported versions

Only the latest published release receives security fixes. The current supported release is v0.16.3. If you find a problem in an older release, please upgrade to the latest release first and report against that version if it still reproduces.

## Reporting a vulnerability

Please report vulnerabilities privately through GitHub Private Vulnerability Reporting:

https://github.com/Chandrasen74/friday/security/advisories/new

Do not open a public issue for a security vulnerability. There is no monitored personal email address for security reports; use the GitHub form above.

When reporting, include:

- Affected app version (and versionCode if known)
- Device model and Android version
- Steps to reproduce, and the impact you observed

Redact secrets and personal data before reporting: remove API keys, endpoint URLs with credentials, personal chat content, keystore material, and anything from backups or exports that identifies you or other people. If a log or screenshot contains an API key, do not attach it; describe the redacted symptom instead.

## What to expect

F.R.I.D.A.Y is maintained by an individual developer, so there is no guaranteed response time and no bug bounty. Reports are handled on a best-effort basis:

1. The report is acknowledged and assessed.
2. Confirmed issues are fixed in the latest release line and described in the release notes (without exploit details that would endanger unpatched users).
3. Reporters are credited in the advisory if they wish.

Please allow reasonable time for a fix before disclosing details publicly.

## Scope notes

- API keys are encrypted at rest with an Android Keystore AES-256-GCM key, and only ciphertext is stored in the `friday_api` prefs file, which is excluded from Android backup and device transfer. A rooted device or a device with an unlocked bootloader should be treated as outside the app security boundary.
- Remote API mode sends chat content to the endpoint you configure. Provider-side handling of that content is the provider's responsibility (see [PRIVACY.md](PRIVACY.md)).
- Bundled model files are data files loaded by the LiteRT-LM runtime. Reports involving malicious `.litertlm` files loaded from a user-supplied path are in scope for the loading path in this app, not for the upstream model publishers.

## Public issues

Non-security bugs can be reported as normal GitHub issues. Keep secrets and personal data out of public issues and screenshots.
