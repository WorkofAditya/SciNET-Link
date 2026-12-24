## [0.7.0] - 2026-12-24

### Added

- [`dc281ac`](https://github.com/WorkofAditya/SciNET-Link/commit/dc281ac071f8b496a16b6df450240f62c45c28ad) **Add dedicated Mesh Radio broadcast menu:** Added a separate two-action self-device menu for Mesh Radio, with a microphone-based Broadcast action and Rename device. Broadcast starts the existing live voice-broadcast session directly instead of opening a chat; Mesh Transfer retains its existing actions.

- [`fb1b93f`](https://github.com/WorkofAditya/SciNET-Link/commit/fb1b93f9f22d2d5bc8ece0662da1c6397f21827b) **Add in-app legal document viewer:** Added a License menu containing the GNU GPL v3.0 licence, Copyright notice and Trademarks notice. Each document is loaded from the repository and displayed inside the app using the existing Markdown preview, with loading, error and retry states.

- [`be8f1ff`](https://github.com/WorkofAditya/SciNET-Link/commit/be8f1fffffe58d88e38fb325e9594e657b8ec3ee) **Add profile development and application actions:** Added a GitHub repository shortcut and reorganised the profile resources into Development and Application sections. Added an app-version action and moved Logs into the Application section. Action rows include matching icons and short descriptions.

- [`87d66b3`](https://github.com/WorkofAditya/SciNET-Link/commit/87d66b3ffbc2bfa310208f28fe6db50eb4ead2ef) **Add explicit app update check status:** Extended the existing update manager to distinguish an available update, an up-to-date installation and a failed check. The existing startup update check and browser-based APK download flow remain in place.

- [`2f5077d`](https://github.com/WorkofAditya/SciNET-Link/commit/2f5077da0c9c843cba76d60ea7d7f3ef11f47b41), [`a9e1779`](https://github.com/WorkofAditya/SciNET-Link/commit/a9e1779b91764dde60c91045a27e312175a3136c), [`6311911`](https://github.com/WorkofAditya/SciNET-Link/commit/6311911be2336146b238bdaafe39b0e656b21d04) Add a full-screen broadcast conversation using the existing chat interface. Text, file and recorded voice messages are sent to all currently connected devices.

- [`c55b31d`](https://github.com/WorkofAditya/SciNET-Link/commit/c55b31d74a682e0b0a218d1b2da060188a465a39) Add self-device actions: Added a four-action menu for broadcast, SciNET Drop, APK sharing and device rename, using the existing peer-device bottom sheet and animations. Device names are saved on the device and shared with connected peers.

### Changed

- [`c0e9cb8`](https://github.com/WorkofAditya/SciNET-Link/commit/c0e9cb81f371321d45f98509ca29167c2cd2dc22) **Remove trademark symbol from profile heading:** Display the product name as “SciNET-Link” without the ™ symbol.

- [`69a8c84`](https://github.com/WorkofAditya/SciNET-Link/commit/69a8c84aeea5cba6dbe4654a70b6cddaf68a5550) **Move the installed version into the Application section:** Removed the version number from beneath the app tagline so the version is shown in the App version action.

- [`f18f51d`](https://github.com/WorkofAditya/SciNET-Link/commit/f18f51ded72cc8012b0e1da08598716324547ec1): Start bounded private-subnet scanning immediately as the primary discovery path. Defer mDNS registration and browsing until the first complete subnet scan finishes, then keep mDNS active as secondary discovery.
- [`1537ea2`](https://github.com/WorkofAditya/SciNET-Link/commit/1537ea2b62c563b45fc19563fc2921d6c0db664e): Make LAN peers initiate an outbound connection immediately when first discovered locally. Accept the first inbound connection when the peer has not already started dialing; use peer-ID ordering only to resolve a simultaneous-dial collision.

- [`4fd3fa6`](https://github.com/WorkofAditya/SciNET-Link/commit/4fd3fa6018840da75df3af352ce815688b4722a9) Restore the developer tile's original dimensions and padding, reducing only the gap between the name and handle.

- [`c55b31d`](https://github.com/WorkofAditya/SciNET-Link/commit/c55b31d74a682e0b0a218d1b2da060188a465a39) Refine the developer profile row and local-device actions: Tightened the name/handle spacing and vertically centered both labels. Tapping the local device now opens the same bottom-sheet style and animation used for other devices; logs are kept only in memory for the current launch.

### Fixed

- [`844aa88`](https://github.com/WorkofAditya/SciNET-Link/commit/844aa8869ccf72d28bf5fed36510258327c2f2f2) Pass the broadcast chat payload as a `JSONObject` to the peer sender, fixing the Kotlin compile error.
- [`45d8c12`](https://github.com/WorkofAditya/SciNET-Link/commit/45d8c12b3162b122869a6436981ad7bfd2b92ad4), [`6311911`](https://github.com/WorkofAditya/SciNET-Link/commit/6311911be2336146b238bdaafe39b0e656b21d04), [`7c10c1e`](https://github.com/WorkofAditya/SciNET-Link/commit/7c10c1e48f4422d438e9f7fe6628f45042ef59c8) Keep sent and received broadcast messages, file offers and voice messages together in the broadcast conversation.

- [`c55b31d`](https://github.com/WorkofAditya/SciNET-Link/commit/c55b31d74a682e0b0a218d1b2da060188a465a39) Keep network logs launch-specific: Removed disk persistence and clear the in-memory log buffer when a new app session starts, so a fresh launch does not show entries from an earlier session.

### Removed

- [`2f5077d`](https://github.com/WorkofAditya/SciNET-Link/commit/2f5077da0c9c843cba76d60ea7d7f3ef11f47b41) Remove the one-off broadcast message popup. The Broadcast action now opens the full chat interface.

- [`c55b31d`](https://github.com/WorkofAditya/SciNET-Link/commit/c55b31d74a682e0b0a218d1b2da060188a465a39) Removed the separate tap, long-press and double-tap actions from the local device node. Its actions now live in the self-device menu.

## [0.6.0] - 2026-12-20

### Added

- [`6e0f0c4`](https://github.com/WorkofAditya/SciNET-Link/commit/6e0f0c42921867b7781089348018c88d55876b09) Update About screen and in-app changelog: Added the tagline "Beyond the noise of networks, connection finds its own way." beneath the SciNET-Link name on the About page, using the version number's secondary text color, and placed the version number directly below it.

- [`6e0f0c4`](https://github.com/WorkofAditya/SciNET-Link/commit/6e0f0c42921867b7781089348018c88d55876b09) Update About screen and in-app changelog: Added an animated in-app changelog bottom sheet that slides up from the bottom of the screen. It loads the repository's CHANGELOG.md directly and displays it as formatted Markdown by reusing the existing CommonMark preview used for release notes. Added loading and error states, retry support, and dismissal through the close button, back button, or tapping the backdrop.

- [`823d360`](https://github.com/WorkofAditya/SciNET-Link/commit/823d360997449393a628cfd2630c7752cf63b842) Redesign help as a minimal full-screen guide; [`09a5c69`](https://github.com/WorkofAditya/SciNET-Link/commit/09a5c69cf30d76358da1e8b6d6959b0b71f00ee5) Add premium full-screen About screen; [`4ee89f9`](https://github.com/WorkofAditya/SciNET-Link/commit/4ee89f951bd6b3de937db2dca54e09048fa4cf5a) Open the About screen from the profile button; [`631f43d`](https://github.com/WorkofAditya/SciNET-Link/commit/631f43d73c4727117839ddaf9eb113f094f9a14b) Polish About screen resource links and layout: Replaced the help popup with a minimal full-screen guide while retaining its existing content. Added an About page with the app logo and version, the developer's GitHub profile, and direct links to Issues / Features, the license, and the changelog.

- [`4f2a9f3`](https://github.com/WorkofAditya/SciNET-Link/commit/4f2a9f3118cdbc34196d395d8124fa01f3344715) Polish the mesh help dialog; [`38bec4a`](https://github.com/WorkofAditya/SciNET-Link/commit/38bec4aaaae0002f45da4df15a9635d402b70451) Add matching profile placeholder beside mesh help: Replaced the stock alert dialog shell with a rounded dark panel that fits SciNET-Link’s interface, without changing the Markdown help guide. Added a matching circular person-icon button beside Help for future profile functionality.

- [`5b73294`](https://github.com/WorkofAditya/SciNET-Link/commit/5b732940ada0dd13cad522b55a23c7818cb3274f) Restore GitHub Actions debug APK artifact uploads: Added an Android CI workflow that builds the debug APK on pushes to `main` and `feature/**`, pull requests targeting `main`, and manual runs. The APK is uploaded as `SciNET-Link-debug-apk` and retained for 14 days.

- [`40082da`](https://github.com/WorkofAditya/SciNET-Link/commit/40082da23a331594cd906b3f7e6a3e0007f5848a), [`5f017fb`](https://github.com/WorkofAditya/SciNET-Link/commit/5f017fbc16e3176bf29be3c7c951123b3c9c9e2f), [`7f61557`](https://github.com/WorkofAditya/SciNET-Link/commit/7f6155714556d3a7bb98a9f866229eaef5b2e3cd), [`a521a74`](https://github.com/WorkofAditya/SciNET-Link/commit/a521a747a8bb319f40726c38313546580e79815a) Show folder ZIP creation progress: Reused the existing transfer progress row during folder scanning and ZIP creation, reporting processed source bytes and switching to normal file-transfer progress when the archive is ready.

- [`6163682`](https://github.com/WorkofAditya/SciNET-Link/commit/61636824199a74e9c4acb7f7daa3d6762f280ddf) Rewrite mesh help as a concise app guide: Replaced the previous help text with a short, structured guide covering connection, file sharing, messages, Mesh Radio, app sharing and updates.
- [`0316a32`](https://github.com/WorkofAditya/SciNET-Link/commit/0316a3299901741b28783ef83d4f399867f24f73) Add Markdown help popup for mesh modes: Added an in-app help popup with a dedicated Markdown guide covering Mesh Transfer and Mesh Radio. The guide is rendered with the same formatting and scrollable WebView presentation as update release notes.

### Changed

- [`6e0f0c4`](https://github.com/WorkofAditya/SciNET-Link/commit/6e0f0c42921867b7781089348018c88d55876b09) Update About screen and in-app changelog: Simplified the developer section to show only "Adityasinh Sodha" and "@WorkofAditya", removing the visible GitHub URL while retaining the existing profile-card interaction.

- [`a60e6be`](https://github.com/WorkofAditya/SciNET-Link/commit/a60e6be44873d43372ea3a23db9fa4e062c2f3cd), [`933e104`](https://github.com/WorkofAditya/SciNET-Link/commit/933e1040fd59d3892d3f49da8e4e761c8cc959d1) Reduce mesh help button size: Reduced the circular help button from 36 dp to 20 dp.
- [`0316a32`](https://github.com/WorkofAditya/SciNET-Link/commit/0316a3299901741b28783ef83d4f399867f24f73) Reposition mesh mode control and add help button: Moved the Mesh Transfer / Mesh Radio control to the upper-left and added a circular help button at the upper-right, using the same accent fill as the Show QR button.
- [`bbcf030`](https://github.com/WorkofAditya/SciNET-Link/commit/bbcf030e056114b3041c6442a24d7405860912ff) Updated headings and improved instructions for connecting devices, file sharing, and messaging features.

## [0.5.0] - 2026-12-03

### Added

- [`086da80`](https://github.com/WorkofAditya/SciNET-Link/commit/086da80e7de80c25e94e5ddd4a466da28308a980) Render update release notes as Markdown: Displayed formatted headings, paragraphs, lists, code, blockquotes and links in the update dialog.
- [`5f3dcb9`](https://github.com/WorkofAditya/SciNET-Link/commit/5f3dcb9bf16d5fd5ce75f0d2928ecc7507650b70) Register a fresh release update workflow: Replaced the previous workflow file so GitHub registers a fresh workflow while keeping the trigger limited to published releases.
- [`e0ea33b`](https://github.com/WorkofAditya/SciNET-Link/commit/e0ea33b27f404dabf3f244426838af507279c65f) Add release-only update metadata workflow: Added a workflow that runs only when a GitHub Release is published and writes the refreshed update metadata to `main`.
- [`af799be`](https://github.com/WorkofAditya/SciNET-Link/commit/af799be80994317ce039060b27c46210e34195ca) Add release metadata publisher: Reads the version from the release heading, falls back to the tag, and copies the full release notes and the release's APK asset URL into `update.json`.
- [`7631be4`](https://github.com/WorkofAditya/SciNET-Link/commit/7631be4670370f9e048f4f497291c8461ca1ce51) Add initial app update metadata: Added the metadata file with the current app version as its baseline.
- [`62c71bd`](https://github.com/WorkofAditya/SciNET-Link/commit/62c71bdf76989afb3003fa5b9ef13d4a15d5b398), [`68b8f17`](https://github.com/WorkofAditya/SciNET-Link/commit/68b8f172ab0a533f51748ca140327fe4415c7f60) Add silent update checks and APK downloads; Keep silent update checks non-blocking on invalid metadata: Added version comparison and background checks against the published metadata.
- [`d13557a`](https://github.com/WorkofAditya/SciNET-Link/commit/d13557ae399e08a8c90934f8c35cbbf494ed80f7) Handle completed app update downloads: Opens Android's installer when SciNET Link is in the foreground or posts an install notification when it is not.
- [`0c2d4dc`](https://github.com/WorkofAditya/SciNET-Link/commit/0c2d4dca50006f1fb989bf4aa1cb35a6ce8ebf90) Add release notes update dialog: Added a scrollable update popup with Update now and Later actions.
- [`0051b4b`](https://github.com/WorkofAditya/SciNET-Link/commit/0051b4b6cb19ab6120d808bd8a673ebbead1e8ca) Test app update version comparison: Added tests for newer, equal, lower and prerelease version ordering.

### Changed

- [`36f3383`](https://github.com/WorkofAditya/SciNET-Link/commit/36f3383cb3f562efa516143b60b35aa9bdd7c9e8), [`5f34510`](https://github.com/WorkofAditya/SciNET-Link/commit/5f34510b5830a35a0ea59992b269ba9b1a49943f) Open update downloads in the default browser: Handed the direct APK URL to Android's browser handler instead of downloading it inside SciNET Link.
- [`086da80`](https://github.com/WorkofAditya/SciNET-Link/commit/086da80e7de80c25e94e5ddd4a466da28308a980) Clarify the update dialog heading: Changed the heading to “New update v<version>”.
- [`d2ceccd`](https://github.com/WorkofAditya/SciNET-Link/commit/d2ceccd4272d2e703f7c7ce30bde366548de76f4) Bump app version to 0.5.0: Set `versionName` to `0.5.0` and `versionCode` to `5` for update-system testing.
- [`5351542`](https://github.com/WorkofAditya/SciNET-Link/commit/53515427f8a8ea26e605154aca5dd40756d395dc) Check for app updates on startup: Checks for updates silently on each app launch and shows the release notes only when a newer version is available.
- [`3be672f`](https://github.com/WorkofAditya/SciNET-Link/commit/3be672fda11cb8fc93d0ac4da1b746c4b15d69ce) Register app update installer permission and receiver: Added Android's package-install permission and download-completion receiver for the installer handoff.
- [`433bccd`](https://github.com/WorkofAditya/SciNET-Link/commit/433bccda8fffe0f5849bafe21c84c7e257f5dcc8), [`67ebba1`](https://github.com/WorkofAditya/SciNET-Link/commit/67ebba1a23f48a9b5e46668a828289f95ea6f527): Added SciNET Drop with short-lived LAN QR links, browser downloads, streamed file delivery with HTTP Range support, and the existing transfer-progress UI.
- [`513827d`](https://github.com/WorkofAditya/SciNET-Link/commit/513827d54b13383bcf4ade1a6c82b97b0f274b17), [`89aafe2`](https://github.com/WorkofAditya/SciNET-Link/commit/89aafe27fd67926e4a55259dcba25ad6824e52e1), [`451e489`](https://github.com/WorkofAditya/SciNET-Link/commit/451e489d48d7787189f9035fdb873b7490182ffd): Simplified the SciNET Drop QR popup to display only the QR code and heading, added a close button that keeps sharing active, and allows reopening it from the transfer row.
- [`4e2d536`](https://github.com/WorkofAditya/SciNET-Link/commit/4e2d536c48d7f2e87e7d22a7427c616f38e19d33): Added QR-based peer pairing for an existing Wi-Fi/Ethernet LAN and for Android's temporary local-only hotspot when no LAN is available.
- [`4e2d536`](https://github.com/WorkofAditya/SciNET-Link/commit/4e2d536c48d7f2e87e7d22a7427c616f38e19d33), [`fe30ee2`](https://github.com/WorkofAditya/SciNET-Link/commit/fe30ee2996280a2ebb5379ce80ef15635aaa7d3a): Added QR scanning that joins the advertised network and connects to the exact SciNET device encoded in the pairing code.
- [`4077e11`](https://github.com/WorkofAditya/SciNET-Link/commit/4077e11781376fd1d5e99c0f455aae88f017c506): Added local-IP detection for an already-enabled Personal Hotspot, without creating a temporary Wi-Fi network.
- [`9a5984c`](https://github.com/WorkofAditya/SciNET-Link/commit/9a5984c21d1baf74ef581ab56dd6966cf4301976): Locked the QR scanner to portrait and added a square corner guide for framing. The guide is visual only; QR decoding and scan handling are unchanged.
- [`5e3267b`](https://github.com/WorkofAditya/SciNET-Link/commit/5e3267bd61dd164e127ebc26f77e9ccc9445c079) — Remove APK artifact upload from Phase 3 workflow: Removed the APK artifact upload step. The workflow still builds the debug APK.
- [`7efc467`](https://github.com/WorkofAditya/SciNET-Link/commit/7efc467d4fba9c521cf8f2e1c13a3facaec09b54), [`338d47c`](https://github.com/WorkofAditya/SciNET-Link/commit/338d47c0765a98ec41d659a0ecba2086ae6d48d1): Added an Android 8 and 9 handoff to Wi-Fi Settings for hotspot QR codes. SciNET detects when the phone joins the advertised network and then completes pairing.
- [`4e2d536`](https://github.com/WorkofAditya/SciNET-Link/commit/4e2d536c48d7f2e87e7d22a7427c616f38e19d33): Kept normal mDNS discovery and existing peer connections as the default. QR pairing only adds an explicit connection path and does not replace a live LAN connection.
- [`4e2d536`](https://github.com/WorkofAditya/SciNET-Link/commit/4e2d536c48d7f2e87e7d22a7427c616f38e19d33), [`08e5daf`](https://github.com/WorkofAditya/SciNET-Link/commit/08e5daf9f146511b275662596849e21a33e315c8): Bound QR-paired WebSocket and file-download traffic to the joined Android network so a phone can keep its normal internet connection separate.
- [`c11e38a`](https://github.com/WorkofAditya/SciNET-Link/commit/c11e38a95d9de3a95951e07fb6e81fca1e0266ff): Restored the vertical arrangement for two peers around the current device and removed peer-to-peer graph lines, so a three-device topology displays as a straight line instead of a triangle.
- [`e0376f4`](https://github.com/WorkofAditya/SciNET-Link/commit/e0376f4e34b28f43dd00d70160720818efc92288): When Wi-Fi is off, Scan QR opens Android Wi-Fi settings and resumes scanning after Wi-Fi is enabled.
- [`e0376f4`](https://github.com/WorkofAditya/SciNET-Link/commit/e0376f4e34b28f43dd00d70160720818efc92288): Moved pairing status and connection instructions into the QR dialog, using clearer user-facing language.
- [`e0376f4`](https://github.com/WorkofAditya/SciNET-Link/commit/e0376f4e34b28f43dd00d70160720818efc92288): Removed the pairing status strip above the Show QR and Scan QR buttons.
- [`4077e11`](https://github.com/WorkofAditya/SciNET-Link/commit/4077e11781376fd1d5e99c0f455aae88f017c506): Reworked Show QR and Scan QR to use the current Wi-Fi, Ethernet, or already-enabled hotspot connection. The relevant Android settings open only when a usable local network is missing.

### Fixed

- [`36368ce`](https://github.com/WorkofAditya/SciNET-Link/commit/36368ce734afd4ba4234d758f0bcfe16ffbb5fc3) — Fix update release note contrast: Set release-note text to white with contrasting code blocks, blockquotes and links for the dark update dialog.
- [`e0376f4`](https://github.com/WorkofAditya/SciNET-Link/commit/e0376f4e34b28f43dd00d70160720818efc92288): The invitation QR dialog now closes automatically as soon as a peer connection succeeds.

- [`4077e11`](https://github.com/WorkofAditya/SciNET-Link/commit/4077e11781376fd1d5e99c0f455aae88f017c506): Prevented QR pairing from attempting a connection when no local route is available, while accepting existing Wi-Fi, Ethernet, and hotspot interfaces.
- [`2a10b34`](https://github.com/WorkofAditya/SciNET-Link/commit/2a10b344ba35dbd0397f91b87b95df73569f067c): Opened Personal Hotspot settings using the action string instead of a hidden Android SDK constant.

### Removed

- [`89aafe2`](https://github.com/WorkofAditya/SciNET-Link/commit/89aafe27fd67926e4a55259dcba25ad6824e52e1): Removed SciNET Drop file broadcasting functionality.
- [`4077e11`](https://github.com/WorkofAditya/SciNET-Link/commit/4077e11781376fd1d5e99c0f455aae88f017c506): Removed Local-Only Hotspot creation, SSID/password QR payloads, automatic hotspot joining, and the legacy manual network-join dialog.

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
- [`339ef69`](https://github.com/WorkofAditya/SciNET-Link/commit/339ef697f06227e6377f67f9a0a77cdeceb16e5a), [`63e463d`](https://github.com/WorkofAditya/SciNET-Link/commit/63e463d2c66d23a6f1de0f4bc7da7c92e248a2ca): Added real-time desktop mirroring over WebRTC instead of repeatedly fetching screenshots.
- [`a4918e4`](https://github.com/WorkofAditya/SciNET-Link/commit/a4918e4279380d1a0b9716fe1edd65229fc58ffa), [`6202a16`](https://github.com/WorkofAditya/SciNET-Link/commit/6202a16da6ed34b8bba36d205df3405a367b0655): Added an on-demand process manager for viewing and controlling running Windows applications.
- [`15b4ded`](https://github.com/WorkofAditya/SciNET-Link/commit/15b4ded837e26c9b1ddc53efa115e6d4c4175109), [`1187aed`](https://github.com/WorkofAditya/SciNET-Link/commit/1187aedb91f3fd26eccc3f117fed7199b727bbb3): Began the native Android app and replaced the starter screen with the SciNET Link app shell.
- [`4eb5afc`](https://github.com/WorkofAditya/SciNET-Link/commit/4eb5afc5b04d7078a1f98dbe72b8978071ef079f), [`65376f1`](https://github.com/WorkofAditya/SciNET-Link/commit/65376f17b10c6a22770c880a164df211c2e98ca6): Added native Android screens for files, clipboard and processes, including a thumbnail-based file grid and live clipboard updates.
- [`70765f3`](https://github.com/WorkofAditya/SciNET-Link/commit/70765f33c442e74e53088edc0d0dfb443466a646), [`1e6ab48`](https://github.com/WorkofAditya/SciNET-Link/commit/1e6ab4831155e1aad1e474d3c7b2cff1a231a9c6): Added the native dashboard and controller input, including support for holding keys instead of sending every press as a separate tap.
- [`961443a`](https://github.com/WorkofAditya/SciNET-Link/commit/961443a8c8958f18a6be248e4afd566e66f23a3b), [`9d7b723`](https://github.com/WorkofAditya/SciNET-Link/commit/9d7b7237be9573201c05c9025ea8925d25fd24a1): Added an analog joystick mode for the earlier remote game controller.
- [`573604a`](https://github.com/WorkofAditya/SciNET-Link/commit/573604a3db0c71498966efa52f594da082a024e0): Added the Android peer-network service that lets each device act as both a server and a client.
- [`de15a4d`](https://github.com/WorkofAditya/SciNET-Link/commit/de15a4dd0947b9f05039a74438883f8485917808), [`9176b99`](https://github.com/WorkofAditya/SciNET-Link/commit/9176b99ff662c2816b4fda93b8acb1ad6be5cfd7): Added QR-based peer pairing and the flow for connecting devices on the same local network.
- [`b3dafc9`](https://github.com/WorkofAditya/SciNET-Link/commit/b3dafc998e53f6ebfe6892b805e217fa2d918f14), [`6c991f8`](https://github.com/WorkofAditya/SciNET-Link/commit/6c991f847a9210dd2756d0015c01793990551d9e): Added direct peer-to-peer file transfers and the Android transfer inbox and sender screens.
- [`893e81a`](https://github.com/WorkofAditya/SciNET-Link/commit/893e81a98e07a064e7bd7ad506e2cd82d691436e), [`39a1a79`](https://github.com/WorkofAditya/SciNET-Link/commit/39a1a79314e129e3b3b06177d9d3105d64723f5b), [`71bafb6`](https://github.com/WorkofAditya/SciNET-Link/commit/71bafb6cb91209af4df8f9e2e4f70b719d5ad232): Added the live mesh topology graph and the exchange of peer and connection status between devices.
- [`41b4cce`](https://github.com/WorkofAditya/SciNET-Link/commit/41b4ccead49e4bfbc475733321ab1d74609b5afe), [`e7240a9`](https://github.com/WorkofAditya/SciNET-Link/commit/e7240a9812bfc675095948248f8f8341d94e552d): Added the in-app messenger and local conversation history.
- [`e752d42`](https://github.com/WorkofAditya/SciNET-Link/commit/e752d42f780319f935efbb7a734c76a09bcf2bb9), [`2d6586b`](https://github.com/WorkofAditya/SciNET-Link/commit/2d6586b1e0ede78ce9b64daa8cdde276541aad3c), [`9f11f57`](https://github.com/WorkofAditya/SciNET-Link/commit/9f11f57a4290aa4a1569e594ac37663c6913c1eb): Added folder sharing, voice notes and support for sending more than one attachment in a conversation.
- [`427ad7b`](https://github.com/WorkofAditya/SciNET-Link/commit/427ad7b79bba5986f64d65e861c135519e7912f7), [`fc4f3a3`](https://github.com/WorkofAditya/SciNET-Link/commit/fc4f3a34d3be7293b3871c1c921fb8c4ccc6a6a2): Added notifications for incoming messages and attachments while the app is in the background.
- [`9c7291a`](https://github.com/WorkofAditya/SciNET-Link/commit/9c7291a4b1bf5a1b24fad130db99123694a383d0), [`6bb1000`](https://github.com/WorkofAditya/SciNET-Link/commit/6bb1000aab97d430fd454c72a88782fe4721427f): Added mesh-wide activity updates so connected devices can show message and file-transfer activity across the topology.
- [`13855fc`](https://github.com/WorkofAditya/SciNET-Link/commit/13855fcf103443c04f0c33999bac0de515c64bca), [`286a7c0`](https://github.com/WorkofAditya/SciNET-Link/commit/286a7c07a2e4d71e511af494371a51a7532caca6): Introduced Mesh Radio, with audio carried over the existing peer connections and radio controls in the device interface.
- [`2b69496`](https://github.com/WorkofAditya/SciNET-Link/commit/2b69496de87a3066503a79b0578feccc51253b9c), [`a969a18`](https://github.com/WorkofAditya/SciNET-Link/commit/a969a18edd2d614fcd0af9e7ff7ef01003a1a580): Added radio capability negotiation and per-session stream IDs, allowing peers to handle radio streams without confusing separate sessions.
- [`f12a447`](https://github.com/WorkofAditya/SciNET-Link/commit/f12a447627936fc87e0ab5d7792823edab80ddfd), [`51a61f3`](https://github.com/WorkofAditya/SciNET-Link/commit/51a61f3067738daf2a9fc0b6eddfa9c2bd81af28): Improved the radio audio path and made the capture setup work with the Android recording APIs.
- [`d2c653d`](https://github.com/WorkofAditya/SciNET-Link/commit/d2c653d83e6e5b1a2d79f2972e575f1261cf4320), [`5630717`](https://github.com/WorkofAditya/SciNET-Link/commit/5630717912e80cffa3cb1d9c88f863c9914a8651): Added a token-owned peer-session registry to keep connection attempts and active sessions under one clear owner.
- [`0c83ff6`](https://github.com/WorkofAditya/SciNET-Link/commit/0c83ff6c401a5eea0d0e610eb7fa6b651da88289), [`850dd56`](https://github.com/WorkofAditya/SciNET-Link/commit/850dd563dbc42c8132a1799f9fd8f22406c09085): Connected session ownership to the network service and added periodic reconciliation when peer state changes.
- [`225a138`](https://github.com/WorkofAditya/SciNET-Link/commit/225a138f8eaad2bf79dcfcc61f39f91a82dd803c), [`7d54fd1`](https://github.com/WorkofAditya/SciNET-Link/commit/7d54fd163dfe6d246782625da9169941e9cb97ed), [`83958a1`](https://github.com/WorkofAditya/SciNET-Link/commit/83958a1e9aa712a6b66dd803bd5c86f0e15b05c6): Added automated tests for peer-session ownership and arbitration, and included them in Android CI.
- [`b0d0e8a`](https://github.com/WorkofAditya/SciNET-Link/commit/b0d0e8a91abbe8deb0f3b52a44dd7af3907691c0): Added a GitHub Actions build that produces an Android APK artifact.

### Changed

- [`8c2ec58`](https://github.com/WorkofAditya/SciNET-Link/commit/8c2ec581abcd13ad85f5ba403d6d2e611a98daee), [`15b4ded`](https://github.com/WorkofAditya/SciNET-Link/commit/15b4ded837e26c9b1ddc53efa115e6d4c4175109): Shifted SciNET Link's focus from the earlier PC-control dashboard to a native Android app built around automatic peer-mesh networking.
- [`4615977`](https://github.com/WorkofAditya/SciNET-Link/commit/46159779e1bda8686b7ce13e1dd4ad4075f46398): Updated the Android app identity to SciNET Link, keeping it distinct from SciNET Remote.
- [`f5661f2`](https://github.com/WorkofAditya/SciNET-Link/commit/f5661f20be6e86798f6465710ff8b18bf4fcc337), [`d49318f`](https://github.com/WorkofAditya/SciNET-Link/commit/d49318f99fab15e071550baeaab8a1efaf00ef33): Made Radio Mode and file transfers mutually exclusive, stopping active transfers when radio starts.
- [`a1fea4e`](https://github.com/WorkofAditya/SciNET-Link/commit/a1fea4e4a1ad9a326e129de02304aec1417721a4), [`047cb51`](https://github.com/WorkofAditya/SciNET-Link/commit/047cb51372cbb18e8bc277daff7dee0faf39e8f0): Tightened radio requests and checked peer support before changing modes.
- [`07187ed`](https://github.com/WorkofAditya/SciNET-Link/commit/07187edee27d9c0a1d816a42786614e6af035956): Set the Android app version to 0.4.0 (version code 4).

### Fixed

- [`d283a5e`](https://github.com/WorkofAditya/SciNET-Link/commit/d283a5ebf09e5001a2e0bf9e0d5b5458bc12106a): Fixed local mDNS registration holding up the Windows service during startup.
- [`c881368`](https://github.com/WorkofAditya/SciNET-Link/commit/c8813689c8d9609f7f7f59a12ba6946661db1246): Made dashboard socket reconnections more resilient after a dropped connection.
- [`03cb993`](https://github.com/WorkofAditya/SciNET-Link/commit/03cb993c77a5b89c6c38ec51402f1ac38d7885e9), [`955938f`](https://github.com/WorkofAditya/SciNET-Link/commit/955938f213d4846fb9ee6084311ddafbd87bf437), [`e147375`](https://github.com/WorkofAditya/SciNET-Link/commit/e147375d56d8fd5fb4baed15e9168e7acabcfb6e): Improved recovery when the local network changes, including refreshing old peer addresses and restarting discovery when an IP address becomes available.
- [`8cba7ed`](https://github.com/WorkofAditya/SciNET-Link/commit/8cba7ed5cb10c5fd80b43b52d5bb35a34f37a6b7): Fixed reconnect races by preferring resolved peer addresses and avoiding competing connection attempts.
- [`2762ef3`](https://github.com/WorkofAditya/SciNET-Link/commit/2762ef3f2087213c39ac350bdc7f048bea6e7ebb), [`49e9bcb`](https://github.com/WorkofAditya/SciNET-Link/commit/49e9bcb0b31434117a4df9bc25028778e28f35a9): Fixed device-rename edge cases so a renamed peer is announced again after its previous discovery registration has been removed.
- [`c18d9c8`](https://github.com/WorkofAditya/SciNET-Link/commit/c18d9c8ec434218d202f08f83170fe4d666f1f3b): Handled received files more gracefully when the device does not have an app installed to open them.
- [`f4f621a`](https://github.com/WorkofAditya/SciNET-Link/commit/f4f621ac23f2c31d4d8286ca44e1d598aaf90ef2), [`b9fbdde`](https://github.com/WorkofAditya/SciNET-Link/commit/b9fbdde2f709f0182ac558812624362833b9f152): Fixed attachment handling and cleanup around incoming messages, including folder previews and recorder shutdown.
- [`564e151`](https://github.com/WorkofAditya/SciNET-Link/commit/564e1511fada907cba79c598f54368512e67406f), [`ff06ba4`](https://github.com/WorkofAditya/SciNET-Link/commit/ff06ba4c5fdb657bf744cf743f992a19bf0eda43): Fixed the WebSocket receive loop so heartbeat acknowledgements are handled in the right place.
- [`3243547`](https://github.com/WorkofAditya/SciNET-Link/commit/32435471ebe8eff572e26182629f1bcbc5aa8ba1), [`6d04247`](https://github.com/WorkofAditya/SciNET-Link/commit/6d042477fd49aa4b1d654fa095960d25800f9ddc), [`2a4c2c5`](https://github.com/WorkofAditya/SciNET-Link/commit/2a4c2c58c638d493210675cba982922b3ba1199b): Made peer socket registration and cleanup safer when a connection is cancelled or the network changes.
- [`5d38d7d`](https://github.com/WorkofAditya/SciNET-Link/commit/5d38d7d3ed17f4e2478f55a52accac2bcc7c6400), [`0995895`](https://github.com/WorkofAditya/SciNET-Link/commit/099589554ba8b2afeb87590a76b70b4876c98ed8), [`a62c3df`](https://github.com/WorkofAditya/SciNET-Link/commit/a62c3df71f3032f89ac41e26198230e82e9e2136): Fixed duplicate inbound connections and made the preferred connection direction consistent for each pair of peers.
- [`d8615e4`](https://github.com/WorkofAditya/SciNET-Link/commit/d8615e48bb45166639c60587a4ce9912e35cb382), [`f8e3879`](https://github.com/WorkofAditya/SciNET-Link/commit/f8e3879a24f41a94a8be0c782407790cef40815d): Made session setup and teardown safer, and stopped callbacks from an old session interfering with a newer one.
- [`c5dc03c`](https://github.com/WorkofAditya/SciNET-Link/commit/c5dc03c5d6299df3be1f7c87077587bd4e56fc8b), [`dcf4330`](https://github.com/WorkofAditya/SciNET-Link/commit/dcf43303f95b7d23687bd98e4b900b0e9dbbd25b): Guarded against delayed discovery and socket callbacks changing peer state after a newer discovery cycle has started.
- [`f1c6421`](https://github.com/WorkofAditya/SciNET-Link/commit/f1c6421ebb853959d3b5d681779fe1f6a564d215), [`9e32285`](https://github.com/WorkofAditya/SciNET-Link/commit/9e32285fbce8b3adad847da6ec12fbbc9ba2505f): Ensured peer sessions are invalidated when their underlying network disappears.
- [`89a7127`](https://github.com/WorkofAditya/SciNET-Link/commit/89a7127bf7b6d4c10eb66138812858f3f17d2405), [`1b73790`](https://github.com/WorkofAditya/SciNET-Link/commit/1b73790ecb5145fe93825f41fc6e11c549d81185): Cleaned up stale connection attempts and kept active sockets from being dropped just because a discovery lease expired.
- [`e7e48ba`](https://github.com/WorkofAditya/SciNET-Link/commit/e7e48bac796c5404e4696b7a930816f2828f53e2), [`d982424`](https://github.com/WorkofAditya/SciNET-Link/commit/d9824246e171617000a15c160f1b35882e995bcb): Put limits on radio queues and serialized WebSocket writes to avoid unbounded buffering and competing writes.
- [`591aff3`](https://github.com/WorkofAditya/SciNET-Link/commit/591aff37cfb19c8ee67fd85fa36ed06e5d9213b1): Made peer connection-state updates safe to repeat without creating duplicate transitions.

### Removed

- [`19e2277`](https://github.com/WorkofAditya/SciNET-Link/commit/19e22771e8ec852b48898d66bd56b40ea5df73d9): Removed simulated devices from the normal discovery view so it reflects actual peers rather than test entries.
- [`912b90e`](https://github.com/WorkofAditya/SciNET-Link/commit/912b90ed659fee20202fd4240af3dfddaa08a779), [`0bae0fd`](https://github.com/WorkofAditya/SciNET-Link/commit/0bae0fd59801db1a9f8450113ff70c61fe2cba36): Removed demo chat replies and replaced the temporary messaging behaviour with real incoming-message handling.
- [`15b4ded`](https://github.com/WorkofAditya/SciNET-Link/commit/15b4ded837e26c9b1ddc53efa115e6d4c4175109): Archived the earlier web frontend as the project moved to its native Android implementation.
