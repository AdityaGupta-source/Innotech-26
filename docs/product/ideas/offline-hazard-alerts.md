# Idea: hazard alerts when the user has no internet

_Status: brainstorm, not planned or built. Raised 2026-11-25 (teacher's question)._

## The problem

A user travels somewhere without internet and a landslide (or flood, road closure, etc.)
happens. Scamurai normally learns about events over the network, so how can the user be warned?

**Honest limit:** no app can learn about an event that happens after the phone has lost *all*
signal. The useful question is what still reaches the phone, and what we can do in advance.

## Options

### 1. Use channels that work without mobile data
- **Cell Broadcast:** India's government Cell Broadcast Alert System (NDMA + DoT, built by
  C-DOT, tested nationwide in 2023) sends alerts to every phone near the affected towers. It
  needs a tower, not data, and the phone's system shows it, not our app.
  - Scamurai cannot send these; only authorities can.
  - We can explain in the app that these alerts exist.
- **SMS fallback:** SMS works on weak 2G where data does not. NDMA's SACHET already sends SMS
  alerts by area. Scamurai version:
  - With consent, store the phone number + itinerary.
  - When a hazard is near the route, send an SMS.
  - Needs a paid SMS gateway and careful privacy and consent handling.

### 2. Predict risk before connectivity is lost (offline-first)
- Add landslide susceptibility zones to the offline pack (Geological Survey of India national
  landslide susceptibility mapping).
- Download IMD district rainfall warnings for the trip dates.
- Offline, combine them: "You are in a high landslide-risk zone and heavy rain was forecast
  today. Avoid this road after dark and tell someone your route."
- This must be presented as a **risk warning**, never as confirmation that a landslide happened.

### 3. Grab urgent alerts the moment any signal appears
- Builds on the existing delta sync, which already runs as soon as the network returns.
- Split hazard alerts into a tiny, top-priority endpoint fetched first, so a few seconds of weak
  signal is enough.
- Could run as WorkManager expedited work.

### 4. Phone-to-phone relay (mesh)
- Use Bluetooth / Wi-Fi Direct (Google Nearby Connections) to pass a received alert to
  nearby phones running Scamurai, which pass it on further.
- Helps in crowded places (stuck bus, village). Coverage is not guaranteed.
- Needs signed alerts so fake warnings cannot spread.

### 5. Flip it: help others find the user
- **Check-in timer:** the user sets an expected arrival time. If they do not check in, the
  app alerts their trusted contact via the next available signal, or SMS.
- Shared itinerary and last known location (we already have "Share trip") help rescuers.

### 6. Satellite (future)
- Some newer phones support emergency satellite messaging.
- ISRO's NavIC can broadcast short disaster alerts (already used for fishermen), but most
  phones cannot receive NavIC messages yet.

## Suggested pitch
Scamurai cannot know about a landslide with zero signal, so it:
1. downloads risk data (landslide zones + rain warnings) before the trip,
2. warns the user offline when they are in a risky zone on a risky day,
3. grabs urgent alerts the instant any signal appears, with SMS as a backup,
4. relays alerts phone to phone, and
5. tells a trusted contact if the user goes quiet.

Real-time warnings in a total dead zone rely on government Cell Broadcast, which needs no app.

## Feasibility for us
| Option | Effort | Notes |
|---|---|---|
| 2. Offline risk warning | Medium | Needs GSI zone data in a usable format + IMD warnings source |
| 3. Priority alert sync | Low | Extends the existing delta sync |
| 5. Check-in timer | Low–Medium | Local timer + share/SMS to trusted contact |
| 1. SMS fallback | Medium | Paid SMS gateway, consent, phone numbers |
| 4. Mesh relay | High | Nearby Connections, battery, signed alerts |
| 6. Satellite | Not feasible yet | Hardware and regulatory limits |

## Open questions
- Which official sources can we legally reuse for landslide zones and live hazard events?
- How do we avoid alarm fatigue (too many risk warnings)?
- How do we stop fake alerts in the mesh relay?
- What consent and retention rules apply if we store phone numbers and itineraries?
