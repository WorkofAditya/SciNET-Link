# SciNET-Link Peer Network

SciNET-Link is a local-network peer mesh. Every running Android installation is both a server and a client. Each node first scans bounded private IPv4 subnets for other SciNET devices. Android NSD/mDNS registration and browsing start after the first subnet scan and provide a secondary discovery path.

Each device runs an embedded HTTP and WebSocket server on TCP port `8765`. Peers use a direct WebSocket for identity, topology, text messages, transfer control, and radio audio. File contents use a separate direct HTTP binary channel.

There is no permanent host device, central coordinator, cloud relay, or file relay.

## Current capabilities

- Stable per-installation device identity and editable display name.
- Primary discovery through bounded private IPv4 subnet scans.
- Secondary discovery through Android NSD / DNS-SD / mDNS.
- Embedded HTTP and WebSocket server on TCP port 8765.
- Direct, full-duplex peer WebSockets for identity, topology, text messages, and transfer control.
- Topology exchange and direct-link status.
- Direct peer-to-peer file downloads using raw binary HTTP chunks.
- Per-transfer progress, receiver acceptance, pause, resume, and cancel controls.
- Private and broadcast text conversations, file attachments, and voice notes.
- Capability-negotiated Mesh Radio with 24 kHz mono PCM16 audio and a 16 kHz fallback for older peers.
- Mesh-relayed radio broadcast and accepted two-way radio sessions.
- Radio-link and message activity updates for the mesh view.
- QR pairing, SciNET Drop browser downloads, and local APK sharing.

SciNET-Link does not route file payloads through another peer. A device shown in the topology is not necessarily directly connected to the local device. Actions such as sending a file require a direct active connection.

## Device identity

On first service startup, the app generates a random UUID-style identifier, removes its hyphens, and stores it in private preferences. Later launches reuse the same ID. The display name is loaded from preferences, or defaults to the Android device model. A user can rename the device from its menu.

The name is shared with connected peers and can be propagated through the mesh as a device-name event. The device ID is the protocol identity used to track a peer when its IP address changes.

## Discovery and connection

1. The foreground service starts the local HTTP/WebSocket server.
2. Primary subnet discovery probes private IPv4 subnets available on Wi-Fi, Ethernet, and supported local hotspot interfaces.
3. A responding `/api/peer/info` endpoint is checked for a device ID and matching protocol version.
4. The local node opens an outbound WebSocket to the discovered peer.
5. The peers exchange `hello` and `welcome`, then exchange heartbeats and topology snapshots.
6. The connection is recorded as a direct link and becomes available to the UI and feature managers.

When both devices dial at nearly the same time, they use their device IDs to choose a consistent socket direction. The lexicographically lower ID keeps its outbound connection; the other side accepts the inbound connection. This avoids keeping two WebSockets for one device pair.

## Discovery service

Primary subnet scanning starts immediately and repeats every 10 seconds. Secondary NSD/mDNS advertises service type `_scinet._tcp.` on port `8765`, with TXT attributes for device ID, display name, platform, protocol version, and WebSocket path.

Network address changes invalidate old endpoints and live sessions. Discovery then rebuilds the peer list against the new LAN addresses.

## HTTP and WebSocket paths

| Transport | Path | Purpose |
| --- | --- | --- |
| WebSocket | `/ws/peer` | Peer handshake, heartbeats, topology, messages, transfer control, and radio audio |
| HTTP GET | `/health` | Local service status and protocol version |
| HTTP GET | `/api/peer/info` | Local device identity and directly connected peers |
| HTTP GET | `/api/peer/topology` | Current merged topology |
| HTTP GET | `/api/transfers/{transferId}/chunk` | Raw file chunk from an accepted outgoing transfer |
| HTTP GET | `/drop/{token}` | SciNET Drop page or single-file redirect |
| HTTP GET | `/drop/{token}/{index}` | Selected SciNET Drop file |
| HTTP GET | `/apk/{token}/SciNET.apk` | Token-protected installed APK download |

The exact message families, validation, and headers are listed in [Peer protocol](PEER-PROTOCOL.md).

## File channel

File bytes are not placed in WebSocket JSON messages. The sender receives an offer over the peer WebSocket. After acceptance, the receiver requests raw HTTP chunks from the sender using an offset and length. Requests are checked against the active peer connection and outgoing transfer state.

Normal chunks are 1 MiB, a request cannot exceed 2 MiB, and a file can be up to 50 GiB. See [File transfers](FILE-TRANSFERS.md).

## Radio channel

Radio audio uses binary WebSocket frames. New peers negotiate 24 kHz mono PCM16; the older 16 kHz mono PCM16 format remains supported. Broadcast audio can be relayed through radio-capable peers with a hop limit and duplicate suppression. Directed one-to-one audio is not relayed to third parties.

See [Mesh Radio](MESH-RADIO.md) for frame and session details.

## Security and network constraints

The peer service accepts local peer traffic and rejects non-private remote addresses. This is a network boundary, not cryptographic authentication. The current protocol does not use TLS, cryptographically authenticate device IDs, or encrypt messages and file contents end to end.

Guest Wi-Fi isolation, VLAN boundaries, VPN routing, firewall rules, or multicast filtering may prevent discovery or direct connections. Do not port-forward port `8765` or expose the service to the public internet. Read [Security](SECURITY.md) before using SciNET-Link on an untrusted network.
