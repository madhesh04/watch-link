# Watch Link as a full companion app: design

Status: approved 2026-12-23. Step 1 is built (0.5.0) and its main features work on the watch. Step 2 is built (0.6.0) and its steps match the watch. Step 3 is built (0.7.1); its sync works on the watch, a recorded workout is not yet tried. The owner then asked for full calling, a music player and a page for the watch's own apps, built in 0.9.0 and not yet tried on the watch. Step 4 is built (0.8.0) and not yet tried on the watch. Version 0.10.0 fixes alarms and adds the health pages, recording with the phone, the camera, Google Maps directions and notes; most of it is not yet tried on the watch. Step 5 (photo faces, battery history, Health Connect) is built in 0.11.0. Alarms, photo faces, the camera button, notes, recent calls and Google Maps arrows work on the watch (2026-12-24); battery history and Health Connect are not yet confirmed. The Workouts tab is left out until step 3 gives it something to show.

## Goal

Watch Link replaces realme Link for daily use of the owner's realme Watch 5, adds things realme Link does not offer, and looks like a finished app.

Picture: [the four main screens](../../design/watch-link-design.png). All numbers in it are made up.

## What can be built

"Known" means Gadgetbridge has working code for this model. It does not mean it has been tried on the owner's watch.

| Feature | Evidence | Step |
|---|---|---|
| Connection, battery, firmware version, messages, directions face | Works on the owner's watch | done |
| Stay connected in the background | Built for directions only | 1 |
| Notifications from chosen phone apps, incoming call alerts | Known | 1 |
| Find watch, find phone | Known | 1 |
| Time, 12/24 h, units, language | Known | 1 |
| Raise to wake, brightness, night dimming | Known | 1 |
| Steps, sleep, heart rate, blood oxygen, stress, HRV | Known | 2 |
| Step goal, heart-rate monitoring, move and drink reminders | Known | 2 |
| Workouts with GPS route | Known, for outdoor walking; other sport codes have not been seen | 3 |
| Automatic workout detection | Known | 3 |
| Alarms, contacts, quick replies, call-audio pairing | Known | 4 |
| Music control, weather | Known | 4 |
| Watch faces: list, switch, install from a file, delete | Known; list, switch and install work on the owner's watch | 4 |
| Menstrual cycle tracking | Known | 4, only if wanted |

## Extras realme Link was not found to offer

- Live directions from OsmAnd on a full-screen face (built), with a buzz before each turn (step 1)
- GPX export of workouts and CSV export of health data (steps 2 and 3)
- A face made from the owner's own photo (step 5)
- Battery history (step 5)
- Health Connect, so other apps can use the data (step 5)
- Everything stays on the phone: no account and no cloud

## What cannot be built

| realme Link feature | Why not |
|---|---|
| Firmware updates | No verified way to recover the watch. Ruled out in Init.md. Keep realme Link for this |
| realme's face store | Their service. Face files (`.iwf`) can be installed instead |
| NFC cards | No known command |
| Voice assistant | No known command |
| Remote camera button | A feature flag exists, but no working code was found. Will be checked, not promised |
| Smart-home devices | Not part of the watch |
| realme account and cloud history | Their service. Old history does not move over |

## Screens

Four tabs: **Today**, **Workouts**, **Directions**, **Watch**. Follows the phone's light or dark setting. The colours come from the directions face: teal on near-black. The connection log moves to a page under Watch.

The workout route is drawn as a line without a street map at first; a map would need internet or OsmAnd.

## Rules

1. **One app at a time.** realme Link must stay closed or have Bluetooth access removed.
2. **Health is synced from the current day.** A sync only reaches today, so Watch Link syncs several times a day while connected. Days without a sync are missed.
3. **Unknown side effect.** It is not known whether readings taken by Watch Link still reach realme Link afterwards.
4. **Every new command is added to the allow-list by itself**, with a test. Firmware commands stay blocked. Deleting a face, and anything else that removes data from the watch, asks first.
5. **Settings are read before they are changed** where the watch can report them, and nothing is changed just by connecting.
6. **Health numbers are shown as the watch gives them**, with no medical advice.

## Privacy

- **Notification access** lets Watch Link read notifications on the phone. It forwards only apps the owner picks, stores none, and keeps their text out of the log.
- **Internet:** used only by weather, which is off by default. The owner chose the phone's approximate location (2026-12-23); it goes to Open-Meteo, rounded to about 10 km. Cycle tracking is left out, also the owner's choice.
- **Contacts and calls** are asked for only when those features are used. They are read when shown and never stored, except the people the owner adds to the watch.
- Health data is stored in the app's private storage and is not backed up by Android.

## Approaches

| Approach | Trade-off | Decision |
|---|---|---|
| **Grow Watch Link in steps** | Own design and directions; each step is tried on the watch before the next | Recommended |
| Use or extend Gadgetbridge | Most features exist today, but not this design or the directions face; AGPL code | Good to have as a fallback |
| Build everything, then test | One long wait, and faults on the watch are hard to trace | Not chosen |

Technical calls: Jetpack Compose for the screens (needs a download of Google's libraries), charts drawn by the app itself, SQLite for health data, and the existing `protocol/` package for all watch commands.

## Build order

| Step | Contents | Done when |
|---|---|---|
| 1. Everyday | New design, always connected, notifications, calls, find watch and phone, display settings, buzz before turns | A full day of use without realme Link |
| 2. Health | Sync, charts, history, goal and reminders, CSV | Numbers match the watch's own screens |
| 3. Workouts | List, route, GPX | One recorded walk opens correctly in OsmAnd |
| 4. Watch extras | Faces, alarms, contacts, replies, music, weather | Each one checked on the watch |
| 5. Extras | Photo faces, battery history, Health Connect | Each one checked |

Each step is a version on the phone. Live directions still need their first real trip, which can happen alongside step 1.

## Sources

Gadgetbridge's VeryFit code (read 2026-12-23), the [IDO function table](https://idoosmart.github.io/), realme Link's [App Store page](https://apps.apple.com/us/app/realme-link/id1536584786), and reviews from [FoneArena](https://www.fonearena.com/blog/470586/realme-watch-5-review.html) and [Gadgetbyte](https://www.gadgetbytenepal.com/realme-watch-5-review/). realme does not publish a full feature list for this watch, so something may be missing.
