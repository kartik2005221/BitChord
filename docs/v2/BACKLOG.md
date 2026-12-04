# Desktop backlog and evidence plan

Pull forward the reusable, read-only track-list preview for Radio because Part A calls for it. Apply it to other surfaces only after the usage audit. Schedule data collection and the dark/light baseline next. Keep Home customization, mood pins and broad menu changes behind the evidence cut line. Review updater gaps and packaging measurements without waiting on the UI redesign. Monochrome stays on hold. The measurements below are acceptance criteria for future work.

## A. Local usage audit

- **Source**. The maintainer's local play history, raw Home responses and real menu actions. Existing plays with no origin stay in an unknown bucket. Keep raw data and reports on the same machine.
- **Method**. Behind a development flag, record the surface, section ID, selected action and timestamps. Discard song names and account identifiers from the audit report. Measure from launch to first audible playback from Quick Picks.
- **Success**. Attribute 100% of newly tracked plays to a listed origin or explicit Unknown. Collect at least 30 ordinary plays and 10 launch-to-play samples. Report counts, percentages, median clicks and median seconds. Each counted Home section must map to a real feed ID.
- **Evidence**. Local event export, raw feed section-ID extract and timestamped script recording. Use the counts to rank menu and Home work.
- **Drop if**. Keep conclusions provisional if fewer than 30 plays are captured or more than 10% of new plays have unknown origin.

## B. Context menus and Home links

- **Source**. The desktop menu call sites, actual button and keyboard paths, audit action counts, Bntagaaa PR #212 and hand-made recordings of Spotify, Apple Music, Tidal, Plexamp and Feishin.
- **Method**. Read the licensed source and PR diff, then inventory each surface and compare its visible actions. Record the equivalent action in each reference app. Exercise context click and keyboard on BitChord with real pointer events.
- **Success**. Every audited menu has matching right-click, ⋯ and keyboard actions. Each promoted menu saves at least one click on a recurring task. Album and artist actions navigate to the correct destination for 10 linked Home songs and give an explicit result on missing metadata.
- **Evidence**. Five screen recordings, the inventory and native UI results. Our current Home song menu can open supplied browse links. [Reference comparison](DECEMBER_PORT_REFERENCES.md)
- **Drop if**. Skip individual menus with no recurring use or no click saving. Keep album and artist entries gated on a verified destination.

## C. Mood pins

- **Source**. The mood IDs and track endpoints in real Home responses, local audit usage and the existing ordered pin store.
- **Method**. Reuse a stable mood ID and a mood icon in the Pinned section. Open the shared preview. Verify restart and order with real shell clicks.
- **Success**. For two mood pins and one playlist pin, the order and the correct preview survive 10 of 10 restarts. Opening a mood uses at least one fewer click than the audited current route.
- **Evidence**. Native pointer fixture output, saved pin-order export and provider-response IDs.
- **Drop if**. Defer if IDs change between launches or moods account for under 5% of audited plays.

## D. Customize Home

- **Source**. Distinct section IDs from real feed responses, local play-origin shares and saved preferences from existing releases.
- **Method**. Preserve provider order for unpinned sections. Offer one place to restore hidden sections. Persist one pinned section and migrate older preferences using representative copies.
- **Success**. The chosen section comes first in 20 of 20 scripted launches. Pinning a second clears the first. All available sections are restorable, and all old preference fixtures load without loss.
- **Evidence**. Native screenshots and structured ordering results plus migration test output.
- **Drop if**. Defer if real feeds lack stable IDs for the frequently used sections. Leave the default order until the local audit supports a change.

## E. Preview before play

- **Source**. Raw track IDs from Radio shelves and provider playlists. Add representative moods, mixes, stations and Top Picks responses when the audit calls for them.
- **Method**. Resolve one track snapshot for the preview and pass that snapshot to Play, Shuffle and Save as playlist. Let the explicit hover Play button go directly to playback. Label bounded previews for endless stations.
- **Success**. For at least 10 fixtures across supported types, ordered ID hashes match Preview, Play and Save. Shuffle matches the same ID multiset, including duplicates. Every station fixture with continuation states that it shows the first tracks.
- **Evidence**. API response fixture and native window traces paired with queue and saved playlist ID hashes.
- **Drop if**. Remove preview from a type if it cannot reliably resolve the IDs it would play. Keep the Radio implementation limited to supported results.

## F. Dark and light behavior

- **Source**. Real dark and light screens on the same desktop, 144 Hz scroll traces, JFR recordings and recomposition metrics.
- **Method**. Use identical data, viewport, scroll inputs and renderer in three runs per theme. Record median and 95th-percentile frame time against 6.9 ms. Pixel-sample main surfaces and text colors and calculate WCAG contrast.
- **Success**. Produce six traces and a 30-second paired recording. Flag a reproducible dark-mode cost if its median or 95th percentile is more than 10% slower. Measure at least five text/surface pairs against 4.5:1 for normal text.
- **Evidence**. JFR, frame-time table, pixel samples, contrast calculation and the recording. Keep the visual distinction between navy chrome and black content testable with samples.
- **Drop if**. Drop the theme-specific performance hypothesis if dark and light differ by no more than 10% across matched runs. Carry any confirmed contrast issue into design.

## G. Updater comparison

- **Source**. Our info and install flow after #48, the LoserDenji v2.0.2 actual updater diff and its license.
- **Method**. Walk both update paths, count actions after a user-initiated check, and trace consent and verification. Test with an official package and altered copies.
- **Success**. Specify at most one interaction gap to pull forward. Keep startup checks opt-in. Every one of at least three altered packages must be rejected before execution.
- **Evidence**. [Diff review](DECEMBER_PORT_REFERENCES.md) · [integrity tests](UPDATE_INTEGRITY.md). The current review found an explicit consent flow plus a separate install step. The fork chains those steps.
- **Drop if**. Keep the existing flow if the shorter path obscures consent, recovery or package verification.

## H. Monochrome

- **Source**. The fork's provider integration and license, the provider's own published terms and upstream service terms for access and redistribution.
- **Method**. Read the actual code and terms. Record the relevant permissions and gaps with short quotations, avoiding implementation work.
- **Success**. One page covering the provider, upstream access, copyright and redistribution, with a dated primary link for each available policy and an explicit record of any missing policy.
- **Evidence**. [Initial risk review](DECEMBER_PORT_REFERENCES.md). Written permission and terms matter independently of the fork's code license.
- **Drop if**. Keep on hold while upstream access or distribution permission is missing.

## I. Packaging measurements

- **Source**. Real Fedora GNOME launches, released package files, archive entries, OS memory readings and launch timing markers.
- **Method**. Record five cold launches and Home-ready times in a normal session. Sample idle RSS and proportional memory after 60 seconds. Compare unpacked and compressed asset sizes. Prototype icon subsetting in the packaging milestone and inventory required glyphs.
- **Success**. Report five start samples with median and range, idle memory in MiB and each package's bytes. Check the maintainer's observed roughly two-second launch. Require at least 20 MiB of icon savings and zero missing glyphs in the smoke checklist before adopting the subset.
- **Evidence**. Fedora window recordings, process memory readings, installer manifests and archive measurements. [Prior baseline](FEDORA_RETEST.md)
- **Drop if**. Drop the icon subset if a used glyph is missing or it saves under 20 MiB. Keep offline Xvfb timings as a distinct test environment.
