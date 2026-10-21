# Local setup

## Android

Use Android Studio with a recent Android SDK matching `compileSdk = 35`. Configure `local.properties` locally; it is intentionally ignored. Build with `gradlew.bat :app:assembleDebug` on Windows or `./gradlew :app:assembleDebug` on macOS/Linux.

## Backend

The backend targets Python 3.11+ and uses the `pyproject.toml` in `backend/`. Install development dependencies with `python -m pip install -e ".[dev]"` from that directory. Copy `.env.example` to `.env` and keep the copy untracked.

## Local API endpoint

The Android emulator reaches a backend running on the host machine through `http://10.0.2.2:8000`. This exception is allowed only for emulator development; deployed endpoints must use HTTPS.
