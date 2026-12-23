# Network diagnostics

SciNET-Link has a live network log view in the Profile screen. The same entries are written to Android Logcat under the tag:

```text
SciNET-Network
```

## Log lifetime

The in-app log store is memory-only. A new diagnostics session starts from `MainActivity.onCreate` and clears the in-memory buffer. Logs from the previous app launch are not shown in the next launch.

Older builds wrote a log file to app storage. The current startup code removes that legacy file. New log entries are not written to disk by `NetworkLogStore`.

The logs remain available while the current process is running. Closing or restarting the app starts a fresh session.

## Live updates and limits

The log screen subscribes to the current buffer and receives entries as they are added. It does not need to reload a file.

The store keeps a bounded in-memory buffer. When it grows beyond 1.5 million characters, the oldest part is trimmed to bring it down to 1 million characters. The UI snapshot is limited to the most recent 64 KiB, and the Profile screen also limits the amount of text it renders.

Entries include a timestamp, severity, tag, message, and stack trace when an error includes one. The store forwards each entry to Android's normal Logcat APIs as well.

## Sharing logs

The Profile screen provides a copy action for the visible network log text. Review copied logs before posting them publicly; network diagnostics can contain device IDs, local IP addresses, peer names, and connection details.
