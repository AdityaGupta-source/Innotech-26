# Scamurai

Scamurai is a hackathon project for safer travel and consumer protection. The current demo includes an AI-assisted product authenticity checker, an offline safety hub, and a clearly labelled local incident-report preparation flow. The repository is organized as a small monorepo so the Android client, AI-backed API, documentation, and delivery tooling can grow independently without becoming tangled.

## Repository map

```text
.
├── app/                  # Android application (Kotlin)
├── backend/              # Python/FastAPI API and AI orchestration boundary
├── docs/                 # Product, API, architecture, and decision records
├── infra/                # Deployment, container, and monitoring placeholders
├── scripts/              # Cross-project developer and CI helpers
├── .github/              # Pull request templates and future GitHub Actions
├── compose.yaml          # Local backend container entry point
└── CONTRIBUTING.md       # Team workflow and quality checks
```

The Android application keeps its current application ID (`com.scamurai.app`) while feature code is organized under `app/src/main/java/com/scamurai/app/feature`. The backend owns provider credentials and trusted-source integrations; secrets must never be placed in the Android app. Offline Shield intentionally stores lightweight guidance and demo metadata only; it does not claim to provide live maps or current verification while offline.

## Quick start

### Android client

Open the repository root in Android Studio, configure the local Android SDK, and run the `app` configuration. For a backend-enabled build, pass the API endpoint without committing it:

```text
./gradlew :app:assembleDebug -PAI_BACKEND_URL=https://your-backend.example/api/v1/analyze
```

On Windows use `gradlew.bat`. `local.properties`, build output, and local environment files are ignored by Git.

### Backend foundation

```text
cd backend
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# macOS/Linux: source .venv/bin/activate
python -m pip install -e ".[dev]"
cp .env.example .env       # PowerShell: Copy-Item .env.example .env
uvicorn app.main:app --reload
```

The backend exposes `GET /api/v1/health` plus the Android-compatible `POST /api/v1/analyze` product-analysis contract. Authenticated users can create persisted authenticity sessions under `/api/v1/authenticity`; account endpoints live under `/api/v1/auth`. Set `GEMINI_API_KEY` before calling analysis. Set `DATABASE_URL` and run `alembic upgrade head` before using account or persisted-session endpoints.

## Quality checks

```text
./gradlew :app:assembleDebug
./gradlew :app:lintDebug
cd backend && pytest
```

Before opening a pull request, keep credentials out of commits, update the relevant documentation, and verify that the Android client still starts when no backend URL is configured.
