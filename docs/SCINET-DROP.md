# SciNET Drop

SciNET Drop lets someone download selected files from a browser without installing SciNET-Link on the receiving device.

The sender starts a Drop session from the local device menu, selects files, and shares the resulting QR code or link. The recipient opens it in a browser while connected to the same reachable local network.

## Session behavior

- One active Drop session is maintained at a time.
- A session can contain up to 20 unique files.
- The session expires after 30 minutes.
- Each file is limited to 50 GiB.
- The session is served by the existing local HTTP service on TCP port `8765`.

Starting another Drop session stops the previous one. Closing the QR dialog does not itself stop the active session. The current QR can be opened again from the relevant transfer entry while the session remains valid.

The link contains a random token. The server checks both the token and the remote client's private/local address before returning the session.

## Browser experience

For a single file, opening the base Drop URL redirects to that file. For multiple files, the base URL returns a small HTML page listing the files and their sizes. The recipient chooses which file to download.

Files are streamed from the sender's selected Android content URI. SciNET-Link does not first upload the file to a cloud service.

## HTTP Range support

The file route supports standard byte-range requests, including:

- a range with a start and end offset
- a range from a start offset to the end of the file
- a suffix range requesting the last bytes

A valid range allows a compatible browser or download manager to request only part of the file. Invalid or unsatisfiable ranges receive a range error response. Responses use a streaming output path and do not need to load the whole file into memory.

## Network scope

SciNET Drop is for local-network access. It is not a public file-hosting service. The receiving device must be able to reach the sender's address on port `8765`, and the network must allow client-to-client traffic.
