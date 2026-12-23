# Build and CI

This document covers local builds, unit tests, and the repository's GitHub Actions workflows.

## Toolchain

| Tool | Version |
| --- | --- |
| JDK | 17 |
| Gradle used by CI | 8.11.1 |
| Android Gradle Plugin | 8.10.1 |
| Kotlin | 2.1.21 |
| Android compile SDK | 36 |
| Android target SDK | 35 |
| Minimum Android SDK | 26 |

Install Android SDK 36 and accept the required SDK licenses before building. The repository does not currently include a Gradle wrapper, so use a local Gradle installation or open the project in Android Studio with a compatible Gradle setup.

## Local build

From the repository root:

```bash
gradle --no-daemon testDebugUnitTest assembleDebug
```

To build only the debug APK:

```bash
gradle --no-daemon assembleDebug
```

The APK output is:

```text
app/build/outputs/apk/debug/app-debug.apk
```

## Unit tests

The current unit-test sources cover:

| Test file | Coverage |
| --- | --- |
| `AppUpdateManagerTest.kt` | Version parsing and update comparison |
| `LocalNetworkScannerTest.kt` | IPv4 subnet bounds and candidate address generation |
| `PairingCodeCodecTest.kt` | Pairing payload encoding and validation |
| `PeerSessionRegistryTest.kt` | Per-peer session ownership and simultaneous connection arbitration |
| `SciNETDropRangeTest.kt` | HTTP byte-range parsing |

Run the tests with `gradle --no-daemon testDebugUnitTest`.

## Android APK workflow

`.github/workflows/android-apk.yml` is intentionally manual-only. Its only trigger is `workflow_dispatch`. It does not run for pushes, pull requests, README or license edits, or source-code changes.

When manually started, it checks out the selected ref, sets up JDK 17 and Gradle 8.11.1, runs unit tests, assembles the debug APK, and uploads the APK as the `SciNET-Link-debug-apk` artifact. The artifact is retained for 14 days.

To start it, open the repository's **Actions** tab, choose **Android APK**, select the branch, and choose **Run workflow**.

GitHub only displays the manual **Run workflow** button when the workflow file is present on the repository's default branch. Until this change reaches `main`, the button may not be available in the repository UI even though the workflow file exists on this feature branch.

## Release metadata workflow

`.github/workflows/publish-release-update.yml` is separate from the build workflow. It runs only when a GitHub Release is published. It does not run because a repository file changed.

The release workflow uses the published release's APK asset to regenerate `update.json` on `main`. It expects exactly one APK asset. See [Updates and releases](UPDATES-AND-RELEASES.md).

## Documentation changes

Ordinary documentation changes do not start an APK build because the build workflow has no `push` or `pull_request` trigger. The release metadata workflow is triggered by a published release event, not by changed file paths.
