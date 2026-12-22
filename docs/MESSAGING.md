# Messaging

SciNET-Link supports private conversations with connected peers and a broadcast conversation for devices connected directly to the local node. Text messages use the peer WebSocket. Files and voice notes appear in the conversation but are transferred through the file-transfer channel.

## Private conversations

Open a connected device's menu and choose **Messages**. A conversation supports:

- text messages
- file attachments
- voice-note attachments
- incoming attachment acceptance or decline
- attachment and transfer status
- opening a completed attachment with an Android app that supports its file type

Text messages are limited to 16,000 characters. The app records an outgoing message locally after it has been sent successfully.

## Broadcast conversation

Choose **Broadcast** from the local device menu to open the conversation for all devices directly connected to the local node. Text messages and file attachments are sent separately to each connected peer.

Broadcast is not a guarantee that every node visible elsewhere in the mesh will receive the message. Text-message payloads are not automatically forwarded through other peers.

## Voice notes

Voice notes are recorded on the device with Android's `MediaRecorder`:

- MPEG-4 container
- AAC audio
- 44.1 kHz sample rate
- 96 kbps encoding bit rate
- maximum recording length: 2 minutes

The recording is saved temporarily under app-private `voice-messages` storage and then sent as a voice attachment. If the user leaves the composer during an unfinished recording, the app releases the recorder and deletes that unfinished file.

The receiver must accept an incoming voice attachment before it is downloaded. Once complete, it can be played in the conversation.

## Local history

Messages and attachment records are stored in the app-private SQLite database `scinet-conversations.db`. The database stores the peer or broadcast conversation ID, direction, message kind, text or attachment details, transfer status, read state, and timestamp.

The app retains the latest 400 messages per conversation. History is local to the installation and is not synchronised through a central account or cloud service.

## Notifications

Incoming messages can produce Android notifications while the app is in the background. On Android 13 and newer, the app requests notification permission. A notification can open the relevant conversation in SciNET-Link.

## Mesh activity

Successful message sends publish a small activity event that can be relayed for the mesh view. These events help show that a message was sent across a link; they are separate from the message content itself.
