# CLAUDE.md: how we work on Camera Stream

Read this first in every new chat about this repo.

## Who and what

- Owner: **Dirk Lubèrth Dijkman**. Call him **Lubèrth**. GitHub: `ldijkman`.
- **Camera Stream** = an old Android phone as a live MJPEG camera on the home Wi-Fi. No cloud, no account, no ads. Fork of CameraServe (arktronic, Sasha Kotlyar, 2016, ISC): keep the credit in README and LICENSE.
- Made for our main app **Shelly & Tasmota Scan & Control** (repo `ldijkman/Tasmota-android-test`, website https://ldijkman.github.io/Tasmota-android-test/). That app needs no change for Camera Stream: it turns `http://phone:8080/stream` into `/snapshot` for the card picture (`camSnapOf`).
- Summary for AI readers: `llms.txt` (update it with every release).
- Download page for old phones (21 Dec 2026): `docs/index.html` → https://ldijkman.github.io/camerastream/ (GitHub Pages from `master` /docs; plain HTML, no script; big buttons to the latest Camera Stream + Scan & Control APKs, install steps, "very old phone" USB tip). Keep the APK sizes there up to date.

## Lubèrth's rules

- **Ask before changing the app, and before every release.** An explicit request counts as the go-ahead. He answers "Yes".
- **Short answers**, English only (also in the app).
- **Never commit secrets.** The signing key is only in the repo encrypted (`.github/signing/key.p12.enc`); its password is the repo secret `KEY_PASS`, which only Lubèrth sets (the sandbox proxy blocks the secrets API). Never print or store the password.
- Screenshots: local IPs (10.x, 192.168.x), Wi-Fi names are fine to show; hide anything reachable from the internet and private papers/letters in camera pictures.

## Code

- `app/src/main/java/com/arkconcepts/cameraserve/` (namespace stays `com.arkconcepts.cameraserve`, applicationId is `nl.dijkman.camerastream`):
  - `MainActivity.java`: camera preview, JPEG frames (`setJpegFrame`, `waitForFrame`), only encodes while `MjpegServer.getClients() > 0` or a snapshot asked frames (`wantFramesUntil`); 2 s tick updates the green info box (`updateInfo`) and dims the screen.
  - `MjpegServer.java`: the server socket, client counter (`clientIn`/`clientOut`), `isLocal()` (site-local, loopback, link-local, 100.64/10).
  - `MjpegSocket.java`: routes per request: `/snapshot.jpg|/snapshot|/shot.jpg|/jpg|/photo.jpg`, `/` (the HTML page in `page()`), `/status`, `/favicon.ico` (404), anything else = MJPEG stream (boundary `CameraStreamBoundary`).
  - `SettingsActivity.java` + `res/xml/preferences.xml`, `SsdpAdvertiser.java` (no Apache HTTP), `BootupReceiver.java`, `AndroidApplication.java`.
- No support libraries (framework `Activity`, themes `Theme.Black` / Holo / Material), so `minSdk 9` (Android 2.3) keeps working. Don't add AndroidX or anything that raises minSdk.
- Layout `res/layout/activity_main.xml`: SurfaceView, `#info` TextView (green `#3ddc84` monospace), settings + flip ImageButtons.

## Build and release

- `.github/workflows/build.yml` runs on every push (Gradle 8.7, AGP 8.5.2, JDK 17): `assembleRelease`, signs with apksigner v1/v2/v3 using `KEY_PASS` + `.github/signing/key.p12.enc`, prints `aapt dump badging`.
- **A release is published only from `master` when `versionCode` is higher** than the `versionCode: N` in the last release body. Tag `v<versionName>-build-<run>`, file `CameraStream.apk`. Without `KEY_PASS`: a throwaway test key and no release.
- Release steps (after Lubèrth's yes): raise `versionCode` + `versionName` in `app/build.gradle`, add the version to `llms.txt`, push, check `gh api repos/ldijkman/camerastream/releases/latest -q .tag_name`, and download the asset with `gh api -H "Accept: application/octet-stream" repos/ldijkman/camerastream/releases/assets/<id>` to check it (`gh release download` is blocked here).
- Commits that only change docs: add `[skip ci]`.
- The main app's handover (`CLAUDE.md` in `ldijkman/Tasmota-android-test`) also has a Camera Stream line: keep it in step.

## History

- 2.0 (versionCode 2, 20 Dec 2026): first release of the fork. Tested by Lubèrth on an old phone at 10.10.100.118:8080 (page + live picture in Chromium, card + tile in the app).
- 2.1 (versionCode 3, 20 Dec 2026): `/` page links to the Scan & Control website and this repo.
- 2.2 (versionCode 4, 20 Dec 2026): Settings › Harder to exit: Back twice to stop, hide the bottom buttons (immersive, 4.4+), come back after 1 minute when left with Home/Recents (Android 9 and older), optional screen pinning (5+). Settings › About: website, GitHub, "Like this app? I like coffee" (PayPal).
- 2.3 (versionCode 5, 20 Dec 2026): Settings › About › Check for updates (`Updater.java`: GitHub API latest release, versionCode from the release body, downloads the .apk from this repo's releases only, checks package name + signing key, installer via `ApkProvider` (API 24+) or a world-readable file (older); TLS 1.2 switched on for Android 4.1–4.4; Android 2.3 cannot reach GitHub: dialog with the manual way).
- 2.4 (versionCode 6, 20 Dec 2026): the version shows on the camera screen (under the addresses); first release to test Settings › Check for updates from 2.3.
- 2.5 (versionCode 7, 20 Dec 2026): Settings › Discoverable with SSDP on by default (an untouched setting counts as on), with a line that the Scan & Control app (29.05+, Cameras › Find cameras, and PC 1.34) finds the phone by the SSDP answer `X-Stream-Location: http://<phone>:8080/stream`.
- 2.6 (versionCode 8, 20 Dec 2026): Settings has "× Close settings" (back to the camera) as the first and the last item (`close_top`, `close_bottom` → `finish()`).
- 2.7 (versionCode 9, 21 Dec 2026): Settings › "Which camera" (dialog "Which camera should film?") names the lenses so a child understands: "Back camera: looks away from you (the main one)", "Front camera: looks at you (selfie side)", "Back camera 2: another lens on the back" (`SettingsActivity.camNames`, from Camera.CameraInfo.facing); was "Cam 1/2/3".
- 2.8 (versionCode 10, 21 Dec 2026): small QR code of the live address (`http://<phone>:8080/stream`) at the bottom middle of the camera screen; tap = big (3/4 of the screen, sharp, address under it), tap or Back closes; hides when the screen dims; redrawn when the address changes. Own encoder `Qr.java` (byte mode, level M, versions 1-10; port of the PC version's qr_matrix, same output, checked with OpenCV).
- 2.9 (versionCode 11, 21 Dec 2026): Settings › About › "Check for updates" in green (#3ddc84) and bold (SpannableString title in `SettingsActivity`), so it stands out. Lubèrth picked option A of 4 mockups.
- 2.10 (versionCode 12, 21 Dec 2026): date + time stamp in the picture (stream + snapshots, not on the phone screen). Settings › Time stamp: Off / a bottom left white with black outline (default) / b top left in a black box / c bottom right small, minutes only / d top bar with the camera name (Settings › Camera name, empty = phone model). Format d/M/yyyy HH:mm:ss. `Stamp.java`: text drawn once per second (minute for c) on a small ARGB bitmap, then blended into the NV21 Y plane + VU pulled to grey under it, after rotation, only for NV21 previews. Lubèrth picked "user selects" from 4 mockups.
- 2.11 (versionCode 13, 21 Dec 2026): time stamp and camera name each in one of 6 places (top/bottom × left/middle/right) or off (Settings › Time stamp (d/m/yyyy) = `stamp_pos` default bl, Camera name in the picture = `name_pos` default off, Camera name, Text look = `stamp_look` outline|box); same place = one line "name  time"; 2.10 `stamp` styles carried over once; the same labels on the phone screen (`scr_*` TextViews, top-left under the address box, bottom ones 100dp up above the buttons, updated every second, hidden while dimmed). Lubèrth drew the 6 places on paper.
- 2.12 (versionCode 14, 21 Dec 2026): Settings › Date format (`date_fmt`: dmy = dd/MM/yyyy default, mdy = MM/dd/yyyy; day and month always 2 digits); Settings list padded 12dp left / 88dp right (`getListView().setPadding`) so the checkboxes stay away from the 3 Android buttons in landscape; "Like this app? I like coffee" in coffee-with-milk colour #C8A27A, bold.
- 2.13 (versionCode 15, 21 Dec 2026): Settings renamed "Time position" (`stamp_pos`) and "Camera name position" (`name_pos`) with clear summaries ("Top right: where the date and time show in the picture", "…: together with the time, on one line" when both share a place, "Off: no … in the picture").
- 2.14 (versionCode 16, 21 Dec 2026): Settings › Away from home (Tailscale): "Tailscale: ON/OFF" switch (asks the Tailscale app to connect/disconnect, like our Scan & Control app), "Turn Tailscale on when the camera starts", "Open the Tailscale app" (or Play Store); the camera screen shows an "Away: http://100.x:8080/stream" line while Tailscale is on.
- 2.15 (versionCode 17, 21 Dec 2026): camera screen: "● Tailscale ON / ○ OFF" button under the address box (only when the Tailscale app is installed; tap = connect/disconnect), and a second QR code "Away" (Tailscale 100.x address) next to "Home" while Tailscale is on; tap either for the big QR (titled Home Wi-Fi / Away (Tailscale)).
- 2.16 (versionCode 18, 21 Dec 2026, test, not yet on a phone): Sound for a baby camera, off by default (Settings › Sound or the Sound button). `Mic.java` (AudioRecord, 16 kHz mono 16-bit, falls back to 8/11/22/44 kHz; only while the camera screen is open, stops in onStop): live sound at `/audio.wav` (also `/audio`, `/sound.wav`, endless WAV, 2 s ring, slow listeners skip ahead), loudness 0-100 (-60..0 dB, falls slowly) in `/status` (`sound`, `level`, `listeners`) and on the `/` page (player + level bar, green/orange/red, every second). Camera screen: menu bar at the bottom (Sound with a 5-block meter, Tailscale ON/OFF (moved from under the address box), QR (icon = the real QR, tap = big), Flip, Settings; Android's own icons; hidden when dimmed); info box adds the Sound address and "N listening". RECORD_AUDIO asked when switched on (Android 6+). APK 81 KB (release v2.16-build-37).
- 2.17 (versionCode 19, 21 Dec 2026): the QR item in the menu bar shows / hides the small Home/Away QR codes on the camera screen (pref `qr_show`, default on, `showQrRow`; label "QR" white / "QR hidden" grey); tap a small QR for the big one, as before. Page `/`: the Listen button plays the sound with the browser's Web Audio (fetch stream, own WAV parsing, ~0.25 s ahead, drops pieces when more than 1 s behind, reconnects after 1.5 s); the plain `<audio>` player waited ~7 s before playing an endless WAV in Chrome (Lubèrth: "play button no good"). Old browsers without fetch streams open `/audio.wav` directly. **Listen tested OK by Lubèrth 21 Dec 22:40** ("yes this is better"; A40 as camera).
- 2.18 (versionCode 20, 21 Dec 2026): Lubèrth: "there is no babylink on screen". While Sound is ON the info box starts with an orange bold line `Baby:     http://<phone>:8080/  picture + sound` (SpannableStringBuilder; the 2.16 "Sound: …/audio.wav" line is gone), the Home QR becomes the **Baby** QR (label "Baby" in orange, encodes the page `/` instead of `/stream`), the Away QR and Away line point to `/` too, the big QR says "…: picture + sound" with the hint "tap Listen for the sound" (`qrHomeLbl`, `qrHint` ids); `applySound` calls `updateInfo` so it changes at once. Page `/` links `/audio.wav` (for VLC) while Sound is on. Sound OFF = everything as before (`/stream`).
- 2.19 (versionCode 21, 21 Dec 2026): while Sound is ON a third small QR **Stream** sits in the middle (Baby · Stream · Away) = the bare live picture `http://<phone>:8080/stream` (for the Scan & Control app, VLC); tap = big "Stream: live picture, no sound" (`qrStreamBox`, `setStream`, `bigStream`). Sound OFF = Home (+ Away) as before.
- 2.20 (versionCode 22, 21 Dec 2026): while Sound is ON the Away QR label says **Baby away** (orange) and the big QR "Baby away (Tailscale): picture + sound" (it already opened the Baby page `/` since 2.18).
- 2.21 (versionCode 23, 21 Dec 2026): the "Baby away" QR label is green (#3ddc84, like Away), not orange (Lubèrth).
- 2.22 (versionCode 24, 22 Dec 2026): who is there. Settings › Viewers position (`count_pos`, off by default, 6 places like the time): "2 watching, 1 listening" burnt into the picture (`Stamp.viewers()`, third label; same place = one line with name/time; also on the phone screen labels). The page `/` shows a label over the picture top right ("👀 2 watching · 1 listening", from `/status` clients + listeners; sound off = watching only).
- 2.23 (versionCode 25, 22 Dec 2026): the "👀 N watching" label over the picture on the page `/` is gone again (Lubèrth); the count only shows burnt into the picture (Settings › Viewers position).
- 2.24 (versionCode 26, 22 Dec 2026): which Wi-Fi (`Wifi.java`). Camera screen line `Wi-Fi:    <name> · 5 GHz · signal good|ok|weak` (red when weak; name left out on Android 8.1+ without location permission, no permission asked). `/status` adds `wifi` {name, ghz, rssi, signal}, `you` (viewer address) and `via` (home Wi-Fi / away (Tailscale) / this phone / internet). Page `/`: "📶 Camera Wi-Fi: …" under the picture (green/orange/red, refreshed every 5 s) + "You: 10.10.100.23 · home Wi-Fi" (a browser can't tell the viewer's Wi-Fi name).
- 2.25 (versionCode 27, 22 Dec 2026): the QR menu button no longer shows a pop-up (Lubèrth). Wi-Fi name on Android 8.1+: asks for location once after the camera permission (`askLocation`, pref `loc_asked`, FINE + COARSE in the manifest); while the name is hidden the Wi-Fi line says "(tap: show name)" or "(tap: Location on for the name)" and a tap on the info box asks again / opens the app's Android settings (Android won't ask any more) / opens Location settings.
- 2.26 (versionCode 28, 22 Dec 2026): Wi-Fi item first in the menu bar (`mbWifi`, `setWifiItem`, `wifiIcon` = drawn icon with 3 arcs lit by the signal, grey arcs + red dot = no Wi-Fi): label = network name (or "Wi-Fi" when Android hides it, "No Wi-Fi" in red); tap = Android's Wi-Fi switcher (`Settings.Panel.ACTION_WIFI` pop-up on Android 10+, else Wi-Fi settings with no come-back timer). Like the Wi-Fi card in Scan & Control.
- 2.27 (versionCode 29, 22 Dec 2026): the page `/` has the camera name in the browser tab ("Garden · Camera Stream") and as a green heading above the picture (`MjpegSocket.camName()` = Settings › Camera name, empty = phone model); `/status` adds `camera`.
- Video (3:46): https://ldijkman.github.io/Tasmota-android-test/#video-shelly-tasmota-camera-stream (made in the main repo: `tools/video/*camerastream*`).

## Ideas not done

- Optional password (basic auth) for the stream.
- Keep streaming with the screen off (foreground service) on newer phones.
- `tas_cams` (the app's camera list) is not in the main app's house store yet.
