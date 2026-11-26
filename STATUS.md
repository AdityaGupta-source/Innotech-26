# Scamurai — Build Status

What is built, what is partial, and what is still to do. The product scope itself lives in
[Scamurai_Project_Memory.md](Scamurai_Project_Memory.md); this file only tracks progress against it.

_Last updated: 2026-11-25_

## Active scope

| # | Feature | Status | Where |
|---|---------|--------|-------|
| 1 | AI Product Authenticity Checker | ✅ Built | `app/.../feature/productcheck`, `backend/app/api/routes/{analysis,authenticity,authenticity_chat}.py`, `backend/app/rag` |
| 2 | Offline Shield | ✅ Built | `app/.../feature/offline` |
| 3 | AI Trip Planner | ✅ Built (AI data only) | `app/.../feature/trip`, `backend/app/api/routes/trips.py`, `backend/app/services/trip_planner.py` |
| 4 | Emergency & Police Assistance | ✅ Built | `app/.../feature/emergency` |
| — | Accounts (JWT) + Neon database | ✅ Built | `app/.../feature/profile`, `backend/app/api/routes/auth.py`, `backend/migrations` |
| — | Home screen | ✅ Built | `app/.../feature/home` |

**Not yet tested on a phone or emulator.** Everything compiles and the backend tests pass,
but the Android screens have only been checked by building.

### 1. Product Authenticity Checker
- Android launchpad with product photo, claims, and evidence upload.
- Backend `/analyze` endpoint and AI verification chat that checks answers against stored regulatory reference material (GI, BIS, Silk Mark, FSSAI).
- Multi-model Gemini fallback; model-only "verified" results are downgraded to "unverified".
- **Save** button in the chat saves the check on the phone (text only, no photos, last 20 kept).
  Saved checks are listed on the launchpad and open offline, labelled "Saved copy from <date>.
  This was not checked again".

### 2. Offline Shield
- Destination region detection (GPS or manual), offline OSM map tile download, safety markers, scam advisories per region.
- On-device ML Kit translation with voice input/output.
- **Delta sync every 4 hours** (WorkManager, internet required; overdue syncs run as soon as the
  phone is back online, plus a catch-up check on app launch). Only changed police posts, scam
  alerts and contacts are downloaded from `GET /api/v1/offline/packs/{region}/changes?since=N`;
  maps and language packs are never re-downloaded. See [docs/product/offline-shield.md](docs/product/offline-shield.md).
  The server change log is empty for now, so no real updates have been published yet.
- Shows the trip saved from the Trip Planner (itinerary, selected places, booking documents).
- Picks up a region set by the Trip Planner when the tab is opened.

### 3. AI Trip Planner
- Form: destination, start date, days, budget, travellers, stay type, interests, food, transport, notes.
- Backend `POST /api/v1/trips/plan`: the server calculates the budget split itself, not the AI.
  Over-budget warnings come with suggested alternatives.
- AI-suggested stays, food, attractions, transport and a day-by-day itinerary, requested
  through Gemini JSON mode with a strict schema. Every price is labelled as an **AI estimate,
  not a live quote**. Booking links are search links built by the server.
- If the AI is unavailable, the server returns a labelled template plan that names no places.
- **Scam alerts** for the destination (from the curated Offline Shield regions).
- Select items, attach booking documents, and finalize. Finalizing saves the trip to
  Offline Shield and **downloads the destination pack**: it matches a curated region (or
  geocodes the place), downloads the street map, then the main local language for offline
  translation. Progress is shown on the saved-trip card.
- **Share trip** sends the itinerary through the phone's share sheet to someone the user picks.

Still to do:
- Real place/price data from a permitted places API or partner (spec: do not rely on LLM data alone).
- Syncing trips to the backend `trips` tables for signed-in users.

### 4. Emergency & Police Assistance
- One-tap **Call 112** (opens the dialer; the app never claims a call was made).
- **Help message**: prepares a text with the last known location for the user to send through
  any messaging app. The app never sends it and never claims it was sent.
- National helplines (police, ambulance, fire, women, child, tourist, cyber fraud, consumer).
- Police stations from the downloaded Offline Shield region, plus "find nearby police station" via the maps app.
- Plain-language guide: consumer grievance vs police complaint vs FIR, with official portals.
- Demo e-FIR workflow: details (with up to 5 **evidence photos**) → review → explicit demo
  confirmation → simulated `DEMO-#####` reference. It is labelled as a demo at every step and
  sends nothing. Reports and photos stay in app-private storage. They can be shared by the
  user (text + photos) and are deleted together.

Still to do:
- Live police-station discovery from a reliable data source.

### Accounts & profile
- Profile screen (opened from the home screen): sign in, create account, sign out, with
  automatic access-token refresh. Accounts are optional; every feature works without one.
- "Data on this phone" summary with one button to delete saved trips, checks and reports.
- Tokens are stored in app-private SharedPreferences (not encrypted; `allowBackup` is on).

### Home screen
- Built in code (old `home_content.xml` removed): the four features, the current trip,
  a quick Call 112 card, and a profile/sign-in button.

### Backend AI layer
- Uses the maintained `google-genai` SDK (replaced the deprecated `google-generativeai`).
- All calls use JSON mode; the trip planner also passes a response schema.
- The app pings `/health` on launch so a sleeping Render instance starts waking up early.

## Still to do (cross-cutting)
- Test every screen on a real device or emulator, and run a full user journey.
- UI redesign pass (planned next).
- Encrypt stored tokens and exclude private data from Android backups.
- Sync trips / reports to the account (needs backend endpoints for trips and incidents).

## Ideas to brainstorm
- [Hazard alerts without internet](docs/product/ideas/offline-hazard-alerts.md): how to warn
  a user about a landslide or similar event when they have no internet.

## Future features (not to be built yet)
5. Auto-Rickshaw Fare Detection · 6. Restaurant Bill / Overcharging Detection ·
7. Smartwatch Integration · 8. Community Reviews and Travel-Safety Points.
