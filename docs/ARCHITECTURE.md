# Architecture

SciNET-Link is a single-module Android application. Its UI, peer networking, file transfer, messaging, radio audio, and update handling run on the device. The local network connects devices; it is not a central server.

## Main parts

```text
Android UI (Jetpack Compose)
        |
        +-- MainActivity / MessagingUi / AboutScreen
        |
        +-- FileTransferManager ---- ChatStore (SQLite)
        |
        +-- RadioManager
        |
        +-- PeerNetworkService
                |
                +-- Ktor HTTP server :8765
                +-- WebSocket peer sessions
                +-- IPv4 subnet discovery
                +-- Android NSD / mDNS
                +-- network-change recovery
```

## UI

- `MainActivity.kt` draws the mesh, device menus, mode switch, transfer list, pairing flows, and incoming-request dialogs.
- `MessagingUi.kt` contains peer actions, conversations, message bubbles, attachment actions, and voice-note recording and playback.
- `AboutScreen.kt` contains the profile, changelog, legal-document viewer, app-version action, and network-log screen.
- `MeshHelpDialog.kt` displays the in-app help text from `app/src/main/assets/mesh-help.md`.

The UI observes state from the networking and feature managers. It does not implement the peer protocol itself.

## Peer service

`PeerNetworkService.kt` is an Android foreground service. When started, it:

1. Loads or creates the device identity and display name.
2. Starts the embedded Ktor CIO server on TCP port `8765`.
3. Registers a network callback for Wi-Fi and Ethernet changes.
4. Starts peer reconciliation and primary subnet discovery.
5. Starts secondary NSD/mDNS discovery after the first subnet scan finishes.
6. Maintains direct peer WebSocket connections and heartbeats.

The foreground notification indicates that the local node is running and provides a stop action.

## Networking and shared state

- `LocalNetworkScanner.kt` finds eligible local IPv4 subnets and produces the bounded host list used by primary discovery.
- `PeerSessionRegistry.kt` gives each remote device a single connection slot and tracks its discovery, connection, connected, and backoff states.
- `PeerNetworkService.kt` owns the HTTP routes, WebSocket sessions, discovery callbacks, and network recovery.
- `PeerNetworkState` in the service file keeps the current peer map, known topology, radio capabilities, and message/audio senders available to the other managers.

Every device runs the same service. A device that sends a file is still a normal peer, and the receiving device downloads from it directly.

## Feature managers

| File | Responsibility |
| --- | --- |
| `FileTransferManager.kt` | Transfer offers, receiver decisions, chunk downloads, progress, and transfer state |
| `FolderArchive.kt` | Reads a Storage Access Framework folder and prepares a ZIP |
| `ChatStore.kt` | Local message and attachment records in SQLite |
| `RadioManager.kt` | Microphone capture, audio packets, playback, radio sessions, and routing |
| `PairingCode.kt` | Pairing payload validation and QR bitmap generation |
| `QrPairingController.kt` | Show/scan state and the manual connection flow |
| `SciNETDrop.kt` | Temporary browser-download sessions and HTTP Range handling |
| `ApkBootstrap.kt` | Local URL and token for sharing the installed APK |
| `AppUpdateManager.kt` | Update metadata checks, version comparison, and APK download/install helpers |
| `NetworkLogStore.kt` | Current-launch network diagnostics |

## Startup and lifecycle

`MainActivity.onCreate` starts a new diagnostics session, requests notification permission where required, and starts `PeerNetworkService` as a foreground service on Android 8.0 and newer. The service returns `START_STICKY`, so Android may recreate it after process pressure. The user can stop it from its notification.

The app also checks update metadata when the main UI is created. The Profile screen provides a separate manual check.

The service monitors Wi-Fi and Ethernet networks even when they do not advertise internet access. When a LAN network or its addresses change, existing peer sessions are cleared and discovery is refreshed against the new network state.

## Where data lives

| Data | Storage and lifetime |
| --- | --- |
| Device ID and chosen device name | Private app preferences; device ID is generated once and reused |
| Current peer connections and topology | In-memory process state; rebuilt through discovery and peer exchange |
| Conversations | App-private SQLite database; latest 400 messages per conversation are retained |
| Incoming partial transfers | App-private temporary files until completion or cancellation |
| Completed incoming files | Android Downloads/SciNET on Android 10+, app-specific external Downloads/SciNET on Android 8 and 9 |
| Folder ZIP archives | App-private `folder-shares` directory while prepared for sending |
| Network diagnostics | In-memory buffer for the current app launch |
| Update-download bookkeeping | Private app preferences |

SciNET-Link does not maintain a cloud account or central database for peer features. Message history is local to each installation.

## Build configuration

The application is configured in `app/build.gradle.kts`:

- Android namespace: `com.workofaditya.scinet`
- Application ID: `com.workofaditya.scinetlink`
- Minimum SDK: 26
- Compile SDK: 36
- Target SDK: 35
- Java/Kotlin bytecode target: 17

The top-level Gradle build uses Android Gradle Plugin 8.10.1 and Kotlin 2.1.21. The app uses Ktor CIO for the embedded server, OkHttp for HTTP/WebSocket clients, SQLite for local chat storage, ZXing for QR generation/scanning, and CommonMark for Markdown rendering.
