<div align="center">
  <a href="">
    <img src="https://github.com/user-attachments/assets/f68526ea-5aa5-4021-a920-bd794e5d33a2" alt="Logo" width="150" height="150">
  </a>
 
  # SciNET-Link

  <p>
    Beyond the noise of networks,
    <br>
    connection finds its own way.
    <br> 
    <b>Developed by <a href="https://github.com/WorkofAditya/">Adityasinh</a></b>
    <br>
    <br>
    <a href="https://github.com/WorkofAditya/SciNET-Link/issues">Report a bug</a>
    <br />
    <a href="https://github.com/WorkofAditya/SciNET-Link/issues">Request feature</a>
  </p>
</div>
<br>




SciNET-Link connects Android devices on the same local network. Use it to share files and folders, message other devices, send voice notes, or talk over Mesh Radio. Devices connect directly to one another. There is no central server in the middle of a transfer.

It is designed for nearby devices on Wi-Fi, Ethernet, or an already-running personal hotspot. Internet access is not required for local peer communication.

## What you can do

### Find and connect to nearby devices

SciNET-Link discovers other running installations on the local network and shows them in a live mesh view. The view tracks known devices, direct links, and recent network activity. It also shows connection quality and latency when available.

Discovery starts with a bounded scan of private IPv4 subnets. Android NSD/mDNS discovery starts afterwards as a secondary path. You can also connect to a particular device with **Show QR** and **Scan QR**.

### Send files and folders

Choose a connected device and send files directly to it. The receiver can accept or decline an incoming transfer. Progress, speed, and transfer state are shown in the app. Transfers can be paused, resumed, or cancelled.

Folders are prepared as ZIP archives before they are sent. The original folder is left in place. File contents travel directly between the two devices rather than through another mesh peer.

### Message one device or the group

Open a conversation with a connected device to exchange text messages and attachments. You can also use **Broadcast** to send a message to devices directly connected to your node.

Voice notes are recorded in the app and sent as message attachments. Conversations are kept on the device, so closing the app does not erase the message history.

### Talk with Mesh Radio

Mesh Radio has two ways to talk:

- **Broadcast** sends your voice to radio-capable devices. Broadcast audio can pass through other radio-capable peers, so it can travel beyond the devices directly connected to the sender.
- **Radio conversation** starts a private, one-to-one session. The other device must accept the request before audio begins.

The app uses the phone's microphone and speaker, and switches between the earpiece and loudspeaker when the proximity sensor is available. Text conversations remain available in Radio Mode. File transfers are disabled while Radio Mode is selected.

### Share files through a browser

**SciNET Drop** creates a temporary local link and QR code for selected files. The recipient opens the link in a browser and downloads the files there, without installing SciNET-Link.

You can also share the installed SciNET-Link APK with a separate QR code. The receiving device downloads the installer from your device over the local network.

### Manage the local node

The device menu lets you change the name other SciNET devices see. The Profile screen provides the app version, update checks, changelog, legal documents, and live network logs.

## Network requirements

Both devices need a route to each other over the same reachable local network. Wi-Fi, Ethernet, and an already-enabled Android personal hotspot can work. A network can have internet access and still block peer traffic.

Guest-network isolation, client isolation, VLAN rules, VPN routing, firewall rules, or multicast filtering can prevent discovery or direct connections. SciNET-Link does not create a hotspot, use Wi-Fi Direct, or put hotspot credentials in a pairing QR code.

For the network protocol, discovery, and service endpoints, see the [technical documentation](docs/README.md).

## Get the app

Download the latest published APK from [GitHub Releases](https://github.com/WorkofAditya/SciNET-Link/releases/latest).

## Build from source

SciNET-Link is a native Android application written in Kotlin with Jetpack Compose.

You will need:

- JDK 17
- Gradle 8.11.1
- Android SDK 36 and the required build tools

From the repository root:

```bash
git clone https://github.com/WorkofAditya/SciNET-Link.git
cd SciNET-Link
gradle --no-daemon testDebugUnitTest assembleDebug
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

The Android APK workflow is manual. Run **Android APK** from the GitHub Actions tab when you want a debug build and artifact uploaded. It does not run on ordinary pushes or pull requests.

More detail is in [Build and CI](docs/BUILD-AND-CI.md).

## Application details

| Property | Value |
| --- | --- |
| Application name | SciNET Link |
| Application ID | `com.workofaditya.scinetlink` |
| Current version | `0.6.0` |
| Minimum Android version | Android 8.0 (API 26) |
| Target SDK | 35 |
| Compile SDK | 36 |
| Language | Kotlin |
| UI | Jetpack Compose |
| Local peer service | TCP port `8765` |
| Peer protocol | Version 2 |

The application ID is separate from SciNET Remote, so both apps can be installed on the same Android device.

## A note about security

Peer connections and file downloads use HTTP and WebSockets on the local network. The current peer protocol does not provide TLS, cryptographic peer authentication, or end-to-end encryption. Use SciNET-Link on a network you trust. Do not expose port `8765` to the public internet or forward it from your router.

See [Security and privacy](docs/SECURITY.md) for the details and limits.

## Project scope

SciNET-Link is the Android app for local peer discovery, messaging, file sharing, and Mesh Radio. It is separate from [SciNET Remote](https://github.com/WorkofAditya/SciNET-Remote), which handles PC control and remote desktop features. SciNET-Link does not include SciNET Remote's Windows control, desktop mirroring, process manager, or clipboard synchronisation.

## Repository documents

- [Technical documentation index](docs/README.md)
- [Changelog](CHANGELOG.md)
- [License](LICENSE)
- [Copyright](COPYRIGHT)
- [Trademarks](TRADEMARKS)
