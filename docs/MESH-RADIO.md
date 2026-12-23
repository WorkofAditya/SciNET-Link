# Mesh Radio

Mesh Radio provides live audio over the peer WebSockets already used by SciNET-Link. It has a broadcast mode and an accepted one-to-one conversation mode.

Radio audio is carried in binary frames. Text messages continue to use the JSON control channel.

## Broadcast

Broadcast is a local microphone session. It sends audio to radio-capable peers connected to the device. A peer that receives a broadcast can play it and forward it to other radio-capable peers, except the peer it received the frame from.

The broadcast frame carries a hop limit. Each relay reduces the remaining TTL. Receivers also track sequence numbers by source and stream ID to avoid playing duplicate frames or forwarding loops.

A broadcast does not require each recipient to accept an invitation. One-to-one conversations do require acceptance.

## One-to-one conversation

A user selects **Radio conversation** from a peer's device menu. The caller sends a radio request. The receiving device can accept or reject it. Once accepted, the two devices exchange directed audio frames.

Directed frames identify the target device and are not relayed to third-party peers. Either side can end the session.

## Audio capture and playback

The Android audio path uses `AudioRecord` and `AudioTrack` with mono, signed 16-bit PCM. The current format is 24,000 samples per second, divided into 20 ms frames.

The app requests Android's voice-communication audio source and uses device-supported audio effects where available:

- acoustic echo cancellation
- noise suppression
- automatic gain control

The exact effect support depends on the Android device and its audio stack.

## Compatibility and sample-rate negotiation

Peers advertise radio capabilities during the `hello` / `welcome` handshake:

| Capability | Format |
| --- | --- |
| `radio-pcm24k-v2` | 24 kHz mono PCM16 |
| `radio-pcm16-v1` | 16 kHz mono PCM16 |

New peers advertise and decode both formats. A sender chooses the format supported by each recipient. When a 24 kHz broadcast is forwarded to a peer that only supports the legacy format, the relay resamples that frame to 16 kHz.

Each packet includes the source device ID, optional target device ID, sample rate where required, broadcast flag, hop TTL, sequence number, and stream ID. The stream ID separates a new radio session from an earlier stream that used the same source device.

## Mesh link display

Radio session state is sent as `radio_link_state` control events and can be forwarded through the mesh. This allows the mesh view to show active radio links even on devices that are not part of the one-to-one call.

These link events describe session state. They do not carry the audio itself.

## Audio routing

When the proximity sensor is available, holding the phone near the ear selects the earpiece. Moving it away selects the loudspeaker. Android 12 and newer use the communication-device routing API; older versions use the legacy speakerphone route.

When a radio session starts, the service updates its foreground notification to indicate microphone use. Microphone permission is required.

## Mode rules

Mesh Radio and Mesh Transfer are mutually exclusive. Entering Radio Mode stops active file transfers on the local device and prevents new file offers from being accepted. Text messages remain available through **Msg conversation**.

Broadcast audio is relayed only through radio-capable peers. File data is never relayed through the mesh.
