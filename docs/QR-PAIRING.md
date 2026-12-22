# QR pairing and APK sharing

SciNET-Link has two QR features that serve different purposes:

1. **Show QR / Scan QR** connects one SciNET-Link installation to a particular peer.
2. **Share SciNET Link APK** lets another device download the installed app package through a browser.

Neither feature creates a hotspot or uses Wi-Fi Direct.

## Pairing a peer

### Show QR

The device generating the code selects a local IPv4 address from an available Wi-Fi or Ethernet network, with a hotspot-address fallback. It creates a pairing payload containing the device ID, address, port, session ID, and pairing mode.

The QR code does not contain the Wi-Fi name, password, or hotspot credentials.

### Scan QR

The other device scans the code with the in-app QR scanner. The app validates the payload, checks that it has a local network path, and attempts a direct connection to the encoded address.

The two devices must already be connected to the same reachable LAN or hotspot network. A QR code cannot make an isolated or unreachable network reachable.

## Pairing payload

The current pairing format is a JSON object with:

| Field | Purpose |
| --- | --- |
| `type` | Pairing marker, currently `scinet-link-pair` |
| `version` | Pairing payload version, currently `1` |
| `session` | Random session identifier |
| `mode` | Pairing mode, currently `JOIN_LAN` |
| `deviceId` | Device ID of the device showing the code |
| `host` | Local IPv4 address |
| `port` | Peer service port, normally `8765` |

The decoder rejects oversized payloads, unknown types or versions, unsupported modes, invalid IDs, invalid IPv4 addresses, and invalid ports.

A pairing session is registered by the host for 10 minutes. The inbound WebSocket handshake must present that active session when it uses the QR transport.

## Scanner

The in-app scanner is based on ZXing's Android embedded scanner. Its activity is fixed to portrait orientation and uses a custom square focus overlay.

Camera permission is required to scan a code. Showing a code requires a usable local network address.

## Share the installed APK

**Share SciNET Link APK** uses a separate code path:

1. The app locates the installed package APK.
2. It creates a random access token and a local download URL on port `8765`.
3. The QR code contains that URL.
4. The receiving device opens the URL in a browser and downloads `SciNET.apk`.

The APK route accepts private/local network clients and the current in-memory token. Starting a new APK share replaces the active token. The feature needs a single installed APK; installations that use split APKs are not packaged as one file and cannot be shared this way.

Installing the downloaded APK may require the receiving device to allow installs from the browser or file manager used to open it.
