# OpenWatch RMW2501

Investigation of the Realme Watch 5 (RMW2501) as an open development platform. Brief: [Init.md](Init.md). Evidence gathered 2026-12-22.

## Screenshots

<table>
<tr>
<td align="center"><img src="docs/screenshots/today.png" width="200" alt="Steps, sleep and heart rate for the day"><br>Today</td>
<td align="center"><img src="docs/screenshots/sleep.png" width="200" alt="Sleep stages for one night"><br>Sleep</td>
<td align="center"><img src="docs/screenshots/workouts.png" width="200" alt="List of recorded workouts"><br>Workouts</td>
<td align="center"><img src="docs/screenshots/directions.png" width="200" alt="Next turn from Google Maps: left in 200 m"><br>Directions</td>
</tr>
<tr>
<td align="center"><img src="docs/screenshots/photo-face.png" width="200" alt="Making a watch face from a photo"><br>Photo face</td>
<td align="center"><img src="docs/screenshots/music.png" width="200" alt="Playing a song stored on the phone"><br>Music player</td>
<td align="center"><img src="docs/screenshots/calls.png" width="200" alt="Recent calls"><br>Phone</td>
<td align="center"><img src="docs/screenshots/battery.png" width="200" alt="Watch battery over 7 days"><br>Battery</td>
</tr>
</table>

Taken on a simulated phone with made-up data.

## Final feasibility assessment

**A useful custom ecosystem is achievable now, from the phone side. A custom operating system is not achievable today, and may never be on this unit.**

1. **It is a VeryFit/IDO watch.** The BLE protocol and watch-face format are already open source and tested on this exact model.
2. **The app and map projects you listed are for a different family** (DT No.1 / WearPro). They share a chip family, not a software platform. I found no evidence they work here.
3. **The chip itself is promising.** A public vendor SDK has ATS3085S4 board files, and an independent flasher was tested on an ATS3085S4.
4. **The blocker is access.** There is no public firmware image, signing status is unknown, and the charger has only two contacts, so USB flashing probably needs the watch opened.
5. **The chip name is still not proven.** Sources pair "S4" with 8 MB of RAM, but the SDK gives S4 4 MB and S 8 MB. One of those facts is wrong.

## Feature classification

| Feature | Status | Notes |
|---|---|---|
| Custom watch faces | **CONFIRMED** | iwf-tools + Gadgetbridge |
| Notifications from custom software | **CONFIRMED** | Gadgetbridge |
| Health and sleep sync without realme Link | **CONFIRMED** | One open bug report |
| GPS track recording and sync | **CONFIRMED** | After the workout, not live |
| Weather, music control, canned replies | **CONFIRMED** | Gadgetbridge |
| Custom Android companion (Kotlin) | **CONFIRMED** | Watch Link, on your watch |
| GPX export | **LIKELY** | On the phone |
| Turn-by-turn cues as notifications | **LIKELY** | Test cue works; live directions not built |
| Zephyr as the stock RTOS | **LIKELY** | No image inspected |
| Static offline map as a face | **EXPERIMENTAL** | No position marker |
| Firmware modification | **EXPERIMENTAL** | Signing and recovery unknown |
| Custom OS using the Actions SDK | **EXPERIMENTAL** | Needs hardware access; not fully open source |
| Native offline maps, compass navigation | **EXPERIMENTAL** | Needs custom firmware |
| Third-party apps, launcher, menus, background services | **UNCONFIRMED** | Depends on an app runtime being present |
| Live GPS streaming, GPX import | **UNCONFIRMED** | No command known |
| Moving map on stock firmware | **NOT FEASIBLE** | Through any known interface |
| InfiniTime or wasp-os as a drop-in | **NOT FEASIBLE** | Different chip, radio and display |

"CONFIRMED" means demonstrated on this model by the cited developers. On **your** watch, pairing, battery, firmware version, messages and a test cue worked on 2026-12-23; nothing else has been tried on it.

## Reports

| # | Deliverable | File |
|---|---|---|
| 1 | Hardware specification | [docs/01-hardware.md](docs/01-hardware.md) |
| 2 | Firmware architecture | [docs/02-firmware.md](docs/02-firmware.md) |
| 3 | Repository comparison | [docs/03-repositories.md](docs/03-repositories.md) |
| 4 | OS compatibility matrix | [docs/04-os-matrix.md](docs/04-os-matrix.md) |
| 5, 9 | Reverse-engineering feasibility, tools | [docs/05-reverse-engineering.md](docs/05-reverse-engineering.md) |
| 6 | GPS and offline maps | [docs/06-gps-maps.md](docs/06-gps-maps.md) |
| 7 | Android companion | [docs/07-android-companion.md](docs/07-android-companion.md) |
| 8 | Roadmap | [docs/08-roadmap.md](docs/08-roadmap.md) |
| 10 | Final assessment | this page |

## Android app

[Watch Link](android/README.md), version 0.12.0. Working on the owner's Watch 5 (2026-12-24): pairing, battery, firmware version, messages, the full-screen directions face, find watch and phone, calls, music controls, alarms, photo faces, the camera button, notes, recent calls, Google Maps arrows, staying connected and step sync. Built but not yet tried on the watch: calling from the Phone page through the watch, contacts, quick replies, the weather name, loudness, recording a workout with the phone, call pairing, adding faces from a file, workouts and routes, health reminders, and live directions from OsmAnd.

## Do these first

1. Skip the FCC internal photos for now: access was denied on 2026-12-22 ([details](docs/01-hardware.md)). The chip matters only for firmware work, so this does not block the app, faces or navigation cues.
2. Note the firmware version from the watch's settings, and count the charging contacts.
3. **If an update is offered, do not install it yet.** It is the best chance to capture an official image.

## Limits of this research

- The FCC PDFs, XDA threads, GSMchoice and the realme Community pages blocked or did not render for automated reading. Where only a search extract was available, the reports say so.
- No firmware was downloaded or changed. Watch Link sends only the commands on its allowed list, none of which touch firmware.
- Do not flash anything built for another ATS3085-family watch.

## Licence

Copyright (C) 2026 Madhesh P. Watch Link is free software under the [GNU Affero General Public License v3.0](LICENSE), without any warranty. It is not affiliated with realme.

## Contributors

- **Madhesh P** ([@madhesh04](https://github.com/madhesh04)): project owner, requirements and testing on the watch
