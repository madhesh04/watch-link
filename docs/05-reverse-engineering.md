# 5. Reverse-engineering feasibility and tools

## 5.1 Verdict

| Layer | Feasible? | Why |
|---|---|---|
| BLE protocol | **Yes, largely done** | Open source in Gadgetbridge |
| Watch faces | **Yes, done** | iwf-tools |
| Firmware analysis | **Yes, if an image is obtained** | Thumb-2 target; public SDK gives headers and symbols to match against |
| Firmware modification | Unknown | Signing and recovery both unknown |
| Hardware access | Unknown | Needs a spare unit opened |

## 5.2 Track A: read-only. Safe to start now

1. **Record the baseline.** Watch: settings/about page, firmware version, photo of the charging contacts.
2. **View the FCC internal photos** (see [hardware §1.7](01-hardware.md)).
3. **Enumerate GATT** with nRF Connect: connect, discover services, read. *Do not write.* Expect service `0AF0`.
4. **Capture your own traffic.** Enable the Android Bluetooth HCI snoop log, use realme Link normally, then open the log in Wireshark. Keep it private: it holds health data, contacts and notifications.
5. **Obtain the official firmware image.** Look for the update file realme Link downloads for your own watch. If an update is pending, capture *before* installing, since the chance may not return.
6. **Inspect the image offline**, on a copy:

   | Check | Meaning |
   |---|---|
   | Magic `AOTA` or `ACTH` | Actions container; the DT unpackers may partly work |
   | Entropy near 8.0 throughout | Encrypted or compressed |
   | `Zephyr version`, `WEST_TOPDIR` | Confirms Zephyr |
   | `glyphix`, `quickjs`, `.pkg` | App runtime present: Track C opens up |
   | `gps_`, `AG33`, `PAIR`, `$GNGGA` | GNSS part |
   | `leopard`, `ats3085s4` | Settles the chip |
   | `sha256`, `rsa`, `ecdsa`, public-key bytes | Possible signing |

7. **Analyse in Ghidra:** ARM Cortex, little-endian, v8-M. Match functions against the Actions SDK.
8. **Use JADX** on the realme Link and VeryFit apps to find the update format and unused commands, such as navigation or custom data.

## 5.3 Track B: reversible writes with a known protocol

Only operations already implemented and tested on this model: time, notifications, weather, settings, and **face upload/delete** through Gadgetbridge. An XDA tool author warns that malformed faces can cause corruption and boot loops ([thread](https://xdaforums.com/t/tool-veryload-veryfit-ido-watch-face-sideloading-tool-ble.4796301/), search extract). Validate files first and keep a stock face.

Avoid `F0` (restart group) and any opcode not in Gadgetbridge.

## 5.4 Track C: firmware modification. Do not start yet

**All five must be true first:**

- [ ] Exact chip, RAM and flash confirmed from markings
- [ ] An official full image for *this* model in hand
- [ ] A **complete backup** read from a sacrificial unit, read twice with matching hashes
- [ ] That backup **restored successfully** on the sacrificial unit
- [ ] Integrity and signature checks understood

Never flash a DT No.1, WearPro or SDK sample image. Same chip does not mean same pins, memory or partitions. Never send DT `AT+WRX=` commands: on one DT watch `partUpan` silently [reformatted storage](https://github.com/ItzKaez/dt-watch-10-mods/blob/HEAD/docs/hardware.md).

### Why recovery is plausible

- The chip has a mask-ROM USB download mode, used on an ATS3085S4 by [actions-adfu](https://github.com/sonigeez/actions-adfu).
- Full read, write and restore was shown on a DT Ultra 4 Pro ([write-up](https://github.com/mscat-app/muse-charm-research/blob/HEAD/docs/13_recovery.md)). It needed a loader patched for that watch's storage pins, which shows how device-specific this is.
- On the Watch 5, USB would probably have to be reached at internal pads.

## 5.5 Tool list

| Tool | For | Cost |
|---|---|---|
| Gadgetbridge (nightly) | Baseline, protocol logs | Free |
| nRF Connect for Mobile | GATT enumeration | Free |
| Wireshark | HCI log analysis | Free |
| Python 3 + Pillow, iwf-tools | Faces, scripts (Python is already installed) | Free |
| Binwalk, Ghidra | Image analysis (JDK 21 is already installed) | Free |
| JADX | Companion app analysis | Free |
| Android Studio | Your Kotlin app (not installed) | Free |
| Zephyr SDK | Only for Track C | Free |
| **Second Watch 5** | Teardown and flashing | One watch |
| 3.3 V USB-UART, multimeter, fine soldering kit, hot plate | Track C | Check the pad voltage before connecting |
| J-Link | Optional SWD | Optional |
