#!/usr/bin/env python3
"""Launch a packaged Linux build in Xvfb and play a generated local track."""

import argparse
from array import array
import importlib
import io
import json
import os
import math
from pathlib import Path
import re
import signal
import subprocess
import time
import wave

from PIL import ImageOps

menu = importlib.import_module("linux-menu-smoke")

# Native coordinates for the 1280x800 desktop fixture. Cover the Home shell,
# compact player and the default Now Playing panel while the track is active.
HOME = {
    "sidebar collapse": (224, 41), "back": (62, 91), "refresh": (102, 91),
    "Home": (106, 133), "New": (101, 165), "Search": (103, 197),
    "Library": (107, 230), "History": (112, 280), "Downloads": (114, 312),
    "Local Music": (125, 344), "Spotify": (104, 376), "sign in": (110, 714),
    "Settings": (112, 758),
}
COMPACT = {
    "shuffle": (399, 741), "previous": (437, 741), "pause": (477, 741),
    "next": (515, 741), "repeat": (553, 741), "artwork": (607, 741),
    "track": (678, 733), "quality": (646, 750), "like": (755, 741),
    "quick add": (790, 741), "target picker": (823, 741), "more": (860, 741),
    "lyrics": (897, 741), "picture in picture": (930, 741), "queue": (963, 741),
    "song info": (996, 741), "audio output": (1029, 741), "volume": (1080, 741),
    "progress": (675, 768),
}
NOW_PLAYING = {
    "close": (54, 34), "picture in picture": (1194, 34), "fullscreen": (1226, 34),
    "title": (782, 290), "artist": (722, 312), "quick add": (1026, 301),
    "target picker": (1058, 301), "like": (1102, 301), "more": (1143, 301),
    "lyrics preview": (740, 352), "progress": (810, 377), "quality": (918, 391),
    "previous": (744, 462), "pause": (915, 462), "next": (1084, 462),
    "volume": (946, 536), "lyrics": (194, 710), "audio output": (333, 710),
    "listen together": (398, 710), "queue": (535, 710),
}
LINKAGE_ERROR = re.compile(r"NoSuchMethodError|VerifyError|LinkageError|ClassFormatError|NoClassDefFoundError")


def write_tone(path):
    rate = 48_000
    second = array("h", (int(1200 * math.sin(2 * math.pi * 440 * frame / rate)) for frame in range(rate)))
    with wave.open(str(path), "wb") as output:
        output.setparams((1, 2, rate, 0, "NONE", "not compressed"))
        for _ in range(90):
            output.writeframesraw(second.tobytes())


def prepare_mixer(directory):
    classes = directory / "mixer"
    services = classes / "META-INF/services"
    services.mkdir(parents=True)
    (services / "javax.sound.sampled.spi.MixerProvider").write_text("FixtureMixer\n")
    subprocess.run(["javac", "-d", str(classes), str(Path(__file__).with_name("FixtureMixer.java"))], check=True)
    jar = directory / "mixer.jar"
    subprocess.run(["jar", "cf", str(jar), "-C", str(classes), "."], check=True)
    return jar


def title_contains(shot, box, label):
    picture = ImageOps.grayscale(shot.crop(box)).resize(((box[2] - box[0]) * 3, (box[3] - box[1]) * 3))
    data = io.BytesIO()
    picture.save(data, format="PNG")
    scan = subprocess.run(["tesseract", "stdin", "stdout", "--psm", "7"],
                          input=data.getvalue(), capture_output=True, check=True)
    return label.casefold() in scan.stdout.decode().casefold()


def playback_status():
    result = subprocess.run([
        "gdbus", "call", "--session", "--dest", "org.mpris.MediaPlayer2.bitchord",
        "--object-path", "/org/mpris/MediaPlayer2", "--method",
        "org.freedesktop.DBus.Properties.Get", "org.mpris.MediaPlayer2.Player", "PlaybackStatus",
    ], capture_output=True, text=True, timeout=5)
    return result.stdout


def home_controls(shot):
    if not title_contains(shot, (82, 183, 149, 209), "Radio"):
        return HOME
    shifted = {
        label: (x, y + 32 if 197 <= y <= 376 else y)
        for label, (x, y) in HOME.items()
    }
    return {**shifted, "Radio": (103, 197)}


def run(launcher, directory):
    audio = directory / "tone.wav"
    write_tone(audio)
    mixer = prepare_mixer(directory)
    env = menu.seed_preferences(Path(__file__).with_name("MenuSmokeFixture.java"), directory, launcher, audio)
    env["JAVA_TOOL_OPTIONS"] += f" -Xbootclasspath/a:{mixer}"
    env["SKIKO_RENDER_API"] = "SOFTWARE"
    native = menu.NativeInput()
    log_path = directory / "app.log"
    results = {}
    with log_path.open("w") as log:
        process = subprocess.Popen([str(launcher)], cwd=directory, env=env,
                                   stdout=log, stderr=subprocess.STDOUT, start_new_session=True)

        def playback_seconds():
            assert process.poll() is None, "The packaged launcher exited"
            lines = log_path.read_text(errors="replace")
            assert not LINKAGE_ERROR.search(lines), "The packaged app logged a JVM linkage error"
            return max(map(int, re.findall(r"FIXTURE_SINK_WRITTEN seconds=(\d+)", lines)), default=0)

        def hover(controls):
            for point in controls.values():
                native.move(point)
                time.sleep(0.85)
                playback_seconds()

        try:
            home = menu.wait_for(lambda shot: title_contains(shot, (259, 13, 375, 60), "Home"),
                                 120, "The packaged app never reached Home")
            home.save(directory / "home.png")
            results["home"] = True
            native.click(COMPACT["pause"])
            menu.wait_for(lambda _: playback_seconds() >= 5, 35, "The audio sink received no audio")
            sidebar_controls = home_controls(home)
            hover(sidebar_controls)
            hover(COMPACT)
            menu.screen().save(directory / "compact-player.png")
            results["hovered_home"] = list(sidebar_controls)
            results["hovered_compact"] = list(COMPACT)
            native.click(COMPACT["artwork"])
            menu.wait_for(lambda shot: title_contains(shot, (664, 272, 986, 307), "Synthetic playback"),
                          10, "Now Playing did not open")
            hover(NOW_PLAYING)
            menu.screen().save(directory / "now-playing.png")
            results["hovered_now_playing"] = list(NOW_PLAYING)
            native.click(NOW_PLAYING["close"])
            menu.wait_for(lambda shot: title_contains(shot, (259, 13, 375, 60), "Home"),
                          10, "The app did not return to Home")
            reached = menu.wait_for(lambda _: playback_seconds() >= 60, 95,
                                    "The audio sink did not receive 60 seconds of audio")
            reached.save(directory / "playback-60s.png")
            results["audio_seconds"] = playback_seconds()
            assert "'Playing'" in playback_status(), "MPRIS did not report active playback"
            native.click(COMPACT["pause"])
            menu.wait_for(lambda _: "'Paused'" in playback_status(), 5,
                          "The packaged app did not respond to the pause click")
            results["responsive_after_playback"] = True
        finally:
            (directory / "results.json").write_text(json.dumps(results, indent=2) + "\n")
            try:
                os.killpg(process.pid, signal.SIGTERM)
                process.wait(timeout=10)
            except ProcessLookupError:
                pass
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGKILL)
                process.wait()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("launcher", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    directory = args.output.resolve()
    directory.mkdir(parents=True)
    run(args.launcher.resolve(), directory)


if __name__ == "__main__":
    main()
