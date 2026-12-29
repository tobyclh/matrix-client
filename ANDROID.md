# Android builds

## Build requirements

- Common dependencies mentioned in [README.md](README.md)
- Android SDK platform 37
- Android NDK
- `cargo-ndk`
- Rust targets `aarch64-linux-android`, `armv7-linux-androideabi`, `i686-linux-android`, `x86_64-linux-android`

## Build

The release variant uses `chat.schildi.revenge` and produces an unsigned APK.
For a local arm64 build, run

```shell
./gradlew :androidApp:assembleRelease -PandroidAbi=arm64-v8a
```

Sign `androidApp/build/outputs/apk/release/androidApp-release-unsigned.apk`
with Android SDK Build Tools `apksigner` and verify it with
`apksigner verify --print-certs` before installation. In-place upgrades need
the installed release certificate and a compatible version code. Override
the UTC default `yyMMdd00` with `-PandroidVersionCode=...` when needed.

The fork stores its base64 PKCS#12 keystore and password separately as
`ANDROID_KEYSTORE_BASE64` and `ANDROID_KEYSTORE_PASSWORD` in the protected
GitHub Actions environment `android-release`. Keep signing material out of
the source tree and build logs.

Release builds default to all four ABIs. A previous installation with the
`.debug` suffix has separate app storage. Installing a release leaves that
installation and its data in place.

## Measuring room opens

Enable the opt-in timer before starting a fresh app process. Use the same
release variant, account, rooms and display for both runs.

```shell
adb shell setprop log.tag.ScOpen DEBUG
adb logcat -T 1 -v raw -s ScOpen:I
```

Open a read room, return to the inbox at the bottom of the timeline, then
repeat within a minute. Measure first visits separately from warm reopens.
For notifications, target the same recent message in each run. Group records
by the monotonic start time in `id`. Each `us` value is elapsed microseconds
from touch release for inbox taps or from decoded destination handling for
intents. The latter excludes Android notification delivery and process startup.

For immediate repeats, look for `roomReuse` between `roomLookup` and
`liveTimeline`. The client keeps at most eight eligible live rooms for 60
seconds after closing them at the bottom of the timeline. The
`roomRetained` marker records release into this pool. On a miss,
`roomHandoff` records when inbox navigation started the lookup early.
Restart the process to test disk restoration without an idle SDK room.
The app prepares the eight most recently written snapshots per login on
a background dispatcher. Open the same room again after the inbox appears.
Look for `snapshotPrepared` on the first visit and `snapshotDraw` after the
restart. A count of zero on preparation means no eligible messages were
captured. `previewDraw` includes the shorter in-process text fallback.

Snapshots are limited to 12 eligible rows per room and expire for display
after 24 hours. They require the same login, joined membership, latest message and
timeline filters. They are read-only and cannot trigger read receipts.
Android stores the per-login key in Android Keystore. Desktop stores it
separately from the cache under the session data directory. The desktop
key is accessible to processes with access to that directory.

Record the ART compilation state for each build. A new sideload can
report `verify`. To measure ahead-of-time compilation separately, run
`adb shell cmd package compile -m speed -f chat.schildi.revenge`,
restart the process and repeat. This uses additional storage and can
be superseded by a package update. Check the state with
`adb shell dumpsys package chat.schildi.revenge`.

Compare median and p90 for `previewDraw` and `liveDraw` separately. For a
focused intent use `targetPreviewDraw` and `targetDraw` to require the exact
event. A missing preview is a cache miss or a live list that won the race.
`localFocus` records when the live list avoided a separate thread lookup and
focused timeline. Draw timings cover Compose drawing through the first row,
excluding compositor and display latency.

Clear the property with `adb shell 'setprop log.tag.ScOpen ""'` and restart
the app process to disable tracing. Records omit account, room and event IDs
and message content.
