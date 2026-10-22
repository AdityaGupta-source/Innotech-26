# Security policy

## Reporting a vulnerability

Do not open a public issue for a suspected vulnerability. Contact the project maintainers privately with a description, reproduction steps, affected component, and any suggested mitigation.

## Project rules

- Provider API keys and database credentials belong only in backend environment variables or a managed secret store.
- The Android app may contain a public backend URL, but it must not contain Gemini/provider credentials.
- Production API traffic must use HTTPS.
- Redact product images, seller documents, tokens, and personal data from logs and screenshots.
- Keep `.env.example` limited to variable names and safe development defaults.
