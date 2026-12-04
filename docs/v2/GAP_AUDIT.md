# Gate A1 gap audit

Scope: the released [v1.13.0-beta.1](https://github.com/kartik2005221/BitChord/releases/tag/v1.13.0-beta.1), built from `6193f2ce`. The Fedora screenshot shows the separate About row and two visible pins. The maintainer removed two other pins intentionally.

| Request | Status | Evidence |
| --- | --- | --- |
| Collection menus stay open | Done and in beta.1 | [#24](https://github.com/kartik2005221/BitChord/pull/24) and Fedora retest |
| Exclude albumless tracks from Replay album rankings | Done and in beta.1 | [#25](https://github.com/kartik2005221/BitChord/pull/25) |
| Show live download counts and fix Spotify daylist matching | Done and in beta.1 | [#26](https://github.com/kartik2005221/BitChord/pull/26), [#34](https://github.com/kartik2005221/BitChord/pull/34) and Fedora retest |
| Desktop playlist reorder mode | Done and in beta.1 | [#27](https://github.com/kartik2005221/BitChord/pull/27) |
| Restore Spotify pin action and preserve pins across restart | Done and in beta.1 | [#28](https://github.com/kartik2005221/BitChord/pull/28), [#33](https://github.com/kartik2005221/BitChord/pull/33). Fresh-process test passed. Fedora restart persistence and live Spotify reconnect after credential rotation are awaiting my test. |
| Explain earlier missing YouTube pins | Done and in beta.1 | The saved YouTube account and channel scope controls visibility. A missing or different scope can hide saved pins. The logs cannot establish the exact cause of the earlier incident. The two intentionally removed pins are accounted for. [Fedora retest](FEDORA_RETEST.md) |
| Single sidebar highlight and mouse drag in both sidebar modes | Done and in beta.1 | [#37](https://github.com/kartik2005221/BitChord/pull/37) covers pointer drag and Back/Forward in a real Linux window. Fedora Wayland results are awaiting my test. |
| Thumbs down and quality icon beside the artist | Done and in beta.1 | [#29](https://github.com/kartik2005221/BitChord/pull/29). Fedora retest showed the quality tooltip. |
| Quick Add in both players | Done and in beta.1 | [#30](https://github.com/kartik2005221/BitChord/pull/30). Signed-in YouTube writes are awaiting my test. |
| Playback crash, tooltips and packaged version label | Done and in beta.1 | [#32](https://github.com/kartik2005221/BitChord/pull/32) and [beta.1 workflow](https://github.com/kartik2005221/BitChord/actions/runs/46408103029). Fedora retest covered two source upgrades and 16 minutes of playback. |
| Background privacy switches default off for fresh profiles | Done and in beta.1 | [#35](https://github.com/kartik2005221/BitChord/pull/35), [network behavior](../../DESKTOP.md) and Fedora retest. Existing explicit preferences are preserved. |
| Investigate MPRIS and repeated audio-device logs | Done and in beta.1 | [Fedora retest](FEDORA_RETEST.md). The MPRIS warning disappeared when the installed copy was closed. Physical media keys and output continuity are awaiting my test. |
| Record startup, memory and packaging measurements | Done and in beta.1 | [Fedora retest](FEDORA_RETEST.md) distinguishes container measurements from Fedora timings. |
| Merge the Gate A1 fix PRs, close #36 and publish beta.1 | Done and in beta.1 | [#36](https://github.com/kartik2005221/BitChord/pull/36) closed unmerged. [Release run](https://github.com/kartik2005221/BitChord/actions/runs/46408103029) |
| Fix the v1.12.1 Windows portable ZIP checksum | Done and in beta.1 | The stable checksum manifest was repaired independently of beta.1. A fresh download verified all six packages after a stale cache caused the repair workflow to report failure. [Release checks](RELEASE_CHECKS.md) |
| Verify beta.1 assets, update channel and a fresh-profile AppImage launch | Not done | Independent verification is part of the beta.2 release checklist. [Release checks](RELEASE_CHECKS.md) |
| Fold all About content into the Settings index while preserving search and existing groups | Not done | Fedora beta.1 screenshot shows the separate About row. [#39](https://github.com/kartik2005221/BitChord/pull/39) is unreleased and uses a different layout. Beta.2 will place all About controls at the bottom of the index. |

The following work is scheduled for Part A after the beta.2 cut, per the maintainer’s release order.

| Request | Status | Evidence |
| --- | --- | --- |
| Library search and sleep timer fade | Done but not released | [#41](https://github.com/kartik2005221/BitChord/pull/41), [#40](https://github.com/kartik2005221/BitChord/pull/40). Live signed-in search is awaiting my test. |
| Player settings, liked downloads, Radio, spatial limiter and lazy AutoMix | Not done | Pending integration and verification. AutoMix still needs matched installer measurements. [Upstream port](UPSTREAM_PORT.md) |
| Player artwork, timed and embedded lyrics, karaoke pause/resume and translated lines | Done but not released | [#43](https://github.com/kartik2005221/BitChord/pull/43), [#44](https://github.com/kartik2005221/BitChord/pull/44), [#42](https://github.com/kartik2005221/BitChord/pull/42). Artwork had a Windows CI failure. Provider and packaged rendering checks remain open. |
| Remove Musixmatch and PaxSenix, rename Hide Lyrics Preview, queue offline scrobbles, verify updater digest and size | Not done | Requested after beta.1. Updater integrity already has an implementation and needs a release-asset and tamper audit. |
| Compare Home-feed album and artist actions, review updater differences, record Monochrome risks | Not done | Reference review requested after beta.1. Monochrome implementation is on hold. |
| New casting transport, native AC-4 and OS file associations | Declined | Deferred by agreement at Gate A0. [Upstream port](UPSTREAM_PORT.md) |
| Rewrite the app and start Part B | Declined | The rewrite remains undecided. Part B requires Gate A approval. The docked player design and Settings reference belong there. [Decisions](DECISIONS.md) |

## Follow-up after beta.2

The table above records the beta.1 audit. The current status of those gaps is below.

| Request | Current status | Evidence |
| --- | --- | --- |
| Fold About into the Settings index | Done and in beta.2 | The published AppImage shows the version and update switch on the Settings index. The separate About row is gone. Searches for updater logs, developer and automatic updates find the footer content. [#45](https://github.com/kartik2005221/BitChord/pull/45) · [Settings evidence](https://github.com/kartik2005221/BitChord/pull/54) |
| Verify both betas | Done but not released | The verification report is on master. Checksums, version labels and prerelease flags passed. Both betas failed the stricter fresh-profile check because they tried to resolve YouTube hosts. The unreleased quiet Welcome fix recorded zero IPv4 or IPv6 endpoint attempts in five minutes. Fedora verification is awaiting my test. [Verification record](RELEASE_CHECKS.md) · [Quiet Welcome](https://github.com/kartik2005221/BitChord/pull/56) |
| Player settings, liked downloads, Radio and spatial limiter | Done but not released | The changes are in [#51](https://github.com/kartik2005221/BitChord/pull/51), [#52](https://github.com/kartik2005221/BitChord/pull/52), [#49](https://github.com/kartik2005221/BitChord/pull/49) and [#50](https://github.com/kartik2005221/BitChord/pull/50). Sequential integration and Fedora retest are pending. |
| Lazy AutoMix | Declined | Matched installer tests save about 6.6%. Eager bundling keeps offline first use and avoids adding a model download and its failure modes. [Measurements](UPSTREAM_PORT.md) |
| Remove retired providers, rename the lyrics preview action, queue scrobbles and verify update bytes | Done but not released | [#46](https://github.com/kartik2005221/BitChord/pull/46), [#47](https://github.com/kartik2005221/BitChord/pull/47), [#48](https://github.com/kartik2005221/BitChord/pull/48). The ListenBrainz ambiguity and install limits are recorded in [scrobbles](OFFLINE_SCROBBLES.md) and [update integrity](UPDATE_INTEGRITY.md). |
| Compare Home-feed actions and updaters and document Monochrome risks | Done but not released | [Reference review](DECEMBER_PORT_REFERENCES.md). Home song actions depend on links supplied by the feed. Monochrome implementation remains on hold. |
| Fix the combined launch crash and run a packaged launch check after every merge | Done but not released | The combined AppImage passed the 60-second launch test locally. The permanent launch check is live on master and passed after the startup fix. [#53](https://github.com/kartik2005221/BitChord/pull/53) |
| Now Playing title, sound-server output and Listen Together wake-up | Done but not released | AppImage checks covered title wrapping, output switching without a stream restart, and a local server waking after two failed responses. The laptop devices and live Render server are awaiting my test. [Screenshot intake](SCREENSHOT_INTAKE.md) · [Master packaged check](https://github.com/kartik2005221/BitChord/actions/runs/47377634966) |
