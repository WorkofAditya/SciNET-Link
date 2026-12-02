#!/usr/bin/env python3
"""Build update.json from the published GitHub Release event."""

import json
import os
import re
import sys
from pathlib import Path

VERSION_PATTERN = re.compile(
    r"(?<![0-9])v?(\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?)(?![0-9.])",
    re.IGNORECASE,
)


def release_version(*candidates: str) -> str:
    for candidate in candidates:
        match = VERSION_PATTERN.search(candidate or "")
        if match:
            return match.group(1)
    raise SystemExit(
        "Could not find a semantic version (for example, 0.5.0) "
        "in the release heading or tag."
    )


def main() -> None:
    event_path = os.environ.get("GITHUB_EVENT_PATH")
    if not event_path:
        raise SystemExit("GITHUB_EVENT_PATH is not available.")

    with open(event_path, "r", encoding="utf-8") as event_file:
        event = json.load(event_file)

    release = event.get("release") or {}
    if release.get("draft"):
        raise SystemExit("Draft releases cannot publish update metadata.")

    release_name = (release.get("name") or "").strip()
    tag_name = (release.get("tag_name") or "").strip()
    version = release_version(release_name, tag_name)

    apk_assets = [
        asset
        for asset in release.get("assets", [])
        if (asset.get("name") or "").lower().endswith(".apk")
    ]
    if len(apk_assets) != 1:
        names = ", ".join(asset.get("name", "<unnamed>") for asset in apk_assets)
        raise SystemExit(
            "Expected exactly one APK asset on the release; "
            f"found {len(apk_assets)}{(': ' + names) if names else ''}."
        )

    apk = apk_assets[0]
    download_url = (apk.get("browser_download_url") or "").strip()
    if not download_url.startswith(
        "https://github.com/WorkofAditya/SciNET-Link/releases/download/"
    ):
        raise SystemExit("The release APK does not have a valid GitHub download URL.")

    metadata = {
        "version": version,
        "releaseName": release_name or f"SciNET Link {version}",
        "tagName": tag_name,
        "releaseNotes": release.get("body") or "",
        "downloadUrl": download_url,
        "apkName": apk.get("name") or "",
        "publishedAt": release.get("published_at"),
    }

    Path("update.json").write_text(
        json.dumps(metadata, ensure_ascii=False, indent=2) + "\n",
        encoding="utf-8",
    )
    print(f"Prepared update.json for SciNET Link {version} ({apk.get('name')}).")


if __name__ == "__main__":
    try:
        main()
    except (OSError, json.JSONDecodeError) as error:
        print(f"Unable to prepare release metadata: {error}", file=sys.stderr)
        raise SystemExit(1)
