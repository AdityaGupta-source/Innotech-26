# Offline Shield

Offline Shield keeps safety information, maps and translation working without a network.

## What works offline
- Destination region data bundled in the app: police posts, help desks, hospitals, scam
  advisories and emergency contacts for 10 tourist regions plus all-India essentials.
- Street map tiles for a region, once downloaded (OpenStreetMap via osmdroid).
- On-device translation for downloaded ML Kit language packs, with voice input/output.
- The trip saved from the Trip Planner, saved product checks, and the SOS tab.
- A 112 action opens the dialer; Scamurai does not claim that a call succeeded.

The app does not claim live maps, live prices, or fresh authenticity verification while offline.

## Delta sync (every 4 hours)

The safety data bundled in the app is **version 0** of each region pack. The backend keeps a
change log on top of it, and phones download only what changed.

```
GET /api/v1/offline/packs                          -> latest version of every region
GET /api/v1/offline/packs/{region}/changes?since=N -> only items changed after version N
```

- **When:** a WorkManager job runs every 4 hours, but only with internet. If 4 hours pass while
  the phone is offline, the overdue job runs as soon as a connection returns. Opening the app
  also queues a catch-up sync if the last successful one is older than 4 hours.
- **What is downloaded:** one small version list, then only the changed items for regions whose
  version moved: the active region, regions with a downloaded map, and all-India.
- **Never re-downloaded:** map tiles and language packs.
- **Safe updates:** a batch of changes is validated and saved in a single write together with its
  new version. If anything fails, the previous data stays as it was.
- **Server reset:** if a phone reports a version newer than the server's, the server returns the
  full change list with `reset: true` and the phone rebuilds from the bundled data.

### Publishing a change

Edit `backend/app/data/offline_pack_changes.json`, then deploy:

1. Add an item to the region's `items` with `version` = the region's current version + 1.
2. Set the region's `version` to that number. Several items may share one version.
3. Item ids:
   - Change a bundled marker: `marker:<slug of its title>`. The slug is lowercase, with every
     run of other characters replaced by `-` (e.g. `marker:golden-temple-police-booth`).
   - Change a bundled advisory or contact: `advisory:<n>` / `contact:<n>` (0-based position).
   - Add something new: any new unique id.
4. Remove an item with `"deleted": true`.

```json
{
  "id": "marker:jaipur-junction-railway-police",
  "kind": "marker",
  "version": 1,
  "data": {"title": "Jaipur Junction Railway Police", "description": "Platform 1, new helpdesk",
           "latitude": 26.9196, "longitude": 75.7878, "type": "police"}
}
```

Only publish information from a reliable, official source. The backend tests check that the
file is valid, so a broken change log fails CI before it can be deployed.
