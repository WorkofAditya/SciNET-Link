# Discovery and connections

SciNET-Link uses two discovery paths. A bounded IPv4 subnet scan is the primary path. Android Network Service Discovery (NSD), which uses DNS-SD/mDNS, starts after the first complete subnet scan and acts as a secondary path.

The app does not depend on a public directory service or DNS server to find peers on the LAN.

## Networks considered

The scanner looks for local Wi-Fi and Ethernet subnets, including supported local hotspot interfaces. The network monitor also watches Wi-Fi and Ethernet networks that do not have Android's `INTERNET` capability. A local-only network can still be useful to SciNET-Link.

The subnet iterator accepts prefix lengths from `/22` through `/30`. It skips networks outside that range and skips a subnet when its usable host count is greater than the configured maximum of 1,022. It excludes the local address from the candidate list.

These bounds keep the scan from walking very large address ranges. A network using a broader subnet, such as a typical `/16`, is not exhaustively scanned by this path.

## Primary subnet scan

When the peer service starts, it launches the primary scan loop immediately. It repeats every 10 seconds.

For each eligible subnet:

1. The app builds the list of candidate host addresses.
2. It probes hosts on TCP port `8765` using `GET /api/peer/info`.
3. Probes run with a concurrency limit of 32 and short connect/read/call timeouts.
4. A response is parsed as JSON and checked for a usable device ID and the current peer protocol version.
5. A valid endpoint is added to the reconciliation queue and a direct peer connection is started.

The scan uses the socket factory for the relevant Android network when available. It can also bind a socket to the local interface address.

## Secondary NSD / mDNS discovery

After the initial subnet scan has completed, the service registers and browses for this DNS-SD service type:

```text
_scinet._tcp.
```

The advertised service uses port `8765`. Its TXT attributes include:

| Attribute | Meaning |
| --- | --- |
| `id` | Stable device ID |
| `name` | Display name |
| `platform` | Platform identifier |
| `protocol` | Peer protocol version |
| `ws` | WebSocket path, currently `/ws/peer` |

The service refreshes the NSD browse operation periodically because Android discovery callbacks can stop delivering results without a clear failure. Registration and resolution failures schedule recovery attempts.

mDNS can find peers that the subnet scan does not reach, but it is not allowed to delay the first scan.

## Direct connections and duplicate dials

A peer is connected through one direct WebSocket. `PeerSessionRegistry` tracks each peer using these states:

- `DISCOVERED`: an endpoint is known.
- `CONNECTING`: a connection attempt owns the peer slot.
- `CONNECTED`: a peer session is active.
- `BACKOFF`: a failed attempt is waiting before retrying.

The first side to discover a peer usually starts an outbound connection. If both devices begin dialing before either handshake finishes, device IDs settle the collision: the lexicographically lower ID keeps the outbound socket, while the other accepts the inbound socket.

The registry prevents repeated scan or mDNS results from creating duplicate active sessions for the same device.

## Network changes and stale endpoints

The service listens for Wi-Fi and Ethernet availability, loss, and link-address changes. When the active LAN changes, it invalidates old endpoint and service-resolution state, clears live peer sessions, cancels connection jobs tied to the old network, refreshes NSD discovery, and lets the scan and reconciliation loops find peers at their new addresses.

NSD-resolved endpoints have a longer lease than fallback endpoints found by the subnet scanner. Stale, disconnected endpoints are removed and can be discovered again.

## Troubleshooting discovery

If two devices cannot see one another, check the network first:

- Confirm both devices are on the same Wi-Fi or reachable hotspot network.
- Check whether the access point has client/AP isolation enabled.
- Check whether the devices are separated by a VLAN or firewall rule.
- Temporarily test without a VPN that changes local routing.
- Check that the network allows local device-to-device traffic on TCP port `8765`.
- Remember that a broad subnet outside the scanner's supported bounds may not be covered by the primary scan. NSD/mDNS may still find a peer if multicast is allowed.

A Wi-Fi network can provide internet access while blocking communication between its clients. Internet access alone does not prove that two devices can reach one another.
