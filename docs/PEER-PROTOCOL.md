# Peer protocol

This page describes the current protocol implemented by SciNET-Link. The peer protocol version is **2**. Peers advertising another version are rejected during discovery or the WebSocket handshake.

The local service listens on TCP port `8765`. It exposes HTTP routes and a peer WebSocket route. Peer traffic is intended for a reachable private network.

## Routes

| Method | Path | Purpose |
| --- | --- | --- |
| GET | `/health` | Service status, device ID, and protocol version |
| GET | `/api/peer/info` | Device identity, platform, port, and direct peers |
| GET | `/api/peer/topology` | Merged mesh topology |
| WebSocket | `/ws/peer` | Peer control channel and binary radio frames |
| GET | `/api/transfers/{transferId}/chunk?offset={bytes}&length={bytes}` | Raw file chunk |
| GET | `/drop/{token}` | SciNET Drop page |
| GET | `/drop/{token}/{index}` | One file from a Drop session |
| GET | `/apk/{token}/SciNET.apk` | Installed APK download |

The embedded Ktor CIO server binds to `0.0.0.0:8765`. Ktor WebSockets use a 20-second ping period, a 35-second timeout, and a 64 KiB maximum frame size.

## Peer handshake

A connection begins with a JSON text frame of type `hello`. The client sends its protocol version, stable device ID, display name, platform, listening port, transport type, optional QR pairing session, supported capabilities, and current topology snapshot.

The server validates the message type, ID, protocol version, port, transport, and QR session where applicable. It rejects self-connections and incompatible protocol versions. The server replies with a `welcome` message containing its identity, protocol version, capabilities, and topology.

A connection is not considered established until the matching `welcome` has been received. After the handshake, both sides exchange heartbeats and topology snapshots.

The advertised capabilities currently include mesh, topology, file transfer, text messaging, and the two radio audio formats.

## Control messages

The peer WebSocket carries JSON text frames for control. Implemented message families include:

| Message type | Purpose |
| --- | --- |
| `hello`, `welcome` | Identity and protocol handshake |
| `heartbeat`, `heartbeat_ack` | Liveness and round-trip latency |
| `text_message` | Deliver a text message |
| `file_offer` | Offer a file or message attachment |
| `file_accept`, `file_reject` | Receiver decision |
| `file_progress` | Transfer progress acknowledgement |
| `file_control` | Pause, resume, or cancel a transfer |
| `file_complete`, `file_error` | Transfer result |
| `mesh_activity` | Relay message/file activity for the mesh view |
| `device_name` | Share a device rename |
| `radio_control` | Request, accept, reject, cancel, or end a radio session |
| `radio_link_state` | Announce active or ended radio links |

The exact JSON properties vary by message type. Transfer IDs, file names, byte counts, MIME types, message IDs, and timestamps are included where needed.

File contents are never embedded in JSON control messages.

## File chunk request

After an incoming `file_offer` is accepted, the receiving device requests the file from the sender:

```http
GET /api/transfers/{transferId}/chunk?offset=0&length=1048576
X-SciNET-From: <receiver-device-id>
```

The response body is raw `application/octet-stream` data. The sender checks that the remote address is private/local, the claimed device ID is currently connected, and the request address matches the peer's known direct endpoint when available. The transfer must exist and have been accepted.

Requests need a non-negative offset and a length from 1 byte through 2 MiB. The normal client requests 1 MiB chunks.

## SciNET Drop requests

A Drop session is accessed through its tokenized URL. A single-file session redirects the base URL to that file. A multi-file session returns an HTML page with one link per file.

The file route supports HTTP Range requests. A valid range returns only the requested bytes, allowing compatible download clients to resume or seek within a file. Invalid or unsatisfiable ranges receive a range error response.

## Radio binary frames

Radio audio is sent as binary WebSocket frames rather than JSON. A frame includes a magic value, an optional sample-rate field, broadcast flag, hop TTL, sequence number, source ID, target ID, stream ID, and PCM payload.

The older frame format carries 16 kHz PCM16. The newer format identifies 24 kHz PCM16. The sender negotiates a format per peer and can resample a new-format broadcast frame when forwarding it to a peer that only supports the legacy capability.

See [Mesh Radio](MESH-RADIO.md) for the frame fields and relay behavior.

## Compatibility

Protocol version 2 is required. Version 1 peers are not compatible with the current transfer and mesh behavior and are ignored. Capabilities are also exchanged so peers can determine whether the other side supports radio and which audio formats it can receive.
