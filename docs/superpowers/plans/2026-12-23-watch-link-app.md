# Watch Link Android App Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans to implement this plan task-by-task.

**Goal:** A small Android app that connects to a realme Watch 5, shows battery and firmware version, and sends messages and test navigation cues.

**Architecture:** `protocol/` is pure Kotlin (no Android imports) and is tested on the PC. `ble/` owns the Bluetooth connection and turns session decisions into writes. `MainActivity` only displays state.

**Tech stack:** Kotlin, Android Gradle Plugin 9.5.3, Gradle 9.9.4, JDK 21, JUnit 4. No runtime libraries.

**Spec:** the first version agreed with the user on 2026-12-22; protocol facts in [07-android-companion.md](../../07-android-companion.md).

## Global constraints

- Application id `com.madhesh.watchlink`; minSdk 26; compileSdk and targetSdk 36.
- Device name must equal `realme Watch 5`.
- Commands the app may send, and no others: bind start/auth (`04 01`, `04 05`), queries battery/firmware (`02 05`, `02 EB`), link-event echo (`07 40`), framed app registry (`0x003C`) and framed notification (`0x0060`). Enforced in one place by `Outgoing.isAllowed`.
- No firmware, restart, settings or file-transfer commands.
- No internet permission.
- Written from the documented wire format. Gadgetbridge source is AGPL and is not copied; it is credited as the source of the protocol facts.

## Review focus

1. Long message (over one packet): split, each piece starting `33`, and reassembles exactly.
2. Emoji or non-Latin text: byte lengths, not character counts; truncation never cuts a character.
3. Watch bound to another phone: bind rejected, stored credential dropped, one retry, then a clear message rather than a loop.
4. Truncated or corrupt packet from the watch: ignored, no crash.
5. Disconnect in mid-connection: queue cleared, state returns to Disconnected.

## Tasks

### Task 1: Wire format

**Files:** `app/src/main/java/com/madhesh/watchlink/protocol/{Wire,Messages,Outgoing}.kt`; test `WireTest.kt`

**Produces:** `Wire.crc16(ByteArray): Int`, `Wire.short(group, key, payload)`, `Wire.framed(cmd, seq, payload)`, `Wire.split(packet, maxLen)`, `Reassembler.accept(ByteArray): ByteArray?`, `Wire.parse(ByteArray): Packet?`, `Messages.notification(id, appId, source, title, text)`, `Messages.registerApp(appId)`, `Outgoing.isAllowed(ByteArray)`.

- [ ] Tests: CRC-16/CCITT-FALSE check value `0x29B1` for "123456789"; frame layout; split and reassemble round trip; corrupt CRC rejected; UTF-8 lengths; allow-list refuses `F0 xx`, `01 xx`, `03 xx`, `D1 ..`.
- [ ] Implement, run `gradlew testDebugUnitTest`.

### Task 2: Session logic

**Files:** `protocol/Session.kt`; test `SessionTest.kt`

**Produces:** `Session(savedAuth: ByteArray?)` with `start(): List<ByteArray>`, `onPacket(ByteArray): List<ByteArray>`, `sendMessage(source, title, text): List<ByteArray>`, `state`, `battery`, `firmware`, `auth`.

- [ ] Tests: challenge gives `[nonce, address xor nonce]`; accepted stores auth and queries battery and firmware; rejected retries once, then fails; app registered once before its first message; short payloads ignored.
- [ ] Implement, run tests.

### Task 3: Bluetooth

**Files:** `ble/WatchConnection.kt`, `AndroidManifest.xml`

- [ ] Scan for the exact name, bond, connect, MTU 247, enable notifications on `0AF7`, write to `0AF6` one at a time. Check with a build and lint; real behaviour needs the watch.

### Task 4: Screen and APK

**Files:** `MainActivity.kt`, `res/`, `android/README.md`

- [ ] Connect button, battery and firmware, message box, test cue, log with Copy. Build the debug APK, verify signature, permissions and lint.
