Camera Stream
=============

**An old Android phone (Android 2.3 and newer, 2010 era) as a live camera on your own Wi-Fi. No cloud, no account, no ads.**

📥 **[Download CameraStream.apk (130 KB)](https://github.com/ldijkman/camerastream/releases/latest/download/CameraStream.apk)** ·<br>
📱 **On the old phone, open [ldijkman.github.io](https://ldijkman.github.io/) and tap the big green download button** (GitHub itself is hard to use on old phones). Simple download page: [ldijkman.github.io/camerastream](https://ldijkman.github.io/camerastream/).<br>
<img src="docs/img/qr-camerastream-apk.png" alt="QR code: download CameraStream.apk" width="140"><br>
📷 Scan with the old phone to download the newest CameraStream.apk.<br>
all versions: [Releases](https://github.com/ldijkman/camerastream/releases).<br>
On the old phone allow "install unknown apps" (Android 8+)<br>
or "Unknown sources" (older Android).

Install the app on the old phone and open it. It first asks **What is this phone?** (Camera, Baby camera or Watch). Then the screen shows its addresses:

| What | Address |
|---|---|
| Live picture (MJPEG) | `http://<phone>:8080/stream` |
| One picture (JPEG) | `http://<phone>:8080/snapshot.jpg` |
| Small page with the live picture | `http://<phone>:8080/` |
| Status for apps (JSON) | `http://<phone>:8080/status` |

Works in any browser, VLC, Motion, Frigate, Home Assistant (MJPEG IP camera), and in
[Shelly & Tasmota Scan & Control](https://ldijkman.github.io/Tasmota-android-test/): ☰ › 📷 Cameras › ➕ Add a camera by its address,
type `http://<phone>:8080/stream`. The card then shows a fresh picture every 15 seconds (from `/snapshot`), tap it for live video.
Away from home: Tailscale (100.x addresses are allowed, like the home network).

👀 Watch, listen and talk with your own phone
--------------------------------------------

Install Camera Stream on your own Android phone too and choose **Watch** (or tap Watch in the bar at the bottom, or the Camera Watch icon).
It finds the camera phone on your Wi-Fi by itself, or you type the address it shows (home or Tailscale).

* **Listen:** hear the room, with a sound meter. Sound must be on on the camera phone.
* **Talk:** tap to start and tap again to stop, or hold it while you talk. Your voice comes out of the camera phone. Turn its media volume up. Talk back can be switched off there (Settings › Sound and talk).
* **Alarm:** switches on together with Listen, or with its own button. Your phone beeps and vibrates when the camera is gone for 15 seconds, when the camera app is closed, or when its sound goes off while you listen. It works with the screen off too. When the camera is back, it stops and shows from when to when the camera was gone. **Only your own phone beeps, the camera phone next to the baby stays silent.**
* **Cry alert:** tap **Alarm** and choose from how loud: soft sounds too, normal, or only loud crying. Your phone rings with its own tune when it stays loud in the baby's room for a few seconds, also with the screen off and without Listen. One bang does not ring. **Stop for 5 minutes** gives you time to go there; still loud after that, it rings again. It hears loudness only, so a dog or a TV rings too.
* **Lullaby:** tap **Lullaby** and the camera phone plays old lullabies in the baby's room, on a soft organ, music box, flute, humming, harp or soft strings: Brahms' Lullaby, Slaap kindje slaap, Ik ga slapen, Twinkle twinkle, Silent night and 5 more, one song or all of them, for 15, 30 or 60 minutes, then it fades out. A slider sets how loud, also while it plays. It is quiet while you talk. Start soft, and keep the phone 2 meters or more from the baby. Both phones need 2.34 (soft organ and slider: 2.37; flute, humming, harp, soft strings: 2.38). The music should not set off the cry alert, but that is not tested with real crying yet: try both together before you count on it.
* **Install it on another phone:** tap **Share app** (the small green QR code in the menu bar) and scan the big code with the other phone: it downloads the newest version. No QR scanner? Type `ldijkman.github.io/camerastream` there.
* **Address box in the way?** Tap it: only the main address stays. Tap again to see everything. The app remembers it.

An extra help, not a medical baby monitor. Try both alarms once before you count on them: switch off Wi-Fi on the camera phone, and make some noise next to it.

<p>
<img src="docs/img/first-question.jpg" alt="First start: What is this phone? Camera, Baby camera or Watch" width="280">
&nbsp;
<img src="docs/img/watch-alarm.jpg" alt="Camera Watch: red alarm box, no connection to the camera, Stop the alarm" width="280">
</p>

🎬 Video: how it works (4 min)
------------------------------

<a href="https://ldijkman.github.io/Tasmota-android-test/#video-shelly-tasmota-camera-stream"><img src="docs/img/video-poster.jpg" alt="Video: Camera Stream, an old phone as a live camera" width="300"></a>

**[▶ Watch the video](https://ldijkman.github.io/Tasmota-android-test/#video-shelly-tasmota-camera-stream)**: how the old phone sends its picture over your own Wi-Fi, the addresses, our app, and why it is careful with old phones.

Used in our free app: Shelly & Tasmota Scan & Control
-----------------------------------------------------

Camera Stream is made for **[Shelly & Tasmota Scan & Control](https://ldijkman.github.io/Tasmota-android-test/)**,
a free Android app (also for PC) that finds and switches Tasmota, Shelly, Philips Hue, IKEA DIRIGERA, WiZ and OpenBeken
devices on your own Wi-Fi. No cloud, no account, no ads. ✓ Tested OK on Lubèrth's old phone (20 Dec 2026).

The old phone's camera shows up next to the switches: as a card with a fresh picture, as a tile, and live on the Cameras screen.

<p>
<img src="docs/img/app-tile.jpg" alt="The old phone camera as a tile in the app, between WiZ, IKEA and Hue" width="300">
&nbsp;
<img src="docs/img/app-cameras.jpg" alt="Cameras screen: two ESP32-S3 cameras and the old phone stream" width="240">
</p>

<p><img src="docs/img/app-cards.jpg" alt="Camera cards in a group in the app" width="260"></p>

* 🌐 Website: <https://ldijkman.github.io/Tasmota-android-test/>
* 📲 Download the app (APK): <https://github.com/ldijkman/Tasmota-android-test/releases/latest><br>
  <img src="docs/img/qr-scancontrol-apk.png" alt="QR code: download the Scan &amp; Control APK" width="140"><br>
  📷 Scan with the phone you watch on to download it.
* ▶️ Try it in your browser, live demo: <https://ldijkman.github.io/Tasmota-android-test/demo/>
* 🦴 Old phone as camera, how to: <https://ldijkman.github.io/Tasmota-android-test/nerd.html#old-phone-cam>
* 📷 ESP32-S3 camera for about €10, no cloud: <https://ldijkman.github.io/Tasmota-android-test/nerd.html#esp32-cam>
* 🔧 Flash an ESP32-S3 camera from your browser: <https://ldijkman.github.io/Tasmota-android-test/cam-flash.html>
* 🎬 Video, cameras in the app (6 min): <https://ldijkman.github.io/Tasmota-android-test/#video-shelly-tasmota-esp32-camera>
* 💻 App source code: <https://github.com/ldijkman/Tasmota-android-test>
* 💬 Questions: [Telegram t.me/Tasmota_Shelly](https://t.me/Tasmota_Shelly) · [Discussions](https://github.com/ldijkman/Tasmota-android-test/discussions)
* 📺 YouTube: <https://youtube.com/@luberthdijkman>

**In the app:** ☰ › 📷 Cameras › ➕ Add a camera by its address › `http://<phone>:8080/stream`.
Drag the card into a group (e.g. "Garden"); the group then counts it, and Tiles shows it in that group too.

✓ Tested phones
---------------

* Lubèrth's old phone, Camera Stream 2.0 (20 Dec 2026)
* **Samsung Galaxy S3 mini** (2012, Android 4.1), Camera Stream 2.1 (20 Dec 2026) 🦕

<img src="docs/img/s3mini.jpg" alt="Galaxy S3 mini from 2012 streaming with Camera Stream 2.1" width="360">

Got it running on another phone? Tell us which one (and its Android version) in [Discussions](https://github.com/ldijkman/camerastream/discussions).

Watch on a computer (Windows, Mac, Linux)
-----------------------------------------

A small viewer for a PC or laptop you leave on: live picture, listen, **talk back**, cry alert, camera-gone alarm and a lullaby — like Watch, on a big screen. One Python file, nothing to install.

**Windows** (no Python needed): download and double-click
[CameraStreamViewer.exe](https://github.com/ldijkman/camerastream/releases/download/viewer/CameraStreamViewer.exe)
(old / 32-bit Windows: [CameraStreamViewer-32bit.exe](https://github.com/ldijkman/camerastream/releases/download/viewer/CameraStreamViewer-32bit.exe)).

**Mac / Linux:**
1. Install [Python 3](https://www.python.org/downloads/) (usually already there).
2. Download [`pc/camera-view.py`](https://github.com/ldijkman/camerastream/releases/download/viewer/camera-view.py).
3. Run `python3 camera-view.py`.

It opens in Chrome, Edge or Chromium (needed for Listen and Talk). Tap **Find cameras**, pick the camera phone, then Listen / Talk / Cry alert / Lullaby. Everything stays on your own network — no cloud.

Download
--------

📥 **[Download CameraStream.apk (130 KB)](https://github.com/ldijkman/camerastream/releases/latest/download/CameraStream.apk)** ·<br>
📱 **On the old phone, open [ldijkman.github.io](https://ldijkman.github.io/) and tap the big green download button** (GitHub itself is hard to use on old phones). Simple download page: [ldijkman.github.io/camerastream](https://ldijkman.github.io/camerastream/).<br>
<img src="docs/img/qr-camerastream-apk.png" alt="QR code: download CameraStream.apk" width="140"><br>
📷 Scan with the old phone to download the newest CameraStream.apk.<br>
all versions: [Releases](https://github.com/ldijkman/camerastream/releases).<br>
On the old phone allow "install unknown apps" (Android 8+)<br>
or "Unknown sources" (older Android).

Tips
----

* QR code: at the bottom of the camera screen (QR in the bar shows or hides it). Tap it to make it big, then scan it with the camera of the other phone (or the phone with our app).
* Baby camera with sound: tap Sound in the bar at the bottom. The camera screen then shows an orange **Baby** address and QR code: open it on the other phone for the picture, and tap Listen for the sound. Keep that phone out of the baby's room, or you hear an echo.
* Date, time and camera name in the picture and on the phone screen (e.g. 21/12/2026 17:09:05, or 12/21/2026 in Settings › Text in the picture › Date format). There too, Time position / Camera name position: pick one of 6 places (top or bottom: left, middle, right) or off.
* Watch from anywhere with Tailscale (the free Tailscale app, Android 8+): the camera screen has a Tailscale ON/OFF button and a second QR code "Away" (100.x address). In Settings › Away from home (Tailscale) you can also let it switch on when the camera starts.
* Keep the app up to date: Settings › Check for updates.
* Changed your mind about "What is this phone?" Pick again in Settings.
* Sharper picture: Settings › Picture › Picture size. HD and Full HD show up when the phone's camera has them (Full HD uses a lot of Wi-Fi). Pictures per second is there too.

<img src="docs/img/cam-stamp-garden.jpg" alt="The stream with the date and time top right and the camera name Garden at the bottom" width="360"><br>
<sub>The stream in a browser: date and time top right, camera name “Garden” bottom middle.</sub>

<img src="docs/img/cam-phone-screen-qr.jpg" alt="The old phone's own screen: addresses, date and time, camera name and the QR code at the bottom" width="560"><br>
<sub>The old phone's own screen: addresses top left, time and name in the same places, QR code at the bottom (tap = big, scan it with the other phone).</sub>

<a href="https://ldijkman.github.io/Tasmota-android-test/#video-shelly-tasmota-baby-camera"><img src="docs/img/poster-baby-camera.jpg" alt="Video: an old phone as baby camera, picture + sound" width="300"></a><br>
<sub>🎬 Video (5 min): the old phone as baby camera, step by step. Tap the picture to watch it on our website.</sub>

<img src="docs/img/cam-baby-qr.jpg" alt="Camera screen with Sound on: orange Baby address, three QR codes Baby, Stream and Away, menu bar at the bottom" width="560"><br>
<sub>Sound on: the orange <b>Baby</b> address and three QR codes: Baby (picture + sound), Stream (picture only), Away (Tailscale).</sub>

<img src="docs/img/cam-baby-qr3.jpg" alt="Camera screen with Sound on: Baby, Stream and Baby away QR codes, sound meter in the menu bar" width="560"><br>
<sub>Sound on with Tailscale: Baby (home Wi-Fi), Stream (picture only) and Baby away (from anywhere). The Sound meter in the bar shows how loud it is.</sub>

<img src="docs/img/cam-baby-page.jpg" alt="The Baby page in a browser: live picture, Stop listening button and sound bar" width="360"><br>
<sub>The Baby page on the other device: live picture, Listen / Stop listening and a sound bar.</sub>

* The camera only works while the app is open on screen. The screen dims after 30 seconds (Settings › Keep it running › Dim the screen); tap it to light it up.
* Keep the phone on the charger, out of the sun. Check the battery now and then: a phone that stays on the charger for months can swell.
* Settings › Picture: camera (front/back), size, pictures per second, quality (lower = faster on old phones), rotation. The port is under Advanced.
* Pictures are only made while somebody watches (or asks for a snapshot): that saves power and heat.
* Only devices on your home network and Tailscale can watch, unless you switch on "Allow access from all IPs" (not safe: no password).
* "Run on startup" works on older Android; Android 10 and newer don't allow apps to open themselves after a reboot.

Building
--------

GitHub Actions builds the APK on every push (`.github/workflows/build.yml`, Gradle 8.7, Android Gradle Plugin 8.5, JDK 17).
No support libraries, so `minSdk 9` still works. A release is published from `master` when `versionCode` goes up and the
repository secret `KEY_PASS` (the signing key password) is set.

Credits
-------

Camera Stream is a fork of **[CameraServe](https://github.com/arktronic/cameraserve)** by Sasha Kotlyar (ARKconcepts), ISC License, 2016.
Thank you! Changes in this fork (2026, Lubèrth Dijkman, written together with Claude by Anthropic):
builds again with today's tools, `/stream` `/snapshot.jpg` `/` `/status` addresses, address on screen, screen dimming,
picture quality setting, pictures only made when needed, Tailscale allowed, camera permission on Android 6+, no Apache HTTP library.

For AI readers: [llms.txt](llms.txt).

License: ISC (see LICENSE).

📥 **[Download CameraStream.apk (130 KB)](https://github.com/ldijkman/camerastream/releases/latest/download/CameraStream.apk)** ·<br>
📱 **On the old phone, open [ldijkman.github.io](https://ldijkman.github.io/) and tap the big green download button** (GitHub itself is hard to use on old phones). Simple download page: [ldijkman.github.io/camerastream](https://ldijkman.github.io/camerastream/).<br>
<img src="docs/img/qr-camerastream-apk.png" alt="QR code: download CameraStream.apk" width="140"><br>
📷 Scan with the old phone to download the newest CameraStream.apk.<br>
all versions: [Releases](https://github.com/ldijkman/camerastream/releases).<br>
On the old phone allow "install unknown apps" (Android 8+)<br>
or "Unknown sources" (older Android).
