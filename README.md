Camera Stream
=============

**An old Android phone (Android 2.3 and newer, 2010 era) as a live camera on your own Wi-Fi. No cloud, no account, no ads.**

Install the app on the old phone, open it, and the screen shows its addresses:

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

Download
--------

Latest APK: **[Releases](https://github.com/ldijkman/camerastream/releases/latest)** › `CameraStream.apk`.
On the old phone allow "install unknown apps" (Android 8+) or "Unknown sources" (older Android).

Tips
----

* The camera only works while the app is open on screen. The screen dims after 30 seconds (Settings › Dim the screen); tap it to light it up.
* Keep the phone on the charger, out of the sun. Check the battery now and then: a phone that stays on the charger for months can swell.
* Settings: port, camera (front/back), resolution, picture quality (lower = faster on old phones), rotation.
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

License: ISC (see LICENSE).
