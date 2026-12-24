# 8. Phased development roadmap

Times are my estimates for one person working part time. They assume no major surprises.

| Phase | Difficulty | Time | Blocked by |
|---|---|---|---|
| 1 Hardware identification | Low | 1–3 days | – |
| 2 Firmware research | Medium | 2–6 weeks | Obtaining an image |
| 3 Communication | Low | 1–2 weeks | – |
| 4 Custom apps and faces | Low (faces) / unknown (apps) | 1–2 weeks for faces | Apps: phase 2 |
| 5 Navigation | Medium | 3–6 weeks for N1–N2 | N4: phase 6 |
| 6 Custom firmware | Very high | 3–6+ months | Second watch, recovery |
| 7 Alternative OS | Extreme | 6–12+ months | Phase 6 |

Phases 1 and 3 can run together. Phase 5's first two stages do **not** need phases 2, 6 or 7.

## Phase 1: hardware identification
- **Objective:** chip, RAM, flash, revision and firmware version from evidence.
- **Prerequisites:** the watch, a browser.
- **Tools:** FCC photos, watch "about" page, Gadgetbridge.
- **Repositories:** Actions SDK board files, for comparison.
- **Output:** updated [hardware report](01-hardware.md) with a confirmed chip.
- **Risk:** none.

## Phase 2: firmware research
- **Objective:** official image, container format, RTOS, runtime, signing.
- **Prerequisites:** phase 1; realme Link on Android.
- **Tools:** HCI log, JADX, Binwalk, Ghidra, Python.
- **Repositories:** ATS3085S unpacker and packer, Actions SDK.
- **Output:** format notes, plus yes/no answers on Zephyr, Glyphix and signing.
- **Risk:** low while offline. No image may be obtainable.

## Phase 3: communication
- **Objective:** your own code reads battery and version, and sends a notification.
- **Prerequisites:** Android Studio.
- **Tools:** nRF Connect, Wireshark, Kotlin.
- **Repositories:** Gadgetbridge, RealmeFaces.
- **Output:** tested `protocol/` module and a minimal app.
- **Risk:** low with allow-listed opcodes. Re-pairing may be needed.

## Phase 4: applications and faces
- **Objective:** a custom face on the watch; a decision on native apps.
- **Tools:** iwf-tools, your app.
- **Repositories:** iwf-tools, RealmeFaces; PurrLaunch only if Glyphix is found.
- **Output:** working face; go/no-go on apps.
- **Risk:** low to moderate (malformed faces).

## Phase 5: navigation
- **Objective:** N1 turn cues, N2 static route cards, N3 hidden-command search.
- **Prerequisites:** phase 3; phase 4 for N2.
- **Tools:** GPX and OSM libraries, Pillow or Android canvas.
- **Repositories:** dtg1-map-tools, for its vector format ideas.
- **Output:** a walk navigated from the wrist.
- **Risk:** low. Do not rely on it for safety.

## Phase 6: custom firmware
- **Objective:** backup and restore first, then one trivial patch.
- **Prerequisites:** every box in [§5.4](05-reverse-engineering.md) ticked; a second watch.
- **Tools:** ADFU or UART access, Ghidra, soldering kit.
- **Repositories:** actions-adfu, muse-charm-research, Actions SDK.
- **Output:** proven recovery, then a modified version string.
- **Risk:** **high; expect to lose a unit.** Lithium battery hazard when opening.

## Phase 7: alternative OS
- **Objective:** Actions SDK sample that boots and lights the screen.
- **Prerequisites:** phase 6; pin map and panel identified.
- **Output:** boot → UART → display → touch → BLE → GNSS, in that order, with missing drivers documented.
- **Risk:** high, and the result may never match stock features.

## Decision gates

| Gate | If yes | If no |
|---|---|---|
| G1: image obtained? | Phase 2 analysis | Stay with phone-side work |
| G2: Glyphix present? | Investigate app install | No app route; faces only |
| G3: unsigned? | Phase 6 is worth a second watch | Stop firmware modification |
| G4: restore proven? | First patch | Never flash |
