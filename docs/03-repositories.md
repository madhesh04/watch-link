# 3. GitHub repository comparison

Checked 2026-12-22. "Works on RMW2501" means demonstrated on that exact watch.

## 3.1 The seven you listed

| Repository | What it does | Target | Works on RMW2501 | Activity |
|---|---|---|---|---|
| [HighwayStar/iwf-tools](https://github.com/HighwayStar/iwf-tools) | Unpack, edit, pack `.iwf` faces, with GUI | **Realme Watch 5** | **CONFIRMED** (author uploaded and ran faces) | Oct 2026, 1★, MIT |
| [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) | Open Android companion. The GitHub copy is an archive; use Codeberg | Many; **Watch 5** included | **CONFIRMED** | Active. AGPL-3.0 |
| [purrrock/PurrLaunch](https://github.com/purrrock/PurrLaunch) | Launcher and `.pkg` installer | DT No.1 G1, Glyphix | No evidence | Aug 2026, 3★, MIT |
| [purrrock/dtg1-map-tools](https://github.com/purrrock/dtg1-map-tools) | OSM/GPX to vector map compiler | DT No.1 G1 and clones | No evidence | Aug 2026, 6★, MIT |
| purrrock/ATS3085S_firmware_unpacker | **Does not exist (404)** | – | – | Likely meant: the two below |
| [InfiniTime](https://github.com/InfiniTimeOrg/InfiniTime) | FreeRTOS + LVGL + NimBLE firmware | PineTime | No | Active, 3475★, GPL-3.0 |
| [wasp-os](https://github.com/wasp-os/wasp-os) | MicroPython firmware | nRF52 watches | No | Active, 953★, GPL-3.0 |

The missing repository corresponds to [Viper7000/ATS3085S_firmware_unpacker](https://github.com/Viper7000/ATS3085S_firmware_unpacker) and [purrrock/ATS3085S_firmware_packer](https://github.com/purrrock/ATS3085S_firmware_packer). Both handle DT-style images. The packer's own BLE flasher is marked as not working yet.

## 3.2 Additional repositories found

| Repository | Why it matters | Works on RMW2501 |
|---|---|---|
| [zemtcovsk/RealmeFaces](https://github.com/zemtcovsk/RealmeFaces) | Kotlin Android app that sends faces to the **Watch 5**. A working base for your own app. MIT | Claimed by author |
| [LunaMoo/realme-watchface-sideloader](https://github.com/LunaMoo/realme-watchface-sideloader) | Small Kotlin VeryFit uploader for Watch **S5**; author calls it experimental. MIT | Not tested |
| [lvgl/lv_port_actions_technology](https://github.com/lvgl/lv_port_actions_technology) | **Actions' SDK**: Zephyr 2.7 fork, bootloader, ATS3085S4 boards, GPU, GNSS and panel drivers | No Watch 5 board |
| [sonigeez/actions-adfu](https://github.com/sonigeez/actions-adfu) | USB flasher tested on **ATS3085S4** | Not tested |
| [mscat-app/muse-charm-research](https://github.com/mscat-app/muse-charm-research) | Careful backup and recovery work on an ATS3085S watch | No (DT Ultra 4 Pro) |
| [ItzKaez/dt-watch-10-mods](https://github.com/ItzKaez/dt-watch-10-mods) | Working firmware patches on ATS3085S | No (DT Watch 10) |
| [purrrock/dtg1-glyphix-docs](https://github.com/purrrock/dtg1-glyphix-docs), [glyphix-os/web-docs](https://github.com/glyphix-os/web-docs) | Glyphix documentation | Not applicable unless Glyphix is found |

Searches for `RMW2501` returned no firmware project, custom OS or teardown.

## 3.3 Can the PurrLaunch method be adapted?

**Not on present evidence.** It needs, together: the Glyphix runtime, a replaceable built-in Glyphix app, and USB access to a hidden partition. None has been shown on the Watch 5, and the two-contact charger argues against the last. What would change this: Glyphix strings in a Watch 5 firmware image.

## 3.4 Gadgetbridge status

- PR #6759 was merged **2026-11-29**. The changelog lists "Initial support for Realme Watch 5 (VeryFit)" under 2026.12.0; the newest published release I saw was 2026.11.1. You may therefore need a **nightly** build.
- [Issue #7657](https://codeberg.org/Freeyourgadget/Gadgetbridge/issues/7657) (2026-12-16, open) reports a Watch 5 that connects but does not sync. Support is real, but not trouble-free.
