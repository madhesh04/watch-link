# 7. Custom Android companion architecture

**A custom Kotlin app is practical.** Two small Kotlin projects already speak this protocol: [RealmeFaces](https://github.com/zemtcovsk/RealmeFaces) (Watch 5) and [realme-watchface-sideloader](https://github.com/LunaMoo/realme-watchface-sideloader) (S5).

## 7.1 BLE profile

From Gadgetbridge [VeryFitConstants.java](https://codeberg.org/Freeyourgadget/Gadgetbridge/src/branch/master/app/src/main/java/nodomain/freeyourgadget/gadgetbridge/devices/veryfit/VeryFitConstants.java). UUIDs use the standard Bluetooth base.

| UUID | Role |
|---|---|
| `0AF0` | Service |
| `0AF6` / `0AF7` | Commands: write / notify |
| `0AF1` / `0AF2` | Health: write / notify |

Advertised name: `realme Watch 5`. The watch is bonded.

**Three packet types**

```
Short   [group][key][payload]              empty payload = query
Framed  33 | DA AD DA AD | 01 | len:2 | cmd:2 | seq:2 | payload | crc16:2    (little-endian; CRC-16/CCITT-FALSE, skips the first 0x33)
File    D1 | op | ...    08 declare → 01 begin → 05 ack interval → 02 data → 03 end
```

| Function | Command |
|---|---|
| Firmware version | short `02 EB` |
| Battery | short `02 05` |
| Bind | short `04 01`, answered with `04 05` |
| Notification | framed `0060` |
| Weather | framed `003A` |
| Music | framed `000A` |
| Watch faces | framed `0008` select/delete, `0031` list |
| Health, including GPS tracks | framed `0004`, type `05` for GPS |

A file ends with a 32-bit byte sum plus an MD5 hex digest in a 128-byte slot. This resolves the "unconfirmed checksum" noted in the S5 sideloader, at least for the Watch 5: Gadgetbridge and RealmeFaces both send it this way.

## 7.2 Can custom data be sent?

- **Yes, inside existing fields:** notification text, music title and artist (64 bytes each), weather city, face images.
- **No general channel** is known. Without watch-side code, nothing would interpret one.
- **Watch to phone:** media keys, find-phone and canned replies arrive as events, so they can trigger phone actions.

A "now playing" screen used as a live two-line display is a cheap experiment: title "↱ 200 m", artist "MG Road". Untested.

## 7.3 Structure

```
┌──────────────── Android app (Kotlin) ────────────────┐
│ UI (Compose)      status · faces · routes · log       │
│ Features          notifications · nav cues · faces    │
│ Sources           NotificationListener · GPX · OSM    │
│ WatchRepository   one queue, one state machine        │
│ protocol/         ShortPacket · Frame · FileUpload    │ ← pure Kotlin, unit-tested
│ ble/              GATT, bonding, MTU, reconnect       │
└───────────────────────────┬──────────────────────────┘
                            BLE 0AF0
```

- **`protocol/` has no Android imports**, so it can be tested on the PC against captured bytes.
- **Serialise all writes.** Android GATT allows one outstanding operation.
- **Allow-list opcodes** so a bug cannot send an unknown command.
- **Foreground service** of type `connectedDevice`; `BLUETOOTH_SCAN` and `BLUETOOTH_CONNECT` permissions on Android 12+.
- Only one app should control the watch at a time. Disconnect realme Link first.

## 7.4 Build or extend?

| Option | For | Against |
|---|---|---|
| **Extend Gadgetbridge** | Everything already works | AGPL-3.0; large Java codebase |
| **New Kotlin app** (recommended for learning) | Small, yours, tailored to navigation | Repeats basics |

Protocol *facts* can be reimplemented freely in most places, but copying Gadgetbridge *code* brings AGPL terms. The two MIT Kotlin projects are easier starting points.
