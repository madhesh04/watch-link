# 6. GPS and offline map proposal

## 6.1 Feature status

| Feature | Status | Basis |
|---|---|---|
| Standalone GPS workout recording | CONFIRMED | Reviews; Gadgetbridge track sync |
| Track transfer to phone after a workout | CONFIRMED | `HEALTH_GPS` (0x05) decoded in Gadgetbridge |
| GPX export (on phone) | LIKELY | Gadgetbridge stores the track; export not tested on this model here |
| GPX import to the watch | UNCONFIRMED | No command known |
| Live watch position to phone | UNCONFIRMED | Only finished tracks are known to be sent |
| Phone position to watch | UNCONFIRMED | No command known |
| Turn cues as notifications | LIKELY | A test cue works on the owner's watch (2026-12-23); live directions not built |
| Static route map as a watch face | EXPERIMENTAL | Custom 390×450 backgrounds work; map use untested |
| Moving map on stock firmware | NOT FEASIBLE through known interfaces | No image-stream or map command found; faces are declarative |
| Native map on custom firmware | EXPERIMENTAL | Chip can do it; no way to run code today |
| Compass-guided arrow | EXPERIMENTAL | Compass exists; no access from faces or BLE found |

Recorded points carry **no individual timestamps**: Gadgetbridge spreads them evenly across the workout, so speed from such a GPX is only approximate.

## 6.2 Numbers that decide the design

| Quantity | Value |
|---|---|
| One RGB565 frame, 390×450 | 351,000 bytes (343 KB) |
| Two frames | 686 KB, most of the 1168 KB internal RAM, so buffers belong in PSRAM |
| Measured BLE file rate | about 26.8 KB/s (12.35 MB in 7 min 52 s, [iXBT](https://www.ixbt.com/mobile/realme-watch-5-review.html)) |
| Raw frame over BLE at that rate | about 13 s |
| Compressed background, 26–53 KB (actual GTX10 faces) | about 1–2 s |
| User storage | about 30 MB |

The rate was measured with realme Link music transfer. Face upload may differ.

**Conclusion:** full-frame streaming is too slow for smooth navigation, but one compressed image every few seconds, or a vector instruction, is affordable.

## 6.3 The four architectures

| | Stock firmware | Custom firmware | Verdict |
|---|---|---|---|
| 1. Native offline rendering | No | Possible with vector tiles | Best end state, blocked on code execution |
| 2. Phone navigates, sends instructions | **Yes, now** | Yes | **Start here** |
| 3. Phone sends tiles or images | Only as whole faces | Possible, 1–2 s per view | Useful for static route cards |
| 4. Hybrid: phone plans, watch has GPS and cached area | No | Possible | Best practical target after custom firmware |

**Evidence for native maps on this chip family:** dtg1-map-tools reports custom OSM vector maps drawn by an ATS3085S watch's built-in engine. That watch's firmware *already had* a map viewer, and about 3.7 GB of storage on a sibling model. The Actions SDK also includes GNSS drivers, a Glyphix map view and an AutoNavi map library. The Watch 5 shows no map app in reviews, so the compiled maps would have nothing to open them.

## 6.4 Recommended plan

**Stage N1: turn cues (stock firmware).** The Android app gets navigation instructions and sends short notifications: "↱ 200 m, MG Road". Rate-limit them: send at a new manoeuvre, then near 200 m and 50 m.

**Stage N2: static route card (stock firmware).** On the phone: GPX + OSM → render 390×450 → build `.iwf` → upload. The time and step widgets stay live over the map. Limits: no "you are here" dot, a watch-face change per card, and repeated flash writes, so use it before a trip rather than continuously.

**Stage N3: look for hidden navigation support.** Search the VeryFit app and firmware for navigation commands. If found, architecture 2 gets a proper screen.

**Stage N4: native map (custom firmware only).** Vector tiles for a small region, GNSS over UART, heading from the compass, breadcrumb from GPX. Budget 5–15 MB per region as a design target, to be measured.

OSM data requires the credit "© OpenStreetMap contributors". Do not bulk-download from the public OSM tile servers; render from an extract.
