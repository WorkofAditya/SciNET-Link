# SciNET Link Link Peer Mesh Protocol

SciNET Link is a local-network peer mesh. Every running Android installation is both a server and a client. Peers discover one another over mDNS and open a direct WebSocket for mesh control and radio audio. File contents use a separate direct HTTP binary channel.

## Current capabilities

- Stable per-installation device identity.
- mDNS / DNS-SD discovery on the local network.
- Embedded HTTP and WebSocket server on TCP port 8765.
- Direct, full-duplex peer WebSockets for identity, topology, text messages and transfer control.
- Topology exchange and direct-link status.
- Direct peer-to-peer file downloads using raw binary HTTP chunks.
- Per-transfer progress, pause, resume and cancel controls on both devices.
- Incoming text-message popup in the Android client, with clipboard copy.
- Capability-negotiated live radio audio using 16 kHz mono PCM16 binary WebSocket frames.
- Automatic mesh-relayed voice broadcast and accepted two-way radio sessions.
- Radio activity state relayed through the mesh and included in topology snapshots.

SciNET Link does not route file payloads through another peer. A device shown in the graph is interactive only while it has a direct active connection.

## QR pairing

The Show QR action first uses an existing Wi-Fi or Ethernet address. When there is no local network to share, it starts Android's temporary Local-Only Hotspot and places the network credentials and SciNET device identity in the QR code. Scan QR joins that network when needed, then opens the same peer WebSocket used by LAN discovery. QR pairing does not use Wi-Fi Direct and does not replace a peer connection that is already active.

On Android 10 and newer, joining an app-requested Wi-Fi network is mediated by Android and the first connection to a new peer requires system approval. On Android 8 and 9, SciNET shows the SSID and password and opens Wi-Fi Settings; Android's old programmatic network-configuration APIs are disabled for apps targeting modern Android versions, so SciNET waits for the user to join and then connects automatically. The temporary hotspot has no internet access; it is only a local link between nearby devices. The app keeps its host reservation alive while the network service is running.

## Discovery and connection

Each node advertises DNS-SD service type `_scinet._tcp.` on port 8765. TXT attributes contain its stable ID, display name, platform, protocol version and WebSocket path.

For each pair of device IDs, only the lexicographically lower ID opens the WebSocket. This deterministic rule avoids duplicate connections. The WebSocket begins with a versioned `hello` and `welcome` exchange, then carries heartbeats and topology snapshots.

Protocol version 2 is required. Version 1 peers are not compatible with file transfer and are ignored by discovery.

## WebSocket control messages

The `/ws/peer` WebSocket carries small JSON control messages and binary radio audio frames:

- `hello`, `welcome`, `heartbeat`, `heartbeat_ack`: identity, presence and topology.
- `text_message`: a text message delivered to the peer's app.
- `file_offer`: transfer ID, file name, MIME type and total byte count.
- `file_accept`, `file_reject`: receiver decision.
- `file_progress`: acknowledged byte count.
- `file_control`: `pause`, `resume` or `cancel`.
- `file_complete`, `file_error`: final transfer result.
- `radio_control`: `request`, `accept`, `reject`, `cancel` and `end` for consent-based two-way radio sessions.
- `radio_link_state`: radio-active link announcements, relayed to the rest of the mesh for the glowing topology links.

No file bytes are placed in WebSocket JSON messages. Radio audio is sent separately as compact binary frames.

## Radio audio channel

Peers advertise `radio-pcm16-v1` for legacy 16 kHz audio and `radio-pcm24k-v2` for the higher-quality format during the existing `hello` / `welcome` exchange. New clients advertise both and decode both formats. A sender negotiates per peer: new peers receive mono PCM16 at 24 kHz, while older radio-capable peers receive a downsampled 16 kHz frame. A relay converts a 24 kHz frame only when forwarding it to a legacy peer, so mixed-version meshes remain connected and usable.

Audio is split into fixed 20 ms frames. Version 1 retains the original 16 kHz packet layout; version 2 adds the sample rate to the binary header. Each frame contains a magic value, optional sample rate, broadcast flag, relay TTL, per-source sequence number, source device ID, target device ID (empty for broadcast), a unique stream ID for the current radio session, and PCM payload. The stream ID keeps sequence deduplication correct when a device restarts or begins a new conversation. Broadcast frames are relayed through radio-capable peers except the peer they arrived from. Sequence deduplication prevents loops and repeated playback; a bounded TTL limits the number of hops. Receiving devices play broadcasts automatically and do not need to tap or accept anything.

The Android audio path uses small capture buffers and low-latency playback, plus device-supported echo cancellation, noise suppression and automatic gain control. While audio is active, the proximity sensor selects the built-in earpiece when the phone is held near the ear and the built-in speaker when it is moved away. Android 12 and newer use the communication-device routing API; older versions use the legacy speakerphone route.

One-to-one radio uses a JSON request/accept handshake. The receiving device is shown an invitation and can accept or decline. Once accepted, both devices exchange directed audio frames. Directed frames are not relayed to third-party peers.

Radio activity is announced with `radio_link_state` events, which are forwarded across the mesh and included in topology snapshots. This lets every connected node render the active radio link, including devices that are not participants in that conversation. Active state is refreshed periodically and expires if the source disappears.

Text messages remain available while Mesh Radio is selected. File offers are rejected and active file transfers are cancelled when a device enters Mesh Radio. The mode switch is local to each device; accepting a radio invitation automatically switches the receiving device to Mesh Radio.

## Binary file channel

The sender keeps the selected document URI and serves requested ranges from its own HTTP server. After the receiver accepts an offer, its client requests sequential chunks directly from the sender:

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/api/transfers/{transferId}/chunk?offset={bytes}&length={bytes}` | Read one raw binary chunk from the sender |

The receiver sends `X-SciNET Link-From` with its device ID. The server accepts a chunk request only from a private-LAN address belonging to a directly connected peer and only for an accepted outgoing transfer.

Chunks are currently 1 MiB (maximum accepted request: 2 MiB). Data is transferred as `application/octet-stream`, not Base64. The receiver writes each acknowledged chunk to a temporary partial file, updates both progress bars over the WebSocket, and publishes the completed file to `Downloads/SciNET Link` on Android 10 and newer. On Android 8 and 9, it uses the app-specific external Downloads/SciNET Link folder.

Pausing stops new chunk requests after any in-flight chunk finishes. Resuming continues from the receiver's saved byte offset. Cancel removes the receiver's partial file and stops the transfer on both devices. Transfers are limited to 50 GiB per file.

## Other local endpoints

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/health` | Server health and protocol version |
| GET | `/api/peer/info` | Local identity and directly connected peers |
| GET | `/api/peer/topology` | Current merged mesh topology |
| WebSocket | `/ws/peer` | Peer handshake, topology, text and transfer control |

## Security and network constraints

Automatic discovery and file transfer are intended for a trusted local LAN. Guest Wi-Fi isolation, VLAN boundaries, VPN routing or multicast filtering can prevent discovery. HTTP file chunks and WebSocket control traffic are not end-to-end encrypted, and the current peer identity exchange is not cryptographic authentication. Do not port-forward port 8765 or expose SciNET Link to the public internet.
