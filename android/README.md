# Watch Link

An Android app for the realme Watch 5, meant to replace realme Link for daily use.

| Feature | State |
|---|---|
| Pairing, battery, firmware version, messages | Works on the owner's watch (2026-12-23) |
| Full-screen directions face, pretend route | Works on the owner's watch (2026-12-23) |
| Live directions from OsmAnd | Works with a stand-in on a simulated phone; not tried on the watch |
| Find watch, stay connected, calls, find phone | Work on the owner's watch (2026-12-23) |
| Notifications | Notification access was only allowed after the first try; to be confirmed |
| Buzz before turns | New in 0.5.0; not tried on the watch |
| Health sync | Steps (2026-12-23) and sleep (2026-12-24) match the watch; heart rate and the rest not confirmed one by one |
| History, CSV | Work on the simulated phone |
| Workouts, routes, GPX, automatic detection | New in 0.7.0; tested with made-up workouts, not tried on the watch |
| Step goal, heart-rate measuring, move and drink reminders | New in 0.6.0; not tried on the watch |
| Time, clock style, units, language, brightness, night dimming, raise to wake | New in 0.5.0; not tried on the watch |
| Phone page, music player, list of the watch's apps | New in 0.9.0; tested on a simulated phone with a pretend watch, not tried on the watch |
| Music controls, call pairing | Work on the owner's watch (2026-12-23) |
| Alarms | Work on the owner's watch: one added in the app rang (2026-12-24) |
| Sleep, blood oxygen, stress, HRV and loudness pages | Sleep matches the watch (2026-12-24); the others are tested with made-up readings only. The loudness record was only recognised by its header, so records that do not match their own totals are left out |
| Recording a workout with the phone | Works on the owner's phone (2026-12-24); saved every minute since 0.12.0 |
| Camera from the watch | Works on the owner's watch (2026-12-24) |
| Google Maps directions | Arrows work on the owner's watch with 0.12.0 (2026-12-24) |
| Notes, recent calls as a message | Work on the owner's watch (2026-12-24) |
| Name of the weather place | New in 0.10.0; tested on a simulated phone, not confirmed on the watch |
| Photo faces | Work on the owner's watch (2026-12-24) |
| Battery history, Health Connect | New in 0.11.0; tested on a simulated phone, not confirmed on the owner's phone |
| Contacts, quick replies, weather, watch faces page | New in 0.8.0; tested with a pretend watch on a simulated phone, not tried on the watch |

## Screenshots

<table>
<tr>
<td align="center"><img src="../docs/screenshots/today.png" width="200" alt="Steps, sleep and heart rate for the day"><br>Today</td>
<td align="center"><img src="../docs/screenshots/sleep.png" width="200" alt="Sleep stages for one night"><br>Sleep</td>
<td align="center"><img src="../docs/screenshots/workouts.png" width="200" alt="List of recorded workouts"><br>Workouts</td>
<td align="center"><img src="../docs/screenshots/directions.png" width="200" alt="Next turn from Google Maps: left in 200 m"><br>Directions</td>
</tr>
<tr>
<td align="center"><img src="../docs/screenshots/photo-face.png" width="200" alt="Making a watch face from a photo"><br>Photo face</td>
<td align="center"><img src="../docs/screenshots/music.png" width="200" alt="Playing a song stored on the phone"><br>Music player</td>
<td align="center"><img src="../docs/screenshots/calls.png" width="200" alt="Recent calls"><br>Phone</td>
<td align="center"><img src="../docs/screenshots/battery.png" width="200" alt="Watch battery over 7 days"><br>Battery</td>
</tr>
</table>

Taken on a simulated phone with made-up data.

## Install

1. Copy `WatchLink.apk` (in the project folder) to the phone and open it, or run `adb install -r WatchLink.apk`. Updates keep the pairing and settings.
2. Stop realme Link from holding the watch: force-stop it in Android settings.
3. Open Watch Link, tap **Connect**, allow the permission, and accept pairing on the phone and the watch.

If the watch refuses to pair, remove it in realme Link first. Sync your health data there beforehand. Afterwards you may need to pair realme Link again.

If something fails, open **Watch > Connection log** and copy it. The log leaves out message text, notifications and the pairing credential.

## If notification access is grey

Android blocks it for apps from outside a store. Open the phone's App info for Watch Link, tap the three dots, choose **Allow restricted settings**, then try the switch again.

## New in 0.12.0

