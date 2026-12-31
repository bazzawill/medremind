# Security Policy

## Supported Versions

MedRemind is an Android and Wear OS medication reminder application that handles sensitive personal health and medication schedule data locally on the user's devices. Security updates are applied to the latest release line:

| Version | Supported          |
| ------- | ------------------ |
| 1.2.x   | :white_check_mark: |
| < 1.2.0 | :x:                |

## Reporting a Vulnerability

**Please do not report security vulnerabilities through public GitHub issues, discussions, or pull requests.**

Instead, please report vulnerabilities privately using **GitHub Private Vulnerability Reporting**:

1. Navigate to the [**Security Advisories**](https://github.com/bazzawill/medremind/security/advisories/new) page for `bazzawill/medremind`.
2. Click **"Report a vulnerability"** and include:
   - Affected module(s) (`:app`, `:wear`, `:shared`, or CI/CD workflows).
   - Android / Wear OS version and device model (if applicable).
   - Clear reproduction steps and security or patient-safety impact assessment.
   - Suggested remediation (optional).

### Response Targets

- **Initial Acknowledgment:** Within 48 hours of submission.
- **Triage & Severity Assessment:** Within 5 business days.
- **Remediation & Coordinated Disclosure:** Critical and High findings affecting patient medication data (PHI) confidentiality or alarm reliability are prioritized for immediate patching.

## Scope & Security Architecture Notes

- **Local-First Health Data:** User medication schedules and adherence logs are stored locally on the device (`Room` SQLite on phone and `SharedPreferences` cache on Wear OS) and synced exclusively over the paired Google Play Services Wearable Data Layer (`com.medremind.app`). No user health data is transmitted to external cloud servers.
- **External Network Surface:** Outbound network traffic is limited to read-only monthly synchronization of the public Australian Pharmaceutical Benefits Scheme (PBS) API v3 medication catalog (`https://data-api.health.gov.au/pbs/api/v3/items`). Note that the PBS API v3 subscription key used in `PbsApiClient` is the publicly published anonymous catalog key provided by the Australian Department of Health and Aged Care API Portal, not a private secret.
