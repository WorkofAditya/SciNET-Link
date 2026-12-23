# File transfers and folders

SciNET-Link transfers file contents directly between connected devices. The WebSocket is used to offer a transfer and exchange its state. The receiver then downloads the file from the sender's HTTP endpoint in binary chunks.

A third device in the mesh is not used as a file relay.

## Sending a file

1. Open the action menu for a connected device.
2. Choose **Send files**, or attach a file inside a conversation.
3. SciNET-Link reads the file name, size, and MIME type from Android's content resolver.
4. The sender creates a transfer ID and sends a `file_offer` message over the peer WebSocket.
5. The receiver sees an incoming-transfer prompt and can accept or decline.
6. After acceptance, the receiver requests the file in chunks from the sender.
7. The receiver writes each chunk to a temporary partial file and reports progress.
8. When the received byte count matches the offered size, the app publishes the completed file to the device's downloads area.

The receiver pulls the bytes. This lets the sender serve only the requested portion of its selected file.

## Chunk format

The current client uses 1 MiB chunks. The endpoint accepts requests up to 2 MiB.

```http
GET /api/transfers/{transferId}/chunk?offset={bytes}&length={bytes}
X-SciNET-From: <receiver-device-id>
```

The response is a raw `application/octet-stream` body. File data is not Base64-encoded or wrapped in a JSON message.

The sender validates the request against the active peer connection and outgoing transfer state. The request must come from a private LAN address and identify a currently connected peer. If the peer has a known endpoint address, the request address must match it.

## Progress and controls

The app tracks outgoing and incoming transfer state. The receiver reports acknowledged byte counts over the peer WebSocket so both devices can update their progress views.

- **Pause** stops new chunk requests after the current request has finished.
- **Resume** starts again from the receiver's current byte offset.
- **Cancel** stops the transfer and removes the receiver's partial file.
- **Decline** rejects an incoming offer before its data is downloaded.

A failed connection or incomplete chunk marks the transfer as failed.

## Limits and saved files

- Maximum file size: 50 GiB.
- Normal chunk size: 1 MiB.
- Maximum accepted chunk request: 2 MiB.
- Maximum text-message length: 16,000 characters.

On Android 10 and newer, completed files are saved under the public `Downloads/SciNET` directory through MediaStore. On Android 8 and 9, they are saved under the app-specific external Downloads/SciNET directory.

File names are cleaned before use. The app keeps the Android content URI for selected outgoing files so it can read the source without first copying it into a separate staging folder.

## Sending to all connected devices

A file can be sent to all devices directly connected to the sender. SciNET-Link creates a separate direct offer for each connected peer. This is not a single file packet forwarded through the mesh.

When a file is sent as a chat attachment, the sender also gets a record in the broadcast conversation.

## Folder sharing

Folder sharing uses Android's Storage Access Framework. The selected folder is read through `DocumentFile`, recursively collected, and written as a ZIP archive in the app-private `folder-shares` directory. The source folder is not moved or modified. The ZIP is then sent like any other file.

The archive preserves the selected root folder and relative paths, including empty directories. Preparation progress is shown while entries are written.

## Interaction with Mesh Radio

File transfers require **Mesh Transfer** mode. Entering **Mesh Radio** cancels active transfers on that device, and incoming file offers are rejected while Radio Mode is active. Text conversations remain available in Radio Mode.

The archive size, rather than the sum of the original files, is subject to the 50 GiB per-file transfer limit.
