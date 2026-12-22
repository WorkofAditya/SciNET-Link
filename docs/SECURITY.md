# Security and privacy

SciNET-Link is designed for direct communication on a local network. The current protocol has useful network checks, but it should not be treated as a secure channel against an attacker who can access the same LAN.

## Checks in the current implementation

- Peer WebSocket connections reject non-private remote addresses.
- Peer handshakes validate the message type, device ID shape, protocol version, and advertised port.
- QR-based inbound connections must present an active pairing session.
- File chunk requests must come from a private/local address and identify a currently connected peer. The sender checks the peer's known address where available.
- SciNET Drop requires a random session token and a private/local client address.
- APK sharing requires the current in-memory download token and a private/local client address.
- File names and transfer IDs are validated before use, and file sizes and chunk lengths are bounded.

These checks limit where endpoints can be used and which active transfer a request can access. They are not a replacement for cryptographic authentication.

## What is not provided

The current peer protocol does not provide:

- TLS for HTTP or WebSocket connections
- cryptographic proof that a peer controls the device ID it announces
- end-to-end encryption for text messages, file data, or radio audio
- cryptographic signatures on pairing QR payloads
- protection against a malicious device already able to communicate on the same LAN

A pairing session token limits which QR connection can be accepted during its active window, but it does not turn the peer handshake into a cryptographically authenticated protocol.

Conversation history is stored in the app-private SQLite database. SciNET-Link does not encrypt that database itself.

## Network guidance

Use SciNET-Link on a trusted private network. Check that the network allows devices to communicate with one another. Guest Wi-Fi, client isolation, VLAN rules, VPNs, and firewalls can affect connectivity.

The embedded peer service listens on TCP port `8765`. Do not configure router port forwarding for this port, expose it to the public internet, or use it on an untrusted network.

## Data and diagnostics

- Conversation history is stored locally on each installation.
- Device identity and display name are stored in private app preferences.
- Network diagnostics are held in memory for the current app launch and are not written to a new log file by the current implementation.
- Update checks contact the repository's raw GitHub metadata URL. Local peer messaging and transfers do not require a cloud relay.

See [Diagnostics](DIAGNOSTICS.md) for the lifetime and contents of network logs.
