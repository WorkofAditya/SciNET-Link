# Changelog

All notable changes to SciNET Link are recorded here.

This is the first maintained changelog, so the 0.4.0 entry looks back over the work that led to this release. It focuses on features and fixes worth knowing about, rather than listing every formatting tweak, import correction, CI rerun or intermediate commit. Those smaller steps are still available in the [full commit history](https://github.com/WorkofAditya/SciNET-Link/commits/main).

The early history includes the Windows and browser-based SciNET prototype. During development, that work was separated from SciNET Link; the current project is the standalone Android peer-mesh app.

## [0.4.0] - 2026-11-22

### Added

- [`f9b0ff9`](https://github.com/WorkofAditya/SciNET-Link/commit/f9b0ff9dc0ea60d701cdf9fa15e6f92bf26d3418), [`dc9047a`](https://github.com/WorkofAditya/SciNET-Link/commit/dc9047aea26eb1bc3731c28ee2cca7aec005dbe2): Started the original SciNET Link project with its first server and dashboard.
- [`3f09428`](https://github.com/WorkofAditya/SciNET-Link/commit/3f09428e338b1bcd9c25d6c39b41ad47b70b6190), [`1c5d02d`](https://github.com/WorkofAditya/SciNET-Link/commit/1c5d02d78e2d0f6be37545b5e49ac061250a9153): Added local-network discovery and device monitoring, so clients could find the running SciNET service without manually entering its address.
- [`f4cb72c`](https://github.com/WorkofAditya/SciNET-Link/commit/f4cb72cf0fa7b306cf9b4a8de6fe24294de0fa3a), [`ce83403`](https://github.com/WorkofAditya/SciNET-Link/commit/ce8340388e69855bb252f885a206a6c9fc21c462): Brought network traffic and hardware information into the dashboard.
- [`4400dd3`](https://github.com/WorkofAditya/SciNET-Link/commit/4400dd314f7505e76499cd71a7b8c677fb75c753), [`c190cc9`](https://github.com/WorkofAditya/SciNET-Link/commit/c190cc9757c02d5e1a21c6aab4334a655b75b301): Added the second dashboard phase, bringing together connected devices, a file manager, QR connection details, clipboard tools and an activity log.
- [`8ef1fcd`](https://github.com/WorkofAditya/SciNET-Link/commit/8ef1fcdb8d121520ae06d21245769401164a2b07), [`370d4dd`](https://github.com/WorkofAditya/SciNET-Link/commit/370d4ddec631b7d488b00d33e2a9deb431008158): Added resumable, chunked uploads with live progress and speed, plus pause, resume and cancel controls.
- [`4bb7dd3`](https://github.com/WorkofAditya/SciNET-Link/commit/4bb7dd35dd8269f1e691f9d6b1a820192f28ba17), [`a951339`](https://github.com/WorkofAditya/SciNET-Link/commit/a9513395265c36477c2830367d4070a2d01ac969): Added a dedicated file manager with file previews and basic text editing.
- [`55b4c03`](https://github.com/WorkofAditya/SciNET-Link/commit/55b4c03996dd7e8fded8a8280ea062ff234cdb46), [`4197991`](https://github.com/WorkofAditya/SciNET-Link/commit/41979914d50ba79f862208734d28324323ec2ae0): Added automatic clipboard syncing and checks to help catch incomplete file transfers.
- [`19cb61e`](https://github.com/WorkofAditya/SciNET-Link/commit/19cb61ec142660622739cf574631513a372dc940), [`fcdeaaa`](https://github.com/WorkofAditya/SciNET-Link/commit/fcdeaaa60c47aea3de95d0e41d34677c2b59db24): Added installable PWA support for the earlier browser-based client.
- [`228e146`](https://github.com/WorkofAditya/SciNET-Link/commit/228e1462a4e51f5e6feffb00bbabd75a62076a2b), [`84afaec`](https://github.com/WorkofAditya/SciNET-Link/commit/84afaece96d01f832412bc4c6cfad484462b1591), [`7f7e973`](https://github.com/WorkofAditya/SciNET-Link/commit/7f7e9733f40233725b723e97a3413451730fbf3a): Built the earlier PC-control tools, including remote keyboard and touchpad input.
- [`339ef69`](https://github.com/WorkofAditya/SciNET-Link/commit/339ef69b18e3c5e7f0a7e7e8f8e8ad8a2f39e4f1), [`63e463d`](https://github.com/WorkofAditya/SciNET-Link/commit/63e463d): Added real-time desktop mirroring over WebRTC instead of repeatedly fetching screenshots.
- [`a4918e4`](https://github.com/WorkofAditya/SciNET-Link/commit/a4918e4), [`6202a16`](https://github.com/WorkofAditya/SciNET-Link/commit/6202a16): Added an on-demand process manager for viewing and controlling running Windows applications.
- [`15b4ded`](https://github.com/WorkofAditya/SciNET-Link/commit/15b4ded), [`1187aed`](https://github.com/WorkofAditya/SciNET-Link/commit/1187aed): Began the native Android app and replaced the starter screen with the SciNET Link app shell.
- [`4eb5afc`](https://github.com/WorkofAditya/SciNET-Link/commit/4eb5afc), [`65376f1`](https://github.com/WorkofAditya/SciNET-Link/commit/65376f1): Added native Android screens for files, clipboard and processes, including a thumbnail-based file grid and live clipboard updates.
- [`70765f3`](https://github.com/WorkofAditya/SciNET-Link/commit/70765f3), [`1e6ab48`](https://github.com/WorkofAditya/SciNET-Link/commit/1e6ab48): Added the native dashboard and controller input, including support for holding keys instead of sending every press as a separate tap.
- [`961443a`](https://github.com/WorkofAditya/SciNET-Link/commit/961443a), [`9d7b723`](https://github.com/WorkofAditya/SciNET-Link/commit/9d7b723): Added an analog joystick mode for the earlier remote game controller.
- [`573604a`](https://github.com/WorkofAditya/SciNET-Link/commit/573604a): Added the Android peer-network service that lets each device act as both a server and a client.
- [`de15a4d`](https://github.com/WorkofAditya/SciNET-Link/commit/de15a4d), [`9176b99`](https://github.com/WorkofAditya/SciNET-Link/commit/9176b99): Added QR-based peer pairing and the flow for connecting devices on the same local network.
- [`b3dafc9`](https://github.com/WorkofAditya/SciNET-Link/commit/b3dafc9), [`6c991f8`](https://github.com/WorkofAditya/SciNET-Link/commit/6c991f8): Added direct peer-to-peer file transfers and the Android transfer inbox and sender screens.
- [`893e81a`](https://github.com/WorkofAditya/SciNET-Link/commit/893e81a), [`39a1a79`](https://github.com/WorkofAditya/SciNET-Link/commit/39a1a79), [`71bafb6`](https://github.com/WorkofAditya/SciNET-Link/commit/71bafb6): Added the live mesh topology graph and the exchange of peer and connection status between devices.
- [`41b4cce`](https://github.com/WorkofAditya/SciNET-Link/commit/41b4cce), [`e7240a9`](https://github.com/WorkofAditya/SciNET-Link/commit/e7240a9): Added the in-app messenger and local conversation history.
- [`e752d42`](https://github.com/WorkofAditya/SciNET-Link/commit/e752d42), [`2d6586b`](https://github.com/WorkofAditya/SciNET-Link/commit/2d6586b), [`9f11f57`](https://github.com/WorkofAditya/SciNET-Link/commit/9f11f57): Added folder sharing, voice notes and support for sending more than one attachment in a conversation.
- [`427ad7b`](https://github.com/WorkofAditya/SciNET-Link/commit/427ad7b), [`fc4f3a3`](https://github.com/WorkofAditya/SciNET-Link/commit/fc4f3a3): Added notifications for incoming messages and attachments while the app is in the background.
- [`9c7291a`](https://github.com/WorkofAditya/SciNET-Link/commit/9c7291a), [`6bb1000`](https://github.com/WorkofAditya/SciNET-Link/commit/6bb1000): Added mesh-wide activity updates so connected devices can show message and file-transfer activity across the topology.
- [`13855fc`](https://github.com/WorkofAditya/SciNET-Link/commit/13855fc), [`286a7c0`](https://github.com/WorkofAditya/SciNET-Link/commit/286a7c0): Introduced Mesh Radio, with audio carried over the existing peer connections and radio controls in the device interface.
- [`2b69496`](https://github.com/WorkofAditya/SciNET-Link/commit/2b69496), [`a969a18`](https://github.com/WorkofAditya/SciNET-Link/commit/a969a18): Added radio capability negotiation and per-session stream IDs, allowing peers to handle radio streams without confusing separate sessions.
- [`f12a447`](https://github.com/WorkofAditya/SciNET-Link/commit/f12a447), [`51a61f3`](https://github.com/WorkofAditya/SciNET-Link/commit/51a61f3): Improved the radio audio path and made the capture setup work with the Android recording APIs.
- [`d2c653d`](https://github.com/WorkofAditya/SciNET-Link/commit/d2c653d), [`5630717`](https://github.com/WorkofAditya/SciNET-Link/commit/5630717): Added a token-owned peer-session registry to keep connection attempts and active sessions under one clear owner.
- [`0c83ff6`](https://github.com/WorkofAditya/SciNET-Link/commit/0c83ff6), [`850dd56`](https://github.com/WorkofAditya/SciNET-Link/commit/850dd56): Connected session ownership to the network service and added periodic reconciliation when peer state changes.
- [`225a138`](https://github.com/WorkofAditya/SciNET-Link/commit/225a138), [`7d54fd1`](https://github.com/WorkofAditya/SciNET-Link/commit/7d54fd1), [`83958a1`](https://github.com/WorkofAditya/SciNET-Link/commit/83958a1): Added automated tests for peer-session ownership and arbitration, and included them in Android CI.
- [`b0d0e8a`](https://github.com/WorkofAditya/SciNET-Link/commit/b0d0e8a): Added a GitHub Actions build that produces an Android APK artifact.

### Changed

- [`8c2ec58`](https://github.com/WorkofAditya/SciNET-Link/commit/8c2ec58), [`15b4ded`](https://github.com/WorkofAditya/SciNET-Link/commit/15b4ded): Shifted SciNET Link's focus from the earlier PC-control dashboard to a native Android app built around automatic peer-mesh networking.
- [`4615977`](https://github.com/WorkofAditya/SciNET-Link/commit/4615977): Updated the Android app identity to SciNET Link, keeping it distinct from SciNET Remote.
- [`f5661f2`](https://github.com/WorkofAditya/SciNET-Link/commit/f5661f2), [`d49318f`](https://github.com/WorkofAditya/SciNET-Link/commit/d49318f): Made Radio Mode and file transfers mutually exclusive, stopping active transfers when radio starts.
- [`a1fea4e`](https://github.com/WorkofAditya/SciNET-Link/commit/a1fea4e), [`047cb51`](https://github.com/WorkofAditya/SciNET-Link/commit/047cb51): Tightened radio requests and checked peer support before changing modes.
- [`07187ed`](https://github.com/WorkofAditya/SciNET-Link/commit/07187edee27d9c0a1d816a42786614e6af035956): Set the Android app version to 0.4.0 (version code 4).

### Fixed

- [`d283a5e`](https://github.com/WorkofAditya/SciNET-Link/commit/d283a5e): Fixed local mDNS registration holding up the Windows service during startup.
- [`c881368`](https://github.com/WorkofAditya/SciNET-Link/commit/c881368): Made dashboard socket reconnections more resilient after a dropped connection.
- [`03cb993`](https://github.com/WorkofAditya/SciNET-Link/commit/03cb993), [`955938f`](https://github.com/WorkofAditya/SciNET-Link/commit/955938f), [`e147375`](https://github.com/WorkofAditya/SciNET-Link/commit/e147375): Improved recovery when the local network changes, including refreshing old peer addresses and restarting discovery when an IP address becomes available.
- [`8cba7ed`](https://github.com/WorkofAditya/SciNET-Link/commit/8cba7ed): Fixed reconnect races by preferring resolved peer addresses and avoiding competing connection attempts.
- [`2762ef3`](https://github.com/WorkofAditya/SciNET-Link/commit/2762ef3), [`49e9bcb`](https://github.com/WorkofAditya/SciNET-Link/commit/49e9bcb): Fixed device-rename edge cases so a renamed peer is announced again after its previous discovery registration has been removed.
- [`c18d9c8`](https://github.com/WorkofAditya/SciNET-Link/commit/c18d9c8): Handled received files more gracefully when the device does not have an app installed to open them.
- [`f4f621a`](https://github.com/WorkofAditya/SciNET-Link/commit/f4f621a), [`b9fbdde`](https://github.com/WorkofAditya/SciNET-Link/commit/b9fbdde): Fixed attachment handling and cleanup around incoming messages, including folder previews and recorder shutdown.
- [`564e151`](https://github.com/WorkofAditya/SciNET-Link/commit/564e151), [`ff06ba4`](https://github.com/WorkofAditya/SciNET-Link/commit/ff06ba4): Fixed the WebSocket receive loop so heartbeat acknowledgements are handled in the right place.
- [`3243547`](https://github.com/WorkofAditya/SciNET-Link/commit/3243547), [`6d04247`](https://github.com/WorkofAditya/SciNET-Link/commit/6d04247), [`2a4c2c5`](https://github.com/WorkofAditya/SciNET-Link/commit/2a4c2c5): Made peer socket registration and cleanup safer when a connection is cancelled or the network changes.
- [`5d38d7d`](https://github.com/WorkofAditya/SciNET-Link/commit/5d38d7d), [`0995895`](https://github.com/WorkofAditya/SciNET-Link/commit/0995895), [`a62c3df`](https://github.com/WorkofAditya/SciNET-Link/commit/a62c3df): Fixed duplicate inbound connections and made the preferred connection direction consistent for each pair of peers.
- [`d8615e4`](https://github.com/WorkofAditya/SciNET-Link/commit/d8615e4), [`f8e3879`](https://github.com/WorkofAditya/SciNET-Link/commit/f8e3879): Made session setup and teardown safer, and stopped callbacks from an old session interfering with a newer one.
- [`c5dc03c`](https://github.com/WorkofAditya/SciNET-Link/commit/c5dc03c), [`dcf4330`](https://github.com/WorkofAditya/SciNET-Link/commit/dcf4330): Guarded against delayed discovery and socket callbacks changing peer state after a newer discovery cycle has started.
- [`f1c6421`](https://github.com/WorkofAditya/SciNET-Link/commit/f1c6421), [`9e32285`](https://github.com/WorkofAditya/SciNET-Link/commit/9e32285): Ensured peer sessions are invalidated when their underlying network disappears.
- [`89a7127`](https://github.com/WorkofAditya/SciNET-Link/commit/89a7127), [`1b73790`](https://github.com/WorkofAditya/SciNET-Link/commit/1b73790): Cleaned up stale connection attempts and kept active sockets from being dropped just because a discovery lease expired.
- [`e7e48ba`](https://github.com/WorkofAditya/SciNET-Link/commit/e7e48ba), [`d982424`](https://github.com/WorkofAditya/SciNET-Link/commit/d982424): Put limits on radio queues and serialized WebSocket writes to avoid unbounded buffering and competing writes.
- [`591aff3`](https://github.com/WorkofAditya/SciNET-Link/commit/591aff3): Made peer connection-state updates safe to repeat without creating duplicate transitions.

### Removed

- [`19e2277`](https://github.com/WorkofAditya/SciNET-Link/commit/19e2277): Removed simulated devices from the normal discovery view so it reflects actual peers rather than test entries.
- [`912b90e`](https://github.com/WorkofAditya/SciNET-Link/commit/912b90e), [`0bae0fd`](https://github.com/WorkofAditya/SciNET-Link/commit/0bae0fd): Removed demo chat replies and replaced the temporary messaging behaviour with real incoming-message handling.
- [`15b4ded`](https://github.com/WorkofAditya/SciNET-Link/commit/15b4ded): Archived the earlier web frontend as the project moved to its native Android implementation.
