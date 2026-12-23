# Documentation

The root [README](../README.md) explains what SciNET-Link does and how to get started. These documents describe how the app is put together and how its current features work.

## Network and architecture

| Document | Subject |
| --- | --- |
| [Architecture](ARCHITECTURE.md) | App structure, service lifecycle, state ownership, and source-file map |
| [Peer network](PEER-NETWORK.md) | Mesh design, device identity, direct connections, and network behavior |
| [Discovery](DISCOVERY.md) | IPv4 scanning, NSD/mDNS, endpoint refresh, and connection recovery |
| [Peer protocol](PEER-PROTOCOL.md) | HTTP routes, WebSocket handshake, control messages, and binary frames |
| [Security](SECURITY.md) | Network boundaries, trust assumptions, and known limitations |

## Features

| Document | Subject |
| --- | --- |
| [File transfers and folders](FILE-TRANSFERS.md) | Direct transfers, chunking, progress, pause/resume, and ZIP preparation |
| [Messaging](MESSAGING.md) | Private and broadcast conversations, attachments, and voice notes |
| [Mesh Radio](MESH-RADIO.md) | Audio format, broadcast relaying, one-to-one sessions, and routing |
| [QR pairing and APK sharing](QR-PAIRING.md) | Pairing payloads, QR scanning, and local APK delivery |
| [SciNET Drop](SCINET-DROP.md) | Temporary browser downloads and HTTP Range support |

## Android and maintenance

| Document | Subject |
| --- | --- |
| [Android app](ANDROID-APP.md) | UI, permissions, foreground service, and Android-specific behavior |
| [Diagnostics](DIAGNOSTICS.md) | Log lifetime, memory limits, live viewing, and Logcat |
| [Updates and releases](UPDATES-AND-RELEASES.md) | Update metadata, version checks, and release publishing |
| [Build and CI](BUILD-AND-CI.md) | Toolchain, local build commands, tests, and GitHub Actions |

These pages describe the implementation in this branch. When code changes, update the relevant document in the same change so that the documentation stays useful.
