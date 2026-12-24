# 2. Firmware architecture analysis

## 2.1 Summary

| Question | Answer | Status |
|---|---|---|
| Firmware family | **IDO / VeryFit** platform with realme branding | CONFIRMED |
| RTOS | Zephyr is the best hypothesis | LIKELY |
| Glyphix runtime present? | No evidence for it on this watch | UNCONFIRMED |
| Native third-party apps | IDO's platform has "mini programs" (`.app` files) on some watches; support on the Watch 5, the file format and build tools are unknown ([docs](https://idoosmart.github.io/Native_GitBook/en/doc/IDOFunctionTable.html), read 2026-12-23) | UNCONFIRMED |
| Watch-face format | `.iwf` | CONFIRMED |
| Firmware image available? | None located | UNCONFIRMED |
| Signed or encrypted? | Unknown | UNCONFIRMED |
| Factory recovery | Chip has a ROM mode; reaching it on this watch is untested | EXPERIMENTAL |

## 2.2 Firmware family

[Gadgetbridge PR #6759](https://codeberg.org/Freeyourgadget/Gadgetbridge/pulls/6759) implements the VeryFit protocol and says it was tested on the Realme Watch 5. The `.iwf` format was derived partly from the vendor's `libVeryFitMulti.so` ([iwf-tools](https://github.com/HighwayStar/iwf-tools)).

**This is the most important correction to the starting assumptions.** The repositories you listed for apps, maps and firmware (PurrLaunch, dtg1-map-tools, the unpackers) target *DT No.1 / WearPro* watches. Those share a chip family, but have a different vendor, companion app, BLE protocol and face format.

| | Realme Watch 5 | DT No.1 family |
|---|---|---|
| Vendor stack | IDO / VeryFit | DT No.1 / WearPro |
| App | realme Link | WearPro |
| Faces | `.iwf` | different resource format |
| UI runtime | unknown | Glyphix |
| Storage seen | 30 MB user area | ~3.7 GB eMMC, on the [DT Watch 10](https://github.com/ItzKaez/dt-watch-10-mods/blob/HEAD/docs/hardware.md) |

## 2.3 RTOS

**For Zephyr:** Actions' public ATS3085S/S4 SDK is a fork of Zephyr 2.7.0 ([VERSION](https://github.com/lvgl/lv_port_actions_technology/blob/HEAD/action_technology_sdk/zephyr/VERSION)), and other ATS3085S watches run Zephyr ([example](https://github.com/mscat-app/muse-charm-research/blob/HEAD/docs/01_device.md)).

**Against certainty:** nobody has published strings from a Watch 5 image. FreeRTOS or another vendor port cannot be excluded.

**Glyphix is a framework, not an OS.** It runs on top of Zephyr and is optional: the SDK enables it with `CONFIG_GLYPHIX=y` ([README](https://github.com/lvgl/lv_port_actions_technology/blob/HEAD/action_technology_sdk/thirdparty/lib/glyphix/README.md)). Sharing the chip therefore says nothing about whether the Watch 5 includes it.

## 2.4 Watch faces (`.iwf`)

I wrote an independent parser and ran it on three GTX10 faces. It matched the iwf-tools description:

- Magic `iwf\0`, version 1, member count, then 40-byte records (32-byte name, u32 offset, u32 length).
- `iwf.json` holds layout; `font.json` holds fonts; pictures begin with `RAW\0`, then width, height and format `0x85`.
- Backgrounds 390×450; stock previews 214×246; LZ4 compression.
- Widget types seen in stock faces: time, date, week, battery, step, calorie, distance, heartrate, active_time, weather, redpoint, and ring gauges.

It is **declarative data**: no scripts or executable members appeared in those files. A face can show values the firmware already exposes. I found no GPS, compass or custom-data widget in the three samples, which is not proof that none exists.

## 2.5 Firmware versions and updating

| Version | Evidence |
|---|---|
| 1.3.0.43 → 1.3.0.51 | First OTA, [September 2025](https://www.smartwatchspecifications.com/realme-watch-5-smartwatch-gets-its-first-ota-update-1-30-51/) |
| "53.0" | [realme Community](https://c.realme.com/in/post-details/2013118471683989504) (search extract; page did not render) |
| "v56.0" | [User post](https://c.realme.com/in/post-details/2072208739196264448) (search extract) |

These may be one series with different formatting (…51, 53, 56), but that is a guess. Gadgetbridge asks the watch for its version with query `02 EB`, and reads three bytes as `x.y.z` ([VeryFitSupport.java](https://codeberg.org/Freeyourgadget/Gadgetbridge/src/branch/master/app/src/main/java/nodomain/freeyourgadget/gadgetbridge/service/devices/veryfit/VeryFitSupport.java)).

Updates come through realme Link. Gadgetbridge deliberately has **no** firmware-update code for this watch; its installer describes faces as the only thing accepted.

## 2.6 Signing and encryption

- **On DT watches:** one developer reports the bootloader checks only CRCs, with no signature ([notes](https://github.com/ItzKaez/dt-watch-10-mods/blob/HEAD/docs/hardware.md)).
- **On the Watch 5:** unknown. IDO may have its own container and checks. **Do not carry the DT result over.**
- **BLE link:** the bind step is an XOR of values the watch sends, so it is not cryptographic protection (`bindResponse` in [VeryFitConstants.java](https://codeberg.org/Freeyourgadget/Gadgetbridge/src/branch/master/app/src/main/java/nodomain/freeyourgadget/gadgetbridge/devices/veryfit/VeryFitConstants.java)).

## 2.7 Bootloader and recovery

[actions-adfu](https://github.com/sonigeez/actions-adfu) reports full flashing of an **ATS3085S4** over USB, using a download mode in mask ROM that cannot be erased. That is encouraging for the chip. It does not name the Watch 5, it needs USB data lines, and it needs a complete `.fw` package for the exact device. None of those is available today.
