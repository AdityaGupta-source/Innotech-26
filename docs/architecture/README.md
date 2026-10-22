# Architecture overview

Scamurai is intentionally laid out as a client/API monorepo:

```text
Android app  ──HTTPS──>  Backend API  ──>  AI providers / trusted sources
                              │
                              └──> database and background workers (future)
```

## Boundaries

- **Android (`app/`)** owns presentation, local media selection, user input, offline guidance-pack state, the emergency dialer handoff, and rendering assessments.
- **Backend (`backend/`)** owns authentication, validation, provider credentials, trusted-source checks, rate limiting, persistence, and the stable API contract.
- **Infrastructure (`infra/`)** owns deployment-specific concerns rather than application logic.
- **Docs (`docs/`)** records contracts and decisions so future contributors do not have to infer them from implementation details.

The backend now provides health, JWT account authentication, an Android-compatible product-analysis endpoint, and persisted authenticity sessions backed by PostgreSQL. The AI provider remains behind the backend boundary, and model-only observations are not exposed as independently verified facts. The Android app also has an Offline Shield foundation with local guidance packs, 112 dialer handoff, and a demo-only incident report workflow. Full offline maps, trip planning, trusted-source lookups, and background workers remain separate follow-on domains.

## Inspiration

This layout follows patterns used by well-maintained public projects rather than treating a hackathon repository as a single source folder:

- [FastAPI full-stack template](https://github.com/fastapi/full-stack-fastapi-template) separates the backend, tests, scripts, environment configuration, Docker/Compose, and GitHub automation.
- [Android architecture samples](https://github.com/android/architecture-samples) demonstrate feature-oriented Android code with distinct UI, domain/data boundaries, and unit/instrumented test locations.

We are using those principles without copying framework-specific code that the project does not need yet.
