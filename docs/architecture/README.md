# Architecture overview

Scamurai is intentionally laid out as a client/API monorepo:

```text
Android app  ──HTTPS──>  Backend API  ──>  AI providers / trusted sources
                              │
                              └──> database and background workers (future)
```

## Boundaries

- **Android (`app/`)** owns presentation, local media selection, user input, and rendering an assessment.
- **Backend (`backend/`)** owns authentication, validation, provider credentials, trusted-source checks, rate limiting, persistence, and the stable API contract.
- **Infrastructure (`infra/`)** owns deployment-specific concerns rather than application logic.
- **Docs (`docs/`)** records contracts and decisions so future contributors do not have to infer them from implementation details.

The initial backend is deliberately small: a health endpoint and configuration foundation are implemented; the remaining directories are reserved for the product-analysis domain, database, provider integrations, and asynchronous work.

## Inspiration

This layout follows patterns used by well-maintained public projects rather than treating a hackathon repository as a single source folder:

- [FastAPI full-stack template](https://github.com/fastapi/full-stack-fastapi-template) separates the backend, tests, scripts, environment configuration, Docker/Compose, and GitHub automation.
- [Android architecture samples](https://github.com/android/architecture-samples) demonstrate feature-oriented Android code with distinct UI, domain/data boundaries, and unit/instrumented test locations.

We are using those principles without copying framework-specific code that the project does not need yet.