- **Google Maps**: its notification names the road but not the direction, which is only in the arrow picture. Watch Link now reads the direction from the shape of that picture (`MapsShape.kt`): left, right, slight, sharp, U-turn, forks and roundabouts. All nine pictures collected from Google Maps 11.71 are read correctly. A picture it cannot read shows as a dot, and can be named under Directions > Its arrows. A roundabout shows no exit. Right at a turn, Google Maps leaves the distance out; that now counts as 0.
- **Recording a workout** is saved every minute, so a recording that Android cuts short is kept up to its last minute.

## New in 0.11.0

- **Photo face** (Watch faces > Make a face from a photo) builds a face file on the phone: the photo, the time, and if wanted the date, steps and battery. It uses only items and fields seen in faces made for this watch, and travels the same way as the Directions face. The watch may show a single-digit day or a 12-hour time without a leading zero, which would shift them a little.
- **Battery** saves a reading about every half hour while connected and works out the use per day from the last 14 days. A rise of 2% or more counts as charging. Readings older than 400 days are dropped.
- **Health Connect** (Android 14 and later) is off until turned on. It copies steps, distance, sleep, heart rate, blood oxygen and workouts, the last 30 days first. Watch Link only writes there. Records have fixed names, so sending a day twice does not double it. Not shared: stress, loudness, heart rate variability (the watch does not say which kind it measures), calories (active or total is unknown) and routes (their point times are estimates).

## New in 0.10.0

- **Alarms**: the watch numbers its unused alarm places 0. Sending those back made it ignore the whole table; they are now numbered properly.
- **Health pages**: tap a card on Today for a day, 7 days or 30 days. Watch Link shows what the watch measured. It cannot start an SpO2 measurement, and it gives no sleep score because the watch does not send one it can read.
- **Record a workout** uses the phone's GPS, so it needs the precise location while recording. Nothing is recorded unless started. Heart rate is added from what the watch measured in that time.
- **Camera** takes a photo when the watch's camera button or a volume button is pressed while the camera page is open. Android does not let an app open itself from the background, so then a notification appears to tap. Photos go to Pictures/Watch Link.
- **Google Maps** has no official way to share directions. Watch Link reads the notification it shows while navigating, so an update of Maps can break this. How it reads the direction changed in 0.12.0, see above. If no turns arrive, turn off Live updates in the Maps notification settings.
- **Notes** from another app come in through Share, or by selecting text and choosing **Note for the watch**. Android and the notes app do not let other apps read the notes directly. On the watch they appear as messages.
- **Send recent calls to the watch** sends the latest calls as one message, because the watch's own call log cannot be written.

## Phone, music and the watch's apps (0.9.0)

