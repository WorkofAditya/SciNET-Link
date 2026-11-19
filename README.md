# SciNET Link

**SciNET Link** is a decentralized local-network mesh app for Android. Every installation is both a server and a client: it advertises itself, discovers other SciNET Link nodes, accepts incoming peer connections, and initiates outgoing connections when required.

There is no central host, cloud relay, Windows companion server, or manual IP entry.

## Current scope

- Automatic local discovery using Android NSD / mDNS (DNS-SD).
- Persistent device identity.
- One direct WebSocket connection per device pair.
- Deterministic connection arbitration and a live mesh topology graph.
- Peer-to-peer file transfer with chunked transfers and pause, resume and cancel.
- Text messages and chat attachments.
- Peer-to-peer folder transfers and voice messages.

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
