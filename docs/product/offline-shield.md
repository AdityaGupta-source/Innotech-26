# Offline Shield foundation

The current Android Offline Shield is intentionally honest about what can work without a
network connection:

- Core safety guidance is packaged in the app.
- Optional destination-pack metadata is stored locally with `SharedPreferences`.
- A 112 action opens the device dialer; Scamurai does not claim that a call succeeded.
- The demo incident-report flow generates a local `DEMO-#####` reference and explicitly does
  not submit a police complaint or FIR.
- The app does not claim live maps, live place information, live prices, or live authenticity
  verification while offline.

This is a foundation, not a map engine. A future pack downloader must use atomic downloads,
validate a replacement before activation, and preserve the last working pack if an update fails.
Map and routing data must be added only after licensing and storage requirements are confirmed.
