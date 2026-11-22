# SciNET Link

**SciNET Link** is a decentralized local-network mesh app for Android. Every installation is both a server and a client: it advertises itself, discovers other SciNET Link nodes, accepts incoming peer connections, and initiates outgoing connections when required.

There is no central host, cloud relay, Windows companion server, or manual IP entry.

Mesh Transfer and Mesh Radio are two modes of the same peer mesh. Radio uses low-latency PCM audio frames over the existing peer WebSockets (24 kHz with a negotiated 16 kHz fallback for older peers). Broadcast audio is relayed through radio-capable peers automatically; a one-to-one radio conversation requires the receiving device to accept the request. The audio route follows the proximity sensor, switching between the handset earpiece and loudspeaker. Text conversations remain available in Radio Mode, while file transfers are stopped and disabled until Mesh Transfer is selected again.

## Current scope

- Automatic local discovery using Android NSD / mDNS (DNS-SD).
- Persistent device identity.
- One direct WebSocket connection per device pair.
- Deterministic connection arbitration and a live mesh topology graph.
- Peer-to-peer file transfer with chunked transfers and pause, resume and cancel.
- Text messages and chat attachments.
- Peer-to-peer folder transfers and voice messages.
- Mesh Radio mode with hands-free broadcast audio and consent-based two-way radio conversations.
- Mesh-wide radio activity indicators and a separate Radio Mode accent theme.

SciNET Link is a mesh-network Android app, separate from SciNET Remote. It does not provide PC input, clipboard synchronization, Windows process management or screen mirroring.

## Requirements

- Android 8.0 (API 26) or newer.
- Android Studio with Android SDK 36.
- JDK 17.

## Build

```bash
gradle :app:assembleDebug
```

APK: `app/build/outputs/apk/debug/app-debug.apk`.

GitHub Actions builds on pushes and pull requests to `main` and can also be run manually. The artifact is `scinet-link-debug-apk`.

## Install identity

- Display name: **SciNET Link**
- Application ID: `com.workofaditya.scinetlink`

The unique application ID allows SciNET Link and SciNET Remote to be installed side-by-side.

## Network and security

Discovery and direct transfer operate on the local multicast/LAN network. Guest Wi-Fi isolation, VLANs, VPNs or multicast filtering may prevent discovery. The current protocol does not provide cryptographic peer authentication or end-to-end encryption. Use a trusted network and do not port-forward the peer listener.
