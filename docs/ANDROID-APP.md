# Android application

SciNET-Link is a native Android app written in Kotlin. Its interface is built with Jetpack Compose and Material 3 components.

## Main interface

The main screen is a live mesh view. It displays the local node and the peers known to the current topology. Directly connected peers can be opened to see their actions, connection quality, and latency.

The local device menu includes:

- **Broadcast** conversation
- **SciNET Drop**
- **Share SciNET Link APK**
- **Rename device**

A connected peer's menu includes file sending, folder sending, text messaging, and radio actions. The mode switch selects **Mesh Transfer** or **Mesh Radio**.

The Profile screen contains developer links, issues, changelog, License, Copyright, Trademarks, app version/update status, and live network logs.

## Foreground peer service

When the main activity starts, it starts `PeerNetworkService` as a foreground service. The service hosts the local endpoint on port `8765` and continues peer discovery while its foreground notification is active.

The notification reports whether the node is discovering peers or using the microphone for a radio session. It also exposes a stop action. The service returns `START_STICKY` for normal starts.

Android may apply its own background execution and battery restrictions. A foreground service improves continuity, but it does not guarantee uninterrupted networking on every device under every power policy.

## Permissions

The manifest declares permissions for:

| Permission | Used for |
| --- | --- |
| `INTERNET` | Local HTTP/WebSocket traffic and update metadata requests |
| `ACCESS_NETWORK_STATE` | Inspect available networks and network changes |
| `ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE` | Read Wi-Fi state and support local network operations |
| `CHANGE_WIFI_MULTICAST_STATE` | Acquire the multicast lock used by NSD/mDNS |
| `NEARBY_WIFI_DEVICES` | Wi-Fi-related operations on newer Android versions |
| `ACCESS_FINE_LOCATION` (up to API 32) | Legacy Android Wi-Fi/network discovery requirements |
| `CAMERA` | Scan pairing and sharing QR codes |
| `RECORD_AUDIO` | Voice notes and Mesh Radio |
| `MODIFY_AUDIO_SETTINGS` | Configure communication audio routing |
| `FOREGROUND_SERVICE` and service-type permissions | Keep the peer service running as a foreground service |
| `POST_NOTIFICATIONS` | Show incoming-message and service notifications where required |
| `REQUEST_INSTALL_PACKAGES` | Support the APK update installation flow |

Some permissions are requested only when the related feature is used. Android version and device policy determine the exact runtime prompt behavior.

## File access

File and folder selection uses Android's document and content APIs. The app keeps the granted content URI and reads the selected content when it needs to send it.

Completed file transfers use MediaStore on Android 10 and newer. Older supported Android versions use the app-specific external Downloads directory.

## Main dependencies

| Dependency | Role |
| --- | --- |
| Jetpack Compose | UI |
| AndroidX Activity and Core | Activity results and Android compatibility helpers |
| AndroidX DocumentFile | Read selected folder trees |
| Ktor Server CIO and WebSockets | Embedded local HTTP/WebSocket service |
| OkHttp | HTTP and WebSocket client connections |
| ZXing | QR generation and scanning |
| CommonMark | Render Markdown in app screens |
| Android SQLite APIs | Local conversation database |
