# BitChord Desktop

BitChord now has a Kotlin Multiplatform shared module and a Compose Multiplatform
desktop application for Linux and Windows. Desktop uses the JVM target, which is
the supported Compose Multiplatform desktop model; macOS is intentionally not a
configured target.

The desktop target uses Java 21. Run it on Linux with the JDK and native
libraries available in the shell:

On NixOS:
```bash
nix-shell -p jdk21 libglvnd glib gtk3 pango atk cairo cmake gdk-pixbuf libXtst libXxf86vm alsa-lib ffmpeg_6 --run '\
  export LD_LIBRARY_PATH="$(nix eval --raw nixpkgs#libglvnd.outPath)/lib:$(nix eval --raw nixpkgs#glib.out)/lib:$(nix eval --raw nixpkgs#gtk3.outPath)/lib:$(nix eval --raw nixpkgs#pango.out)/lib:$(nix eval --raw nixpkgs#atk.outPath)/lib:$(nix eval --raw nixpkgs#cairo.outPath)/lib:$(nix eval --raw nixpkgs#gdk-pixbuf.outPath)/lib:$(nix eval --raw nixpkgs#libXtst.outPath)/lib:$(nix eval --raw nixpkgs#libXxf86vm.outPath)/lib:$(nix eval --raw nixpkgs#alsa-lib.outPath)/lib:$(nix eval --raw nixpkgs#ffmpeg_6.lib)/lib:$HOME/.openjfx/cache/21.0.6+3/amd64:/run/opengl-driver/lib${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"; \
  bash ./gradlew :desktopApp:run
'
```

On Windows, use a Java 21 shell or install and select a Java 21 JDK before
running `gradlew.bat :desktopApp:run`.

## Installing a release

Every download on the [releases page](https://github.com/kartik2005221/BitChord/releases) carries its own Java
runtime, the FFmpeg and ONNX natives, the Automix analyser and its models.
Nothing else has to be installed first — no JDK, no codec pack.

| Platform | Download | Notes |
|---|---|---|
| Linux | `BitChord-<version>-linux-x86_64.AppImage` | `chmod +x` it and run. No install, works on any distribution. |
| Linux | `BitChord-<version>-linux-amd64.deb` | `sudo apt install ./BitChord-*.deb` on Debian, Ubuntu and derivatives. |
| Linux | `BitChord-<version>-linux-x86_64.rpm` | `sudo dnf install ./BitChord-*.rpm` on Fedora, RHEL and openSUSE. |
| Windows | `BitChord-<version>-windows-x64-setup.exe` | The ordinary installer. Installs for the current user, so it never asks for an administrator. |
| Windows | `BitChord-<version>-windows-x64.msi` | The same thing for anyone who deploys by MSI. |
| Windows | `BitChord-<version>-windows-x64-portable.zip` | Unzip anywhere and run `BitChord.exe`. Writes nothing outside the folder. |

The Linux packages are built on Ubuntu 22.04 against its glibc, so they install
on that release and anything newer.

**Linux system libraries.** The packages carry their own Java runtime and codecs
but not the desktop's own graphics stack, and jpackage cannot derive that list —
so the deb and rpm declare only `xdg-utils`. Any machine running a desktop
session already has what is needed (GTK 3, X11 or XWayland, GL, ALSA); a minimal
or headless install does not, and will fail at startup rather than at install
time.

**Windows and the Visual C++ runtime.** The Automix analyser is linked against a
static C runtime, so on almost every machine there is nothing to install. If
BitChord starts but Automix never analyses anything, install the
[Microsoft Visual C++ 2015–2022 Redistributable (x64)](https://aka.ms/vs/17/release/vc_redist.x64.exe)
and restart it — that is the one dependency the bundled runtime cannot carry
itself, because Windows expects it to be a system component.

## Building the packages yourself

jpackage builds a package by driving the target platform's own tooling, so each
one has to be built on the platform it is for. This is what CI does; see
[`.github/workflows/release.yml`](.github/workflows/release.yml).

On Linux — `rpm`, `fakeroot` and `binutils` must be installed for the packages,
and `file` for the AppImage:

```bash
bash ./gradlew :desktopApp:packageDeb
bash ./gradlew :desktopApp:packageRpm

# The AppImage is wrapped around the app image jpackage produces.
bash ./gradlew :desktopApp:createDistributable
desktopApp/packaging/appimage.sh \
  desktopApp/build/compose/binaries/main/app/BitChord \
  dist/BitChord-linux-x86_64.AppImage
```

On Windows — [WiX Toolset 3](https://github.com/wixtoolset/wix3/releases) must
be on `PATH`, which is what jpackage builds both the `.exe` and the `.msi` with:

```bat
gradlew.bat :desktopApp:packageExe
gradlew.bat :desktopApp:packageMsi

REM The portable build is the app image, zipped.
gradlew.bat :desktopApp:createDistributable
```

Pass `-Pbitchord.version=1.2.3` to stamp a version other than the one in
`desktopApp/build.gradle.kts`; a release build takes it from the tag.

## Optional background requests

Desktop starts with background presence and update checks off on a fresh profile. The Listen Together health check runs only in its open dialog. Existing saved choices for automatic update checks still apply.

| Setting | Request when enabled |
| --- | --- |
| Settings → Account & integrations → Share open-app count | An HTTPS `POST` to `https://api.bitchord.kushagrasingh.in/api/presence` sends `id` (a random ID saved for this installation), `platform` (`pc`), and `open` (window visibility). The visible window counts even when minimized. When the window is hidden to the tray or the app quits, it sends a close message if reporting is still enabled. The default interval is five minutes. The server can adjust the interval to between one and sixty minutes, with a small timing variation. Account and listening data are absent from this request. Switching off cancels an active request and sends no close message. The old count expires on the server. |
| Listen Together → Test | Opening the dialog or pressing Test sends an HTTP(S) `GET /healthz` to the saved custom server or the built-in address for this build. The dialog retries for up to 60 seconds and cancels when closed. A health check sends no party code, account details or playback data. |
| Settings → Automatically check for updates | An HTTPS `GET` to `https://api.github.com/repos/kartik2005221/BitChord/releases?per_page=100` retrieves public release metadata on startup, at least six hours after the last successful check. It sends `User-Agent: bitchord-desktop-updater` and `Accept: application/vnd.github+json`. The check may retry twice after an HTTP 502, 503, or 504. The app compares your version locally and asks before downloading an update. |

The party server's **Test** button, party preview, create and join, and **Check for Updates** still contact their respective services on request. Creating or joining can also clean up a room left from the previous session. Listen Together connections continue while participating in a room. Discord Rich Presence and local updater cleanup have separate controls.

Party members see the nickname entered in the dialog. The app uses the saved nickname first. If it is empty, it uses the active YouTube profile name, account name or the part of the account email before `@`, in that order. Editing the nickname saves it on this desktop.
