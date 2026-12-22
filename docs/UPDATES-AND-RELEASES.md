# Updates and releases

SciNET-Link checks a JSON document in the repository's default branch to find the latest published app version and APK URL.

The metadata file is:

```text
https://raw.githubusercontent.com/WorkofAditya/SciNET-Link/main/update.json
```

## Update check

The app checks for an update when the main activity is created. The Profile screen also has an App version action that can check again on demand.

The manager reads the installed version from Android package metadata and compares it with the version in `update.json`. It validates the version and download URL before offering an update. Version comparison accounts for numeric version components and pre-release identifiers.

When a newer version is available, the current visible update action opens the APK download URL in the browser. The user remains in control of downloading and installing the APK.

## Metadata format

The release publisher writes these fields:

| Field | Meaning |
| --- | --- |
| `version` | Parsed semantic version |
| `releaseName` | Release title, or a generated title |
| `tagName` | Git tag for the release |
| `releaseNotes` | GitHub Release body |
| `downloadUrl` | Browser download URL for the APK asset |
| `apkName` | Name of the attached APK asset |
| `publishedAt` | Release publication timestamp |

The app uses the version and download URL to decide whether an update is available. The remaining fields provide release context.

## Publishing a release

The `Publish release update metadata` workflow runs when a GitHub Release is published. It checks out `main`, runs `.github/scripts/publish-update-metadata.py`, and updates `update.json`.

The script reads the release event, finds a semantic version in the release name or tag, requires exactly one APK asset, checks that the asset URL belongs to this repository's GitHub Releases, and writes the metadata.

The workflow is release-event driven. It does not run on repository file pushes or pull requests.

## Download and install implementation

The visible update action currently opens the validated release APK URL in the browser. The update manager also contains Android DownloadManager and install-notification handling for its download-receiver path. Android may require the user to allow app installs from the browser or file manager that opens the APK.
