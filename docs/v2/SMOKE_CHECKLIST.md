# Desktop smoke checklist · Gates A0 and A1

Use master `926489c1` for the initial baseline and repeat the affected cases on each merge commit. Record the exact revision, package, date, tester, display scale, audio device and test profile. The target workstation is Fedora 44, GNOME/Wayland, 1920 × 1080 at 144 Hz. Keep results from a Linux X11 fixture distinct from native Wayland and real-device observations.

## Preparation

- Use the same tracks and configuration on both runs. Use disposable playlists, a clean profile, and a second existing test profile to exercise persistence. Keep screenshots and logs free of tokens, cookies and personal listening history.
- For a source build, use JDK 21 and the [desktop build instructions](../../DESKTOP.md). For an installed build, record its format and version. Prepare working audio, a tagged folder, an inaccessible folder, a writable Downloads location and a deliberately unwritable test destination.
- For integration coverage, use test YouTube Music and Spotify playlists, a Last.fm account, a running signed-in Discord desktop client and two Listen Together clients. Record whether the configured addon, custom module, seeded module, GNOME tray host and physical media keys are available.
- Mark each observation PASS, FAIL, BLOCKED or N/A. For failures, record the expected and observed behavior and reproduction steps. For blocked or inapplicable cases, record the missing service, hardware or platform behavior.

## Sources and quality

Desktop catalogue search uses YouTube Music. Stream resolution can race providers and upgrade during playback. For each trial, record the requested quality, actual source, codec/bitrate and whether the source changed after playback started.

| Selected quality | Eligible providers for catalogue fallback |
| --- | --- |
| Low / Medium | YouTube Music |
| High | JioSaavn and YouTube Music |
| Lossless | Enabled user addons, custom/seeded modules, JioSaavn and YouTube Music |

- [ ] For each configured source, search a known recording, select a permitted quality, play, download and verify the resulting file offline. Record fallback separately if the intended source could not serve it.
- [ ] Enable multiple sources and remove a match or make one unavailable. Verify that the fallback is the same recording. With a playback-only addon, verify the download uses an eligible source or reports failure.
- [ ] Test each quality and restart to verify persistence. Check the actual codec before recording a lossless result. Verify the HQ lookup indicator and settled quality indicator against the expanded player.

## Playback, queue, downloads and files

- [ ] Play, pause, resume, seek, skip, change volume and let a song finish. Observe audible output, track identity, artwork and playhead. Exercise repeat and shuffle.
- [ ] Add distinct tracks and a duplicate to the queue, reorder, remove, advance and clear. Check visible and audible order and saved queue behavior.
- [ ] Quit mid-track with paused restoration enabled. Relaunch and check the personal track, queue and position before pressing Play. Disable restore, enable it again, and verify retained session data. A temporary party session should not become the restored personal queue.
- [ ] Use Like and More in the mini player. Check the full player and the corresponding song menu for the same track and rating.
- [ ] Download a track and a playlist. Check progress, completion, playable offline files and retry after network or write failure. Cancel one queued and one active transfer and inspect the completion state.
- [ ] In a fresh profile, confirm automatic liked downloads are off. Before enabling, check the first-fill count, size estimate, treatment of missing size data, and free space. Exercise a low cap, low disk, retry, overlapping manual/playlist claims, and a switched account. Disable or unlike during an active run and check that completed downloads are retained.
- [ ] Scan and play tagged local audio. Verify per-file embedded covers, folder fallback, restart persistence and recovery after folder access is restored. Cancel folder selection and check the previous library.

## Accounts and desktop integration

- [ ] Connect Spotify, open Liked Songs and a playlist, and play a matched item. Verify sign-out, canceled login and session recovery. Use two disposable accounts for owner-bound state. Record the audio source independently of Spotify catalogue identity.
- [ ] Play long enough to scrobble once to Last.fm. Verify it appears on the service. Disable the integration and exercise denied/expired authorization.
- [ ] With Discord running, inspect activity through track change, pause and resume. Disable presence and check that activity clears. Quit and restart the client to exercise IPC recovery.
- [ ] Host and join Listen Together from separate clients. Check track, play/pause, seek, skip, leave and rejoin. Exercise an invalid invite and loss of the host/service.
- [ ] Use GNOME MPRIS controls (or `playerctl`) and physical media keys for transport. Check audio and metadata. With a supported tray host, hide, restore and quit the app. Record which GNOME tray extension or host was used.
- [ ] Check for an update, inspect its notes, cancel and resume using the app. Exercise RPM installer handoff/cancel on disposable Fedora. On a disposable AppImage test an actual controlled upgrade, relaunch and retention of data. Check recovery from an unavailable network or unwritable staging path.

