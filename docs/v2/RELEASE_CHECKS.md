# v1.13.0-beta.1 release checks

## Stable checksum investigation

The latest stable release is **v1.12.1**. As observed on November 29, GitHub's digest and a fresh 338,608,530-byte download of `BitChord-1.12.1-windows-x64-portable.zip` both gave:

```text
dfa98665c74eea84de9ff7dd02f129382b8886e63065fa25f69980559682d5c6
```

The stable release's `SHA256SUMS` instead lists `7f6ccba05dacbc7dc4ea6e0cc2704f725646a0afcba9dc67f3c174e3822cf5a2` for that ZIP. Its own digest matches GitHub's asset metadata, and its other five package lines agree with their GitHub digests. GitHub shows the ZIP was uploaded on November 20 and the manifest and other five assets were uploaded November 25. The November 20 workflow verified and uploaded the ZIP at the timestamp on its current asset record. The November 25 workflow regenerated and uploaded the manifest and five packages while attempting to replace the same tagged release. Its Publish step failed before a replacement ZIP was uploaded. The uploader logs and release metadata account for the mixed asset set. The current ZIP's launcher has no embedded Authenticode certificate. The shell did not execute the downloaded package. [Stable release](https://github.com/kartik2005221/BitChord/releases/tag/v1.12.1) · [Stable metadata](https://api.github.com/repos/kartik2005221/BitChord/releases/latest) · [Original release run](https://github.com/kartik2005221/BitChord/actions/runs/44737955179/job/136304915631) · [Later publish run](https://github.com/kartik2005221/BitChord/actions/runs/45659158024/job/139372425693)

The current updater uses a GitHub-provided package digest first and falls back to `SHA256SUMS` when the digest is absent. It fails on a hash or size mismatch. The audit preserves the existing tag and package assets. A replacement manifest must be calculated from all six current package downloads and verified against the GitHub release metadata before upload. [Updater verification](desktopApp/src/main/kotlin/com/music/bitchord/desktop/DesktopUpdateDownloader.kt)

## Beta gate

- [ ] Merge #24–30 into `master` after the desktop Windows and Linux checks pass for each current merge result. The umbrella #31 contains these changes as prerequisites for #32.
- [ ] Bring #32 to `master` once its prerequisites are present. Then bring #33–35 forward from the tooltip fix, recheck the desktop jobs as each merge result changes, and include the sidebar fixes after their checks pass.
- [ ] Close the temporary Fedora retest PR #36. The release build comes from the merged feature branches.
- [ ] Verify the final `master` revision and release notes, and confirm the beta tag and release are new.
- [ ] Run the Release workflow by tagging that exact revision `v1.13.0-beta.1`. Confirm version validation, Windows and Linux builds, and Publish all pass.
- [ ] Confirm the published tag resolves to the verified commit and GitHub marks it as a prerelease. Confirm GitHub still reports `v1.12.1` as latest stable.
- [ ] Download the newly published manifest and all six beta packages. Verify each filename, byte length and SHA-256 against the downloaded manifest and GitHub's asset digests. Record the workflow run, tag commit, release URL and results.

The release workflow validates version inputs before any build, restricts write permission to publishing, checks all six packages in one workflow run, and refuses to replace an existing release. A branch dispatch stages a draft. Publishing from a hyphenated tag marks the release as a prerelease and excludes it from latest stable. [Release workflow](.github/workflows/release.yml)

## Stable checksum repair

PASS — The November 29 repair changed only the v1.12.1 checksum manifest. All six published packages passed `sha256sum -c` against a freshly fetched manifest, and their GitHub asset IDs were unchanged. The ZIP now lists `dfa98665c74eea84de9ff7dd02f129382b8886e63065fa25f69980559682d5c6`. The immediate workflow re-download returned the previous manifest from the CDN, so the workflow reported failure after the upload. An independent cache-busted verification passed, and v1.12.1 stayed Latest. [Repair run](https://github.com/kartik2005221/BitChord/actions/runs/46283097521)
