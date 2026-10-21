# Scamurai backend

The backend is the security and integration boundary for Scamurai. It should receive product-analysis requests from the Android client, call AI/trusted-source providers without exposing their credentials, validate the result, and return a stable contract to clients.

## Layout

```text
backend/
├── app/
│   ├── api/             # HTTP routers, dependencies, and versioned endpoints
│   ├── core/            # settings, logging, security, and cross-cutting policy
│   ├── db/              # engine/session setup and migrations integration
│   ├── integrations/    # AI, product databases, and trusted-source clients
│   ├── models/          # persistence models
│   ├── repositories/    # persistence access boundaries
│   ├── schemas/         # request/response validation models
│   ├── services/        # product-analysis and domain use cases
│   ├── workers/         # future asynchronous jobs
│   └── main.py          # application composition root
├── migrations/          # future database migration files
├── scripts/             # backend-only operational helpers
└── tests/               # unit, integration, and fixtures
```

Empty future-facing directories contain `.gitkeep` intentionally so the architecture remains visible in Git.

## Run locally

```text
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# macOS/Linux: source .venv/bin/activate
python -m pip install -e ".[dev]"
cp .env.example .env
uvicorn app.main:app --reload
```

Health check: `GET http://127.0.0.1:8000/api/v1/health`.

## Implementation rules

- Keep provider keys and trusted verification credentials on the server.
- Validate all client input at the API boundary with schemas.
- Keep route handlers thin; put business rules in services.
- Add a unit test for domain validation and an integration test for each public route.
- Treat the API schema as a versioned contract with the Android client.
