# Contributing to Scamurai

## Workflow

1. Create a focused branch from the current default branch.
2. Keep Android, backend, infrastructure, and documentation changes separated when practical.
3. Do not commit API keys, `.env` files, signing material, `local.properties`, or generated build output.
4. Update the relevant documentation and tests with behavior changes.
5. Run the checks that apply to the area you changed before opening a pull request.

## Naming and ownership

- Android feature code belongs under `app/src/main/java/com/scamurai/app/feature`.
- Backend HTTP concerns belong under `backend/app/api`; business logic belongs under `backend/app/services`.
- External providers belong under `backend/app/integrations` and must be accessed through interfaces or service boundaries.
- Database entities and persistence code belong under `backend/app/models`, `backend/app/repositories`, and `backend/app/db`.
- Tests mirror the backend boundary under `backend/tests/unit` and `backend/tests/integration`.
- Architecture decisions belong in `docs/decisions`.

## Pull requests

A pull request should explain the user-facing change, include validation steps, call out configuration changes, and include screenshots for meaningful Android UI changes. Keep the title action-oriented and small enough to review in one sitting.
