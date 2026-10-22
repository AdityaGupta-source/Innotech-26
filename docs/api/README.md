# API contract

The API is versioned under `/api/v1`.

## Public endpoints

- `GET /api/v1/health` — service health.
- `POST /api/v1/analyze` — Android product-checker compatibility endpoint.

The compatibility endpoint accepts the camelCase payload emitted by
`BackendProductAnalysisService` and returns `overallAssessment`, claim-level observations,
evidence limitations, seller questions, and next steps. It never reports an independent
verification unless a trusted-source integration is added and explicitly supports it.

## Authenticated endpoints

- `POST /api/v1/auth/register`
- `POST /api/v1/auth/login`
- `POST /api/v1/auth/refresh`
- `POST /api/v1/auth/logout`
- `GET /api/v1/auth/me`
- `POST /api/v1/authenticity/sessions`
- `GET /api/v1/authenticity/sessions`
- `GET /api/v1/authenticity/sessions/{session_id}`
- `POST /api/v1/authenticity/sessions/{session_id}/evidence`
- `POST /api/v1/authenticity/sessions/{session_id}/analyze`
- `GET /api/v1/authenticity/sessions/{session_id}/questions`

Persisted endpoints require a Bearer access token and a configured `DATABASE_URL`. The
analysis endpoint requires `GEMINI_API_KEY`; failures are returned as `503` without exposing
provider credentials or raw provider errors.
