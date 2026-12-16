# Alpha TV Remote (Android source project)

A minimal, ad-free Android starter app for LG webOS Smart TVs.

## Status
This is an Android Studio source project, not a compiled APK. It has not been compiled or tested against your particular TV. It implements LG webOS secure WebSocket pairing, basic SSAP volume/channel/power-off commands, and pointer-socket setup for directional navigation. Power ON usually requires Wake-on-LAN and TV network standby support.

## Requirements
- Android Studio with Android SDK 35
- Internet connection for Gradle to download OkHttp
- LG TV and Android phone on the same Wi-Fi network
- TV network/remote-control settings must permit mobile-device control

## Build
1. Download the repository using GitHub's Code > Download ZIP option.
2. Extract the ZIP.
3. Open the `AlphaTVRemote` folder in Android Studio.
4. Let Gradle sync and download dependencies.
5. Select Build > Build Bundle(s) / APK(s) > Build APK(s).
6. Install the generated APK on your Android phone.

## Connect
1. Find the TV's IP address in its Network settings.
2. Enter that IP in the app.
3. Tap CONNECT / PAIR.
4. Accept the connection prompt on the TV if shown.

## Privacy
No ads, analytics, or remote server are included. The app stores the TV IP and pairing key locally. The sample currently trusts the TV's local TLS certificate without certificate pinning; use only on your trusted home network.

## Compatibility
Designed for LG webOS TVs using the SSAP WebSocket interface. Older LG NetCast/UDAP models may not be compatible.