## Sidebar, settings and sorting

- [ ] Test Back and Refresh in both sidebar sizes with Queue or Now Playing open. Verify Home retains cards while refreshing, Library reloads and unsupported actions show their expected state.
- [ ] Open nested Settings, change a reversible setting, go back and relaunch. Check persistence, focus and access to the visible navigation controls as the window is resized.
- [ ] Pin, rename, open and unpin local and account playlists. Verify titles and identities after restart. Switch accounts and check visibility. Record same-account Spotify credential rotation against the [known limitation](KNOWN_ISSUES.md).
- [ ] In Downloads → Playlists use distinct names and dates. Exercise A–Z, Z–A and Added in both grid and list. Open an item and go back. Repeat in any collections that share the modified sort path.

## Automated checks and run record

The Linux CI job enables native PiP checks. With JDK 21, X11 dependencies and the project wrapper, run the desktop and shared suites and packaged regression.

```sh
BITCHORD_PIP_NATIVE_TEST=1 xvfb-run -a ./gradlew :shared:jvmTest :sharedUi:jvmTest :desktopApp:test "-Pbitchord.version=test-visua"
./gradlew :desktopApp:createDistributable "-Pbitchord.version=test-visua"
bash desktopApp/packaging/tests/linux-automix-check.sh
```

Gate A1 requires successful Linux and Windows desktop checks, including `:shared:jvmTest` and `:sharedUi:jvmTest` in both jobs. Android, TV, Wear and web CI are outside the A1 merge criteria. Record the exact command, exit code, test report and any platform gaps. [CI definition](../../.github/workflows/check.yml)

