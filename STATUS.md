# Scamurai — Build Status

What is built, what is partial, and what is still to do. The product scope itself lives in
[Scamurai_Project_Memory.md](Scamurai_Project_Memory.md); this file only tracks progress against it.

_Last updated: 2026-11-25_

## Active scope

| # | Feature | Status | Where |
|---|---------|--------|-------|
| 1 | AI Product Authenticity Checker | ✅ Built | `app/.../feature/productcheck`, `backend/app/api/routes/{analysis,authenticity,authenticity_chat}.py`, `backend/app/rag` |
| 2 | Offline Shield | ✅ Built | `app/.../feature/offline` |
| 3 | AI Trip Planner | 🟡 First version built | `app/.../feature/trip`, `backend/app/api/routes/trips.py`, `backend/app/services/trip_planner.py` |
| 4 | Emergency & Police Assistance | 🟡 First version built | `app/.../feature/emergency` |
| — | Auth (JWT) + Neon database | ✅ Backend built, ❌ no Android login screen | `backend/app/api/routes/auth.py`, `backend/migrations` |

### 1. Product Authenticity Checker — built
- Android launchpad with product photo, claims, and evidence upload.
- Backend `/analyze` endpoint and AI verification chat that checks answers against stored regulatory reference material (GI, BIS, Silk Mark, FSSAI).
- Multi-model Gemini fallback; model-only "verified" results are downgraded to "unverified".

### 2. Offline Shield — built
- Destination region detection (GPS or manual), offline OSM map tile download, safety markers.
- On-device ML Kit translation with voice input/output, hourly background sync.
- Shows the trip saved from the Trip Planner (itinerary, selected places, booking documents).

### 3. AI Trip Planner — first version
Built:
- Form: destination, start date, days, budget, travellers, stay type, interests, food, transport, notes.
- Backend `POST /api/v1/trips/plan`: the budget split (accommodation / food / transport /
  activities / emergency reserve) is calculated by the server, not the AI. The response
  includes over-budget warnings with suggested alternatives.
- AI-suggested stays, food, attractions, transport, and a day-by-day itinerary. Every price is
  labelled as an **AI estimate, not a live quote**.
- Booking links are search links (Google Maps / web search) built by the server, never URLs
  invented by the AI.
- If the AI is unavailable, the server returns a template plan that names no places and is
  labelled as such, instead of failing.
- Select items, attach booking confirmations/tickets from the phone, and finalize the trip into
  Offline Shield (stored on the device).

Still to do:
- Real place/price data from a permitted places API or partner (spec: do not rely on LLM data alone).
- Saving trips to the backend `trips` tables (needs Android login first).
- Pre-downloading the offline map for the trip destination when it is finalized.

### 4. Emergency & Police Assistance — first version
Built:
- One-tap **Call 112** (opens the dialer; the app never claims a call was made).
- National helplines (police, ambulance, women, child, tourist, cyber crime, consumer).
- Police stations from the downloaded Offline Shield region, plus "find nearby police station" via the maps app.
- Plain-language guide: consumer grievance vs police complaint vs FIR, with official portals.
- Demo e-FIR workflow: details → review → explicit demo confirmation → simulated
  `DEMO-#####` reference. It is labelled as a demo at every step, sends nothing, and the
  report is kept only on the phone (copy/share/delete).

Still to do:
- Live police-station discovery from a reliable data source.
- Evidence photo attachments on incident reports (currently text notes only, for privacy).

### Fixed along the way
- The shared Gemini call (`generate_content_with_fallback`) awaited `generate_content_async`
  while the SDK was set up with `transport="rest"`. That combination fails, so every model in
  the fallback list errored. Product analysis and verification chat were affected too, not just
  the trip planner. The REST call now runs in a worker thread.

### Cross-cutting — still to do
- Android login/registration screen wired to the existing JWT backend (the Profile tab was removed until this exists).
- End-to-end integration testing and polish across all four features (roadmap step 6).
- Saving authenticity reports locally for offline viewing.

## Future features (not to be built yet)
5. Auto-Rickshaw Fare Detection · 6. Restaurant Bill / Overcharging Detection ·
7. Smartwatch Integration · 8. Community Reviews and Travel-Safety Points.

The home screen still advertises "Bill Check" and "Auto Fare Check" cards; those link to
existing screens and are placeholders for future features 5–6.
