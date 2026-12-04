# v1.13.0 desktop prerelease checks

## Stable checksum investigation

The latest stable release is **v1.12.1**. As observed on November 29, GitHub's digest and a fresh 338,608,530-byte download of `BitChord-1.12.1-windows-x64-portable.zip` both gave:

```text
dfa98665c74eea84de9ff7dd02f129382b8886e63065fa25f69980559682d5c6
```

The manifest before the repair listed `7f6ccba05dacbc7dc4ea6e0cc2704f725646a0afcba9dc67f3c174e3822cf5a2` for that ZIP. Its own digest matched GitHub's asset metadata, and its other five package lines agreed with their GitHub digests. GitHub shows the ZIP was uploaded on November 20 and the manifest and other five assets were uploaded November 25. The November 20 workflow verified and uploaded the ZIP at the timestamp on its current asset record. The November 25 workflow regenerated and uploaded the manifest and five packages while attempting to replace the same tagged release. Its Publish step failed before a replacement ZIP was uploaded. The uploader logs and release metadata account for the mixed asset set. The current ZIP's launcher has no embedded Authenticode certificate. The shell did not execute the downloaded package. [Stable release](https://github.com/kartik2005221/BitChord/releases/tag/v1.12.1) · [Stable metadata](https://api.github.com/repos/kartik2005221/BitChord/releases/latest) · [Original release run](https://github.com/kartik2005221/BitChord/actions/runs/44737955179/job/136304915631) · [Later publish run](https://github.com/kartik2005221/BitChord/actions/runs/45659158024/job/139372425693)

The current updater uses a GitHub-provided package digest first and falls back to `SHA256SUMS` when the digest is absent. It fails on a hash or size mismatch. The audit preserves the existing tag and package assets. A replacement manifest must be calculated from all six current package downloads and verified against the GitHub release metadata before upload. [Updater verification](../../desktopApp/src/main/kotlin/com/music/bitchord/desktop/DesktopUpdateDownloader.kt)

## Stable checksum repair

PASS — The November 29 repair changed only the v1.12.1 checksum manifest. All six published packages passed `sha256sum -c` against a freshly fetched manifest, and their GitHub asset IDs were unchanged. The ZIP now lists `dfa98665c74eea84de9ff7dd02f129382b8886e63065fa25f69980559682d5c6`. The immediate workflow re-download returned the previous manifest from the CDN, so the workflow reported failure after the upload. An independent cache-busted verification passed, and v1.12.1 stayed Latest. [Repair run](https://github.com/kartik2005221/BitChord/actions/runs/46283097521)

## Published beta 1

The Release workflow passed for `v1.13.0-beta.1` at master commit `6193f2ce`. Its first-parent history includes PRs #24–30, #32–35 and the sidebar PR #37. The temporary Fedora retest PR #36 is closed without merge. [Fedora retest PR](https://github.com/kartik2005221/BitChord/pull/36) · [Workflow run](https://github.com/kartik2005221/BitChord/actions/runs/46408103029) · [Published release](https://github.com/kartik2005221/BitChord/releases/tag/v1.13.0-beta.1)

- (a) PASS — The AppImage, DEB, RPM, Windows setup, MSI, portable ZIP and SHA256SUMS are present. GitHub also shows both generated source archives.
- (b) PASS — The six GitHub package digests match SHA256SUMS, and all six downloaded packages passed `sha256sum -c`. The downloaded manifest matches its GitHub digest.
- (c) PASS — GitHub shows the published beta as a prerelease. The Latest link still resolves to `v1.12.1`.
- (d) FAIL — The published AppImage opened, About displayed `1.13.0-beta.1`, and no update prompt appeared. Untouched-profile startup made DNS requests for `www.youtube.com` and `music.youtube.com`. The trace showed no GitHub updater or BitChord service requests.

With automatic updates enabled explicitly, no prompt appeared after 35 seconds. The updater reported a DNS failure, which prevented verifying a successful live in-app GitHub response. YouTube DNS also failed.

## Published beta 2

The Release workflow published `v1.13.0-beta.2` from master commit `a411421d`. This is the Settings consolidation and gap audit. The later Part A ports are outside that tag. [Release run](https://github.com/kartik2005221/BitChord/actions/runs/47108135557) · [Published release](https://github.com/kartik2005221/BitChord/releases/tag/v1.13.0-beta.2)

- (a) PASS. The Linux AppImage, DEB and RPM, Windows setup, MSI and portable ZIP, and SHA256SUMS are present. GitHub also provides both source archives.
- (b) PASS. All six downloaded packages match SHA256SUMS and GitHub's asset digests. SHA256SUMS itself matches its GitHub digest.
- (c) PASS. GitHub marks beta.2 as a published prerelease. The Latest URL still resolves to v1.12.1.
- (d) FAIL. The published AppImage opened, displayed `1.13.0-beta.2` in Settings and offered no update prompt. Untouched-profile startup made DNS requests for `www.youtube.com` and `music.youtube.com`. The trace showed no GitHub updater or BitChord service requests.

With updates off, the real Settings index showed the version and the automatic-update switch. Settings search found Open updater logs, the Developer link and Automatically check for updates. The index had no About row. [Settings index](evidence/beta2-settings-index.png) · [Developer search](evidence/beta2-settings-developer-search.png)

## Fresh-profile network evidence

Each published AppImage ran under Xvfb and `strace -f -t -s 256 -e trace=network` with empty home, Java preferences and XDG directories. No input or test preferences were sent to the app during tracing. Both runs attempted to resolve `www.youtube.com` for the visitor ID and `music.youtube.com` for Home, Explore and New releases. The environment could not resolve those hosts, so the captures demonstrate DNS traffic and attempted YouTube work. The app logs showed no update checks, presence pings or Listen Together health checks.
