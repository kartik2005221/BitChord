# December desktop port references

## Home song actions

**PARTIAL**. Home sends song cards to the desktop song menu. The menu already offers **Open album** and **Open artist** when the incoming song provides the corresponding browse IDs. Home currently passes the card's song as-is. Bntagaaa's PR #212 looks up missing IDs for the clicked track when the menu opens, so its actions can also appear for cards that omit those IDs. The fork can reuse its existing verified track-link lookup here. Both repositories carry GPLv3. [Bntagaaa #212](https://github.com/Bntagaaa/BitChord-Desktop-Revived/pull/212) · [Current Home handler](../../desktopApp/src/main/kotlin/com/music/bitchord/desktop/DesktopApp.kt) · [Current menu](../../desktopApp/src/main/kotlin/com/music/bitchord/desktop/DesktopSongMenuUi.kt)

## One-click updater

**PARTIAL**. LoserDenji's v2.0.2 finds the exact release asset and stages its download in the background before offering the install/relaunch action. Our fork already has a guided check, verified download and install handoff for the supported AppImage and Windows formats. Package-manager installs retain their distribution's update route. The remaining UX difference worth considering is a single explicit **Download and install** action for formats we can install safely. It could chain the existing download and install stages while keeping the current cancellation, verification and recovery paths. Background staging would require a user opt-in because packages are large and automatic update requests default off. Their macOS and other packaging targets fall outside our current releases. Both repositories carry GPLv3. [v2.0.2 updater](https://github.com/LoserDenji/Bitchord-Desktop-Revived/blob/v2.0.2/src/update.rs) · [One-click patch](https://github.com/LoserDenji/Bitchord-Desktop-Revived/commit/f1178abf0c95892c7bfa56fbd7975517c599b1a0)

The reference fork's Settings layout is a Part B design reference.

## Monochrome provider risk memo

**HOLD**. The reference implementation tries a Monochrome-compatible API on selected servers and receives music stream URLs. The GPLv3 license covers the fork's client code. It supplies no permission to stream recordings from a third-party relay or use an underlying service's APIs. I found no evidence in the reviewed code that a relay operator has the necessary rights or that upstream services authorize these endpoints. [Provider patch](https://github.com/LoserDenji/Bitchord-Desktop-Revived/commit/4292ec4be5bc390e2a59834511d6b0c30e35f1dc) · [Reference license](https://github.com/LoserDenji/Bitchord-Desktop-Revived/blob/v2.0.2/LICENSE)

A bundled provider could expose maintainers to complaints over unauthorized streaming, redistribution or service terms, and public relay availability can disappear without notice. A user's query, track choice and IP can reach the relay and its delivery hosts. Before reconsidering, require a named operator, documented API and terms, written authority for the distribution and use in question, and a privacy review of requests and logs. A service that can offer documented permission is a safer candidate for a future lossless integration.
