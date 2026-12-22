# SciNET Link Link Peer Mesh Protocol

SciNET Link is a local-network peer mesh. Every running Android installation is both a server and a client. Devices first discover peers by scanning bounded private IPv4 subnets; mDNS/DNS-SD runs as a secondary discovery path after the initial subnet scan. Peers open a direct WebSocket for mesh control and radio audio. File contents use a separate direct HTTP binary channel.

## Current capabilities

- Stable per-installation device identity.
- Primary discovery through bounded private IPv4 subnet scans, with mDNS / DNS-SD as a secondary discovery path.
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

Show QR shares the device's current local IPv4 address over Wi-Fi or Ethernet. An already-enabled Personal Hotspot is supported too, but SciNET never creates a temporary Wi-Fi network. If no local network is available, Show QR opens the Personal Hotspot settings. The other device must already be connected to the same Wi-Fi network or hotspot before scanning. Scan QR then connects directly to the exact SciNET device encoded in the code, using the existing peer WebSocket. QR pairing does not use Wi-Fi Direct or replace an active peer connection.

## Discovery and connection

Primary discovery starts as soon as the local peer server is ready. Each node scans its connected private Wi-Fi / Ethernet subnets for SciNET peers on TCP port 8765, validates the returned device ID and protocol version, and repeats the scan every 10 seconds. The first complete subnet scan runs before mDNS registration or browsing starts.

After that initial scan, each node also advertises DNS-SD service type `_scinet._tcp.` on port 8765 and browses for the same service as a secondary discovery path. TXT attributes contain its stable ID, display name, platform, protocol version and WebSocket path. mDNS can discover peers that the subnet scan does not reach, but it does not hold up primary subnet discovery.

A node opens the outbound WebSocket as soon as it first discovers a peer. The other node accepts that inbound connection, even if it later discovers the same peer locally. If both nodes begin dialing before either handshake completes, the lexicographically lower device ID keeps its outbound socket and the higher ID accepts it. This tie-breaker is used only for simultaneous-dial collisions. The WebSocket begins with a versioned `hello` and `welcome` exchange, then carries heartbeats and topology snapshots.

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
