# Desktop update integrity

**APPLIES**. The desktop already checks the published byte count and SHA-256 while downloading. It prefers GitHub's per-asset digest, with the same release's SHA256SUMS as a compatibility fallback. The install service now carries the verified published digest forward and checks the staged file length again before preparing the installer. The installer rechecks the file against the same published digest.

The upstream v1.10.1 Android fix rejects an APK when its received size or digest differs from the release values and checks its package identity. The desktop uses platform-specific package and installer checks. No Android updater code was copied. Both repositories carry GPLv3. [Upstream updater hardening](https://github.com/kushagrasinghx/BitChord/commit/4184361ecbd7067ad19836214e3597a43e734c2b)

This detects corrupt, truncated and substituted downloads when the trusted metadata is intact. GitHub's digest and SHA256SUMS are both published through the release account. A compromised repository, release credential, runner or dependency can publish a malicious binary together with a matching hash. A digest also does not prove a package has a publisher signature, runs successfully or contains only intended code.

See [release checks](RELEASE_CHECKS.md) for the audit of the actual release downloads.

The focused Linux run passed 41 updater tests with isolated preferences and state. The tests reject a wrong digest, truncation, missing integrity metadata and a file resized after verification. The latter also asserts that preparation never starts. The helper tests exercise staged-file substitution and preservation of the original installation. [Downloader and installer tests](../../desktopApp/src/test/kotlin/com/music/bitchord/desktop/DesktopUpdateServiceTest.kt) · [Preflight tamper test](../../desktopApp/src/test/kotlin/com/music/bitchord/desktop/DesktopUpdateReliabilityTest.kt)