- **Phone** shows the phone's call history (the last 500 calls), contacts and a keypad, and places calls through Android. It asks for the contacts, call history and phone permissions only when used. What it shows is read from Android each time and is not stored or sent anywhere. Without the calling permission, and for emergency numbers, it opens the phone app with the number filled in.
- **Talking through the watch** needs the call pairing. Android then decides whether a call's sound goes to the phone or the watch.
- The watch keeps its own call log. No known command writes to it, so the phone's history cannot be copied there.
- **Music player** plays songs stored on the phone. Other players keep working; the watch controls whichever is playing. Copying songs to the watch is not possible here: the maker's documents do not give the byte format.
- **Apps on the watch** lists the built-in apps and where each one is handled. The list comes from [FoneArena's review](https://www.fonearena.com/blog/470586/realme-watch-5-review.html); the watch itself cannot be asked.

## Watch extras (0.8.0)

- **Alarms** are read from the watch before anything can be changed, and only the edited one is altered. They ring on the watch without the phone.
- **Quick replies** are off until turned on. A tap on the watch sends the reply at once, through the reply action of the original notification. It works for the last 20 messages passed on since the app started, in apps that offer such an action. If the app asks for the phone to be unlocked first, nothing is sent.
- **Contacts** on the watch are only the ones the owner adds, from Android's picker, the Phone page, or "Add the people I call most". The watch's list cannot be read, and sending ours replaces it.
- **Music** uses Android's notification access to see what is playing. It is off until turned on, and its screen closes before directions start.
- **Weather** is off until turned on. The phone's location, rounded to 0.1 degree (about 10 km), goes to Open-Meteo about once an hour while connected. The location is only updated while the app is open. The name of the place comes from Android's own lookup, which on most phones asks Google with the unrounded approximate location. Turning weather off deletes the place and the forecast from the phone.
- **Call pairing** asks Android to pair the watch's second Bluetooth address. Android may then also use the watch as a speaker for music.
- **Watch faces** can be shown, added from an `.iwf` file made for this watch (`GTX10`), and deleted after a confirmation. Only added faces can be deleted, not the ones named by the watch itself, the one showing, or the directions face.

## Workouts (0.7.0)

- Workouts and their routes arrive with the health sync, so that has to be on.
- The record layout is only known from outdoor walks. The app expects other sports to use the same one, which is not confirmed.
- Outdoor walk is the only sport number known. Others show as "Workout" until you name them in the app.
- Routes are drawn as a line without a map, because a map would need internet access. Only weather uses the internet.
- The watch gives route points no times, so the times in a GPX file are spread evenly over the workout.
- Automatic detection is read from the watch first. Switches the app does not know are sent back unchanged.

## Health (0.6.0)

- Off until turned on. While connected it syncs about every half hour, on connecting, and around 23:48.
- The watch only hands over the current day and the last night. Days without a sync are lost, and the last minutes before midnight can be missing.
- A night counts for the day it ends on. A repeated sync replaces the same stretch, so nothing is counted twice.
- Not known: whether realme Link can still read data that Watch Link has synced.
- Readings stay in the app's private storage. They can be exported as CSV or deleted under **Watch > Health monitoring**.
- Measuring heart rate through the day needs your age, because the watch wants its heart-rate zones in the same command.

## Everyday use (0.5.0)

- **Stay connected** keeps the link while the app is closed and after a phone restart. After a lost connection it tries again after 5 seconds, then less and less often, up to every 5 minutes. The phone's battery saver may still close the app; Today shows a shortcut to that setting.
- **Notifications** are off until turned on, and only come from chosen apps. Ongoing items such as downloads and music are skipped, repeats are dropped, and each notification can update at most 6 times a minute. Nothing is stored.
- **Calls** give one alert per incoming call. Talking on the watch needs the call pairing on the same page.
- **Find phone** rings for up to a minute, by default at full alarm volume with vibration, and puts the volume back afterwards. Flashing the camera light is optional.
- Settings are sent only when changed, except the time when **Keep the time right** is on. Brightness and night dimming are read from the watch first. Raise to wake and find phone cannot be read, so the app says when it has not set them yet.

## Directions from OsmAnd (0.4.0)

Turn on **Follow OsmAnd**, allow **Navigation** in OsmAnd's window, then start navigation in OsmAnd. The watch switches to the directions face, follows the route, and goes back to its previous face about 10 seconds after OsmAnd has no more turns. It keeps running with the phone locked (there is a notification with **Stop**), and reconnects if the watch drops out.

Turns further away than 1,550 m show as straight on, "more than 1550 m". Road names are not shown.

Tested with a stand-in for OsmAnd on a simulated phone. Not yet tried with the real OsmAnd or on a real trip.

## Directions face test

**Play a pretend route** installs our own full-screen watch face the first time (about 96 KB), then plays a made-up route on it for about 30 seconds and switches back to the previous face. The arrow travels as the weather code and the distance as the temperature, so the watch's real weather is overwritten until the weather is sent again. In 0.3.0 the face installed and showed on the watch, but only with the "no data" dot. 0.3.1 also turns on the watch's weather display and always sends a place name, as Gadgetbridge does, and the arrows then worked on the watch (2026-12-23).

The face is drawn by `tools/build_face.py` (needs Pillow). It is an ordinary uploaded face, so it can be deleted on the watch.

Version 0.2.0 used the watch's music screen. It worked on the watch, but the text was too small and the music buttons stayed visible, so it was removed.

## What it can send

Only pairing, battery and firmware queries, event acknowledgements, app registration, messages, the face list, showing a face, uploading a face file, deleting an added face, the weather record (used for weather and directions), alarms, contacts, quick replies, music, the settings listed above, workout detection, health data requests, and find watch. `protocol/Outgoing.kt` blocks everything else, including firmware and restart commands, deleting built-in faces, and any file that is not named as an uploaded face. The internet permission is used only for weather.

## Limits

- Android may still close the app to save battery.
- The buzz before a turn is a short message, so it may cover the arrow for a moment.
- Length limits for messages are cautious guesses.
- Symbols such as the turn arrow may not exist in the watch's font.

## Build

Needs JDK 21 and the Android SDK at `C:\Android\sdk` (see `local.properties`).

    .\gradlew.bat testDebugUnitTest assembleRelease

Protocol facts come from the [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) project (AGPL-3.0), whose source was read while writing this. The code here was written separately and is published under the same licence, [AGPL-3.0](../LICENSE).
