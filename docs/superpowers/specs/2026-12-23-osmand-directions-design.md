# Live directions from OsmAnd: design

Status: in progress. The OsmAnd part below still applies. The display part is replaced by the next section.

## Display: a full-screen directions face (2026-12-23)

The owner tried the music screen: it opened and updated, but the text was very small and the music buttons stayed visible. They asked for something that looks like a separate app.

A real watch app is still not possible (no known file format or build tool). A watch face that we draw ourselves is the closest thing: full screen, no buttons, any picture size.

| On the face | Carried by | Limit |
|---|---|---|
| Large arrow | weather code 0-17, each with our own picture | 14 used |
| Large distance | temperature, in tens of metres, followed by a drawn "0 m" | 10 m to 1,550 m |
| Road name | weather place name | Not known whether a face can show it |

- Watch Link switches to this face when directions start and back to the previous face when they end.
- It installs one face file through the watch-face upload that Gadgetbridge uses on this model. It never deletes a face.
- Side effect: real weather on the watch is overwritten until realme Link sends it again.

Confirmed on the watch on 2026-12-23: the arrows show. Still not known: whether the display stays on, and how it behaves on a long route.

Built in 0.4.0. Differences from the text below:

- **No messages.** The face replaces them, so the two-cues-per-turn rules, the words and the kilometre format are not used, and nothing vibrates before a turn.
- **Pace.** A new turn is sent at once; distances at most every 2 seconds, or every 5 when further than 300 m.
- **Far turns** (over 1,550 m) show as straight on, "more than 1550 m".
- **End.** After 10 seconds without a turn, or 2 minutes of silence from OsmAnd, the previous face comes back.
- **Road names** are not read, because the face cannot show them yet.

Not yet tried: the real OsmAnd, the phone locked on a real trip, and walking out of range and back.

## Why

Watch Link can already put a test cue on the Watch 5. The aim now is to follow a route without looking at the phone: start navigation in OsmAnd, put the phone away, and feel and read each turn on the watch.

## What you will see

On the watch:

    ↱ 200 m               first cue, when this becomes the next turn
    Turn right

    ↱ 40 m                second cue, just before the turn
    Turn right

    Off route             once, when you leave the route
    40 m from the route

In Watch Link, one new section:

    Directions from OsmAnd        [ on ]
    Connected. Next: right in 200 m

The status line always says what is happening or what to do: OsmAnd not installed, permission needed, waiting for a route, or the next turn.

## Rules

1. **Two cues per turn.** One when a turn becomes the next one, and one about 12 seconds before it, but never closer than 30 m or further than 300 m. If a turn is already that close when it first appears, only one cue is sent.
2. **"Go straight" gets one cue**, not two.
3. **Off route** gets one cue. Nothing more is sent until OsmAnd has a new turn.
4. **Words as well as arrows.** Only ↱ has been sent to the watch so far. The words make a missing symbol harmless.
5. **Distances** are in metres below 1 km (rounded to 10 m), then in km with one decimal.
6. **If the watch drops out**, Watch Link keeps trying to reconnect. Missed cues are not replayed; only the current turn is sent.

## Road names

OsmAnd 5.5, released 2026-11-30, gives other apps only the turn type, the distance and off-route status. It does not give the road name.

OsmAnd's developers added road names and roundabout exit numbers on 2026-11-27. They are in the development version but not in the 5.5 branch as of 2026-12-21. Watch Link will read both when they are present, so they should appear after a later OsmAnd update without a change here.

Until then the watch shows "Turn right", not "Turn right, MG Road". OsmAnd also shares the text of its spoken prompts, which can contain road names. That is left out for now: it depends on voice settings and would add a second source of cues to keep in step.

## Permissions

- **In OsmAnd:** new apps are off by default. From 5.5, OsmAnd shows its own dialog and you tick **Navigation**. In older versions you turn Watch Link on under Plugins; 5.5 or later is recommended.
- **What that allows:** OsmAnd's Navigation permission also covers starting, stopping and muting navigation. Watch Link will only subscribe to turn updates. It will not ask for location, tracks or settings.
- **In Android:** permission to show a notification (Android 13 and later), and to run a foreground service for a connected device. Still no internet permission and no notification access.

## Running in the background

While connected to the watch, Watch Link shows an ongoing phone notification with a **Stop** button. That lets it keep working with the screen locked. Some phones still close background apps to save battery; if that happens, Watch Link must be exempted in the phone's battery settings.

Switching directions on may also keep OsmAnd running in the background, so there is a switch to turn it off.

## Approaches considered

| Approach | Trade-off | Decision |
|---|---|---|
| Google Maps' phone notification | Familiar app, but unofficial and broken by layout changes | Not chosen |
| **OsmAnd's interface for other apps** | Intended for this; navigation must be done in OsmAnd | **Chosen by the owner, 2026-12-23** |
| OsmAnd's spoken prompts only | Has road names, but depends on voice settings | Not chosen |

## Not included

Maps on the watch, starting or controlling navigation from the watch, arrival messages (5.5 does not mark arrival separately), lane guidance, and health sync. No new watch commands: cues use the message command that already works.

## Limits to expect

- Each cue is a separate message, so the watch's message list will fill up on a long route.
- Cue timing is estimated from how fast the distance shrinks, so it may need adjusting after a real trip.

## For the builder

- Bind to service `net.osmand.aidl.OsmandAidlServiceV2` in `net.osmand.plus`, otherwise `net.osmand`; declare both in `<queries>`.
- Interface `net.osmand.aidlapi.IOsmAndAidlInterface`, call 66 `registerForNavigationUpdates`. Callback `IOsmAndAidlCallback`, call 5 `updateNavigationInfo`. Call 66 has the same position in branches r5.3, r5.4 and r5.5. Ignore every other callback.
- OsmAnd's code is GPLv3. Write a minimal client for this one call instead of copying its files.
- `ADirectionInfo` arrives as a Bundle: `distanceTo`, `turnType`, `isLeftSide`; later versions add `exitNumber` and `streetName`. `-1` means no turn.
- Turn types: 1 straight, 2 left, 3 slight left, 4 sharp left, 5 right, 6 slight right, 7 sharp right, 8 keep left, 9 keep right, 10 U-turn, 11 right U-turn, 12 off route, 13 roundabout, 14 roundabout (left-hand traffic).
- Permission request: `startActivityForResult` with action `net.osmand.aidl.REQUEST_PERMISSIONS`, extra `groups` = `["navigation"]`. Register again after it is granted. A result of `-1` from call 66 means not allowed.
- Callbacks arrive off the main thread; `WatchConnection` runs on the main thread.
- A new turn means the type changed or the distance jumped up by more than GPS noise.
- Keep the cue rules in a class with no Android code, so they are tested on the PC. `Outgoing.kt` stays unchanged.

## Done when

1. PC tests cover every rule above, plus GPS jitter, two identical turns in a row, rerouting, and OsmAnd closing mid-route.
2. A route in OsmAnd produces the right cues on the watch with the phone locked.
3. Walking out of range and back reconnects without touching the phone.
4. One real trip, on foot or as a passenger, gives cues early enough to act on.

## Sources

Read on 2026-12-23: OsmAnd source (branches master, r5.3, r5.4, r5.5), the [OsmAnd 5.5 release post](https://osmand.net/blog/osmand-android-5-5-released/), and Gadgetbridge's OsmAnd client.
