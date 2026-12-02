# Lyrics provider removal

**APPLIES**. The desktop used the shared Musixmatch provider and PaxSenix routes. The hotfix removes them from the shared lookup and from the settings choices. Desktop ignores saved entries for removed providers while keeping the listener's settings for remaining sources. The floating player's lyrics toggle is labeled **Hide Lyrics Preview**.

The fork and upstream both carry GPLv3. The shared provider and Android setting removals are adapted from Kushagra Singh's project, with the desktop preference and preview changes made in this fork. [Upstream shared change](https://github.com/kushagrasinghx/BitChord/commit/17b98ef0dd7ba0524416b5a780130dc4b50178bd) · [Upstream settings change](https://github.com/kushagrasinghx/BitChord/commit/adbb68426c4070e1fc5484696134ded827918f9c)

The removal covers direct requests from BitChord. An independent remaining provider can use its own sources.

Ten focused Linux tests passed, covering old source preferences and the PiP control. The Linux distributable built and opened under Xvfb. Its Lyrics sources screen showed the remaining providers. A socket trace during startup and Settings navigation recorded YouTube DNS attempts and zero direct attempts to the removed providers. This was an isolated guest profile and did not exercise remote lyrics for a live track. [Packaged Settings screenshot](evidence/desktop-lyrics-sources.png)
