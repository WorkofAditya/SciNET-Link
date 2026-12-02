# SciNET Link

SciNET Link is a native Android app for connecting nearby devices over a local network. Devices discover one another, establish direct peer connections, and exchange files, folders, messages and audio without relying on a central server or cloud relay.

Each installation participates in the network as both a peer that accepts connections and a peer that initiates them. The app also includes **SciNET Drop**, which makes a file available to nearby devices through a temporary QR link and a browser download page.

## Features

### Peer network

- **Automatic discovery:** Finds SciNET devices on the local network using Android NSD and mDNS.
- **Persistent device identity:** Recognises devices across app restarts.
- **Automatic peer connections:** Establishes direct WebSocket connections and arbitrates competing connection attempts so that each device pair has one active connection.
- **Live mesh view:** Shows discovered devices, active links and network activity.
- **Network recovery:** Reconciles peer state and refreshes discovery when local network addresses or connectivity change.
- **No central host:** Every device runs its own peer service. File payloads travel directly between the sending and receiving devices rather than being routed through another peer.

### QR pairing

Use QR pairing when you want to connect to a particular device without relying on automatic discovery.

- **Show QR** creates a pairing code using the device's current local network address.
- **Scan QR** reads the code and connects to the specific SciNET device it identifies.
- Works over an existing Wi-Fi or Ethernet connection, including an already-enabled Android Personal Hotspot.
- If a suitable local connection is not available, SciNET directs you to the relevant Android network settings.
- The scanner opens in portrait orientation with a square framing guide.

Both devices must be connected to the same reachable local network before pairing. SciNET Link does not create a temporary hotspot, include hotspot credentials in the QR code, or use Wi-Fi Direct.

### File and folder transfers

- Send files directly to connected peers.
- Share folders and multiple attachments.
- Track transfer progress and transfer speed.
- Pause, resume or cancel supported transfers.
- View incoming and outgoing transfer activity in the app.

Transfers use the direct peer connection; another device in the mesh is not used as a file relay.

### Messaging and voice notes

- Exchange text messages with connected peers.
- Send files and other attachments in conversations.
- Send voice notes.
- Keep local conversation history.
- Receive notifications for incoming messages and attachments while the app is in the background.
- Show activity updates across the connected mesh.

### Mesh Radio

Mesh Radio provides live audio communication over the peer connections already used by SciNET Link.

- **Broadcast:** Send audio to radio-capable peers. Broadcast audio can be relayed through other radio-capable peers in the mesh.
- **One-to-one conversation:** Request a private radio conversation; the receiving peer must accept before audio starts.
- **Audio routing:** Uses the proximity sensor to switch between the handset earpiece and loudspeaker.
- **Peer status:** Shows radio capability and active radio links in the mesh.

Radio audio uses 24 kHz PCM, with a negotiated 16 kHz fallback for older peers. Radio Mode and file transfers are mutually exclusive: starting Radio Mode stops active transfers and disables new file transfers until Mesh Transfer is selected again. Text conversations remain available in Radio Mode.

### SciNET Drop

SciNET Drop is a separate way to receive a file without opening SciNET Link on the receiving device.

1. Start a Drop from the file-sharing interface.
2. SciNET creates a short-lived link for the local network and displays it as a QR code.
3. The recipient scans the code with a phone camera or another QR reader.
4. The link opens in a browser, where the file can be downloaded.

Drop streams the file to the browser and supports HTTP Range requests for compatible download clients. Closing the QR dialog does not stop an active Drop; its QR code can be opened again from the transfer entry. Drop is intended for devices that can reach the same local network, not for public internet hosting.

## How the network works

SciNET Link advertises a DNS-SD service of type `_scinet._tcp.` on port `8765`. The service's TXT records provide peer information such as the stable device ID, display name, platform, protocol version and WebSocket path.

After discovery or QR pairing, peers communicate directly over WebSockets. Each device runs its own network service, so there is no permanent host device to configure and no cloud account or relay required for local communication.

Local discovery depends on the network allowing device-to-device traffic and multicast. A Wi-Fi network may provide internet access while still preventing peers from reaching one another.

## Requirements

- Android 8.0 (API 26) or newer.
- Android SDK 36.
- JDK 17.
- Android Studio or a compatible Gradle environment.

## Build

Clone the repository and build the debug APK from the project root:

```bash
git clone https://github.com/WorkofAditya/SciNET-Link.git
cd SciNET-Link
gradle :app:assembleDebug
```

The APK is generated at:

```
app/build/outputs/apk/debug/app-debug.apk
```

## Application identity

| Property | Value |
| --- | --- |
| App name | SciNET Link |
| Application ID | `com.workofaditya.scinetlink` |
| Minimum Android version | Android 8.0 (API 26) |
| Compile SDK | 36 |
| Target SDK | 35 |
| Language | Kotlin |
| UI toolkit | Jetpack Compose |

The application ID keeps SciNET Link separate from SciNET Remote, so both apps can be installed on the same Android device.

## Network, privacy and security

- Peer discovery, pairing, messaging and transfers are designed for reachable local networks.
- Internet access is not required for communication when devices can reach one another on the LAN.
- Guest-network isolation, VLAN rules, VPN routing or multicast filtering can block discovery or direct connections.
- QR pairing identifies the intended peer, but it does not make an otherwise unreachable network reachable.
- The current peer protocol does not provide cryptographic peer authentication or end-to-end encryption. Use SciNET Link on networks you trust.
- Do not expose the peer listener to the public internet or forward its port from a router.

## Project scope

SciNET Link is the native Android peer-network and sharing app. It is a separate project from [SciNET Remote](https://github.com/WorkofAditya/SciNET-Remote), which handles PC control and remote desktop features. SciNET Link does not include SciNET Remote's Windows control, desktop mirroring, process manager or clipboard synchronisation.