The final Part A comparison kept both AutoMix weights bundled. Keep the native inference smoke above for Linux and the corresponding Windows check. The measured package sizes and format limits are in the [AutoMix decision](UPSTREAM_PORT.md#automix-footprint-and-distribution).

| Record per baseline or rerun | Details |
| --- | --- |
| Revision and environment | Commit, PR, package, OS/session, resolution/scale, output device, date and tester |
| Fixtures and scope | Test track IDs or sanitized descriptions, sources, profile, affected cases |
| Results | Status per case, observation and evidence link, difference from baseline, and reason for each gap |
| Automation | Exact commands and results, JUnit output and package checks |

## A0 execution record

| Run on the PR #13 baseline | Result | Evidence and limit |
| --- | --- | --- |
| Fresh Linux JVM build with JDK 21, Xvfb and native PiP checks enabled | PASS | Gradle ran `:desktopApp:test` (775 tests), `:shared:jvmTest` (78) and `:sharedUi:jvmTest` (42). JUnit XML reported zero skipped, errors or failures. `:desktopApp:createDistributable` completed in the same invocation. |
| Packaged Linux AutoMix regression | PASS | The shipped analyzer loaded through JNI. The existing 120 BPM fixture, downbeat ordering and PCM resampling checks passed (reported 120.003 BPM). This exercises the existing bundled-weights implementation. |
| Replay on Linux X11 using a synthetic history | FAIL | The fresh distributable showed a blocking duplicate album-key error dialog for All time and This year. See [fixture and exception](KNOWN_ISSUES.md). This case is missing from the green baseline suite. |
| Signed-in integrations, two-client party, Fedora/GNOME/Wayland, hardware outputs and other manual scenarios | UNTESTED at A0 | Run the relevant subset against comparable profiles before and after the first affected feature. |
| Windows and Android | No new A0 execution | This branch contains documentation. The earlier [PR #13 checks](https://github.com/kartik2005221/BitChord/pull/13/checks) describe that merge. The A1 desktop checks need a fresh run for each feature PR. |

## Gate A1 packaged Linux observations

These feature-branch runs used the actual Linux launcher, a 1280 × 800 Xvfb display and isolated preferences.

| Build and fixture | Observation |
| --- | --- |
| Replay, `72a49ee8`. Two albums with the same title and different artists and IDs. | Both rows rendered under All time and This year. The baseline had raised a duplicate-key error in both periods. [All time](evidence/replay-fixed-all-time.png) · [This year](evidence/replay-fixed-this-year.png) |
| Queue, `ec1534cf`. Four history entries, one current and 18 upcoming. Two history entries shared a video ID. | The sidebar and expanded queue opened at Upcoming. Replaying the second duplicate selected that occurrence. Next selected the original first upcoming song. Saved queue order agreed with the display. The runner had no supported audio output. [Upcoming](evidence/queue-sidebar-upcoming.png) · [History](evidence/queue-expanded-history.png) · [Selected occurrence](evidence/queue-replayed-occurrence.png) · [Next song](evidence/queue-next-song.png) |
| Local playlist editing, `84b91646`. Signed out with a pinned local import containing two occurrences of one song. | Removing the second occurrence preserved the first. The change survived reopening the packaged app. [Confirmation](evidence/playlist-remove-confirm.png) · [After removal](evidence/playlist-after-removal.png) |
| Long playlist edits, packaged classes at `84b91646`. A synthetic 501-entry playlist across six pages repeated a song at the page boundary. | The harness retained both occurrence IDs, moved the last occurrence to the first position, and rejected a save after an external reorder. The harness used fixture responses. Live YouTube ownership, writes and retries still need a disposable account playlist. |

## Replay album metadata retest

Seeded 141 plays across two tracks without album metadata and three plays across two real albums with the same title and separate IDs. The older AppImage showed Unknown Album at the top. In the rebuilt AppImage on Xvfb, All time and This year showed both real albums separately and the Top album card showed their title. This month contained only the albumless tracks. Replay omitted the Top album card and chart, showed zero albums, and still counted all 141 plays.

## Maintainer test order on Fedora

1. Open Library → Replay → Top albums under This year and All time. If two releases have the same title, check that both artists and their listening totals are visible.
2. Use a disposable owned playlist containing a duplicate. Choose a displayed sort, search for the track, start the second occurrence, and check Next. Reorder across a page boundary, reopen, and verify the new order in YouTube Music. Repeat after making an external edit with the reorder dialog open. Saving the stale order should ask you to reopen.
3. Open the sidebar queue and the expanded queue. Replay one of two duplicate history entries and press Next. Confirm the original upcoming song and listen for the transition.
4. Rename an imported local copy, remove one occurrence and reopen it. Confirm the pin and downloaded files. Use the same disposable copy to exercise delete. Check that the local copy's source playlist is still available on the service.
5. Search in Add to playlists, select two disposable destinations and add a short album. Verify their contents on the service. Open a tagged local two-disc album and check disc order and tracks 2 and 10.
6. With a verified Spotify login, pin a playlist, reconnect to the same account, and restart offline. Check that the pin remains available. Switch to a second test account and check that the first account's Liked Songs stays private.
7. Play a track with an accented title and another with a CJK title and credited romanization. Check artist, version and duration when the source changes. Compare a studio recording with a live version.

## Part A Fedora review

Use the `1.13.0-part-a-review` AppImage and record the digest before launching. Keep the original author's servers blocked. Run these checks on GNOME/Wayland with your own local data. In the report, omit account names, server credentials and private track history.

1. With a fresh profile, leave Welcome untouched for five minutes. Check that it sends no network requests. Select **Skip For Now** and check that Home now loads YouTube Music. Repeat an ordinary launch with your existing profile and time from starting the process to Home ready.
2. Open an account playlist from its pin, then from Library or Downloads. Check that only the entry you used is highlighted and Back and Forward restore the right highlight. Drag a pin in the expanded sidebar and collapsed rail, then restart and check the order.
3. Search the catalogue, then switch to Library. Check results for a known saved song or album. Use keyboard and mouse to open the song actions, and check that returning to the result restores focus.
4. Play a long-titled track. On Now Playing, check that the opening words stay visible after eight seconds. Toggle total duration, Hide Lyrics Preview and Spotify Canvas. Open the full lyrics view with the preview hidden. Try time-synced and translated lyrics, embedded local lyrics and a file with embedded cover art.
5. Set a short sleep timer and keep playback running through the end. Check that the audio fades without moving the volume slider. Cancel or replace a timer during its fade and check that volume returns. Try the spatial limiter on a loud track and check for clipping or dropouts.
6. While playing on the laptop speakers, save `pactl list sinks`, `wpctl status` and a screenshot of the app's Audio output list. Look for System default and Speakers. Switch between them, then connect and disconnect another device. Compare the track log for stream restarts and confirm the audible route.
7. Open Listen Together with the configured Render server asleep. Check that the dialog shows progress and becomes online without a click on **Test**. Confirm the visible nickname before starting a test party. Close during a retry and check that requests stop. Use **Test** to restart the check.
8. With a disposable signed-in profile, enable liked-song downloads with a small cap. Check the first-fill estimate, pause at the cap and retry after an offline failure. Open Radio and verify Play, Shuffle and Save as playlist from the same preview. Confirm that an action from a previous account cannot change the new account's playback or library.
9. With test Last.fm and ListenBrainz accounts, finish a track offline and reconnect. Confirm delivery in each account. Record an ambiguous lost-response outcome separately if you can reproduce one. Keep the updater checks opt-in and use a disposable package for an install test.

Record physical output and provider results separately from the packaged Linux CI runs. [Part A run record](PART_A_RESUME.md) · [Evidence from the packaged candidate](evidence/part-a-review)

### Combined AppImage observations

- The signed-out AppImage found all five Settings rows for total duration, lyrics preview, Spotify Canvas, liked-song downloads and sleep fade. Clicking the total duration and lyrics preview switches changed Now Playing from remaining time and a preview strip to total duration without the strip. The full lyrics view still opened. [Default](evidence/part-a-review/player-default.png) · [Settings applied](evidence/part-a-review/player-options-active.png) · [Full lyrics view](evidence/part-a-review/lyrics-panel.png)
- Local Music indexed a synthetic FLAC containing original image metadata and four timestamped lyric lines. Its image appeared in the library and the player. The active line advanced from the first to the second while the track played. [Local Music cover](evidence/part-a-review/embedded-cover-library.png) · [Timed lyrics](evidence/part-a-review/embedded-lyrics-advanced.png)
- Ctrl+K opened Quick Search from the signed-out Search page, keyboard input reached the query field, and Escape returned to Search. The account-scoped Library path needs a live signed-in test. [Quick Search](evidence/part-a-review/quick-search-typed.png) · [Search restored](evidence/part-a-review/search-restored.png)
- The packaged candidate made zero IPv4 or IPv6 endpoint attempts during five untouched minutes at Welcome. Clicking Skip For Now rendered Home and started the YouTube requests. The test runner could not resolve YouTube. [Welcome](evidence/part-a-review/welcome.png) · [Home](evidence/part-a-review/home-after-skip.png) · [Trace result](evidence/part-a-review/welcome-network.txt)
- The AppImage custom sleep timer paused a synthetic track after 300.1 seconds. Five-second PCM peak samples held at 848, then dropped through 791, 650, 509, 366, 226 and 82 before MPRIS reported Paused. The test used the clocked output fixture. [Five-minute timer](evidence/part-a-review/sleep-five-minutes.png) · [Paused](evidence/part-a-review/sleep-paused.png) · [PCM results](evidence/part-a-review/sleep-result.txt)
- A 30,000-peak stereo test tone measured 29,999 at the clocked output with spatial audio off. With spatial audio on, the output reached the limiter ceiling of 32,275 without reaching the 16-bit full-scale limit. Physical headphone and speaker listening remains part of the Fedora test. [PCM results](evidence/part-a-review/spatial-limiter.txt)
- With the timestamped FLAC playing in the AppImage, an MPRIS pause froze the lyrics. The same area produced byte-identical captures four seconds apart. After MPRIS Play, the next lyric line appeared. [Paused](evidence/part-a-review/lyrics-paused.png) · [Resumed](evidence/part-a-review/lyrics-resumed.png) · [Capture hashes](evidence/part-a-review/lyrics-pause-hashes.txt)
- Radio opened from the sidebar in the signed-out AppImage and explained that mixes need a YouTube Music sign-in. The UI regression test confirms that the preview passes the same track snapshot to the playlist and shuffle actions. Live personalized mixes remain a signed-in Fedora check. [Radio screen](evidence/part-a-review/radio-signed-out.png) · [Radio PR and tests](https://github.com/kartik2005221/BitChord/pull/49)
