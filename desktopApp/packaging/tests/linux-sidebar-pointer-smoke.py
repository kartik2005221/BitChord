#!/usr/bin/env python3
"""Native Linux sidebar smoke. Run under xvfb-run -a -s '-screen 0 1280x800x24' with Tesseract."""
import argparse
import importlib.util
import io
import json
import os
from pathlib import Path
import signal
import subprocess
import sys
import time

sys.dont_write_bytecode = True
TEST_DIR = Path(__file__).resolve().parent
spec = importlib.util.spec_from_file_location("linux_menu_smoke", TEST_DIR / "linux-menu-smoke.py")
menu = importlib.util.module_from_spec(spec)
spec.loader.exec_module(menu)


class Pointer(menu.NativeInput):
    def move(self, point):
        self.xtst.XTestFakeMotionEvent(self.display, -1, *point, 0)
        self.xlib.XSync(self.display, 0)

    def button(self, pressed):
        self.xtst.XTestFakeButtonEvent(self.display, 1, pressed, 0)
        self.xlib.XSync(self.display, 0)

    def forward(self):
        for keysym, pressed in ((0xFFE9, 1), (0xFF53, 1), (0xFF53, 0), (0xFFE9, 0)):
            code = self.xlib.XKeysymToKeycode(self.display, keysym)
            self.xtst.XTestFakeKeyEvent(self.display, code, pressed, 0)
            self.xlib.XSync(self.display, 0)
            time.sleep(0.06)


def local_pin_y(shot):
    def is_fixture_magenta(y):
        red, green, blue = shot.getpixel((65, y))[:3]
        return red - green > 55 and red - blue > 35 and blue - green > 25

    # The scroll fade and drag highlight tint the fixture artwork in the rail.
    ys = [y for y in range(410, 675) if is_fixture_magenta(y)]
    return (ys[0] + ys[-1]) // 2 if len(ys) > 8 else None


def has_text(shot, bounds, text):
    crop = shot.crop(bounds)
    png = io.BytesIO()
    crop.resize((crop.width * 2, crop.height * 2)).save(png, format="PNG")
    detected = subprocess.run(
        ["tesseract", "stdin", "stdout", "--psm", "11"],
        input=png.getvalue(), capture_output=True, check=True,
    ).stdout.decode()
    return text.casefold() in detected.casefold()


def exercise(launcher, output, collapsed):
    output.mkdir()
    env = menu.seed_preferences(TEST_DIR / "MenuSmokeFixture.java", output, launcher)
    subprocess.run(
        ["java", f"-Djava.util.prefs.userRoot={output / 'prefs'}", str(TEST_DIR / "SidebarSmokeFixture.java")],
        check=True,
    )
    native = Pointer()

    def screenshot(label, condition, timeout=12):
        last = None
        end = time.monotonic() + timeout
        while time.monotonic() < end:
            last = menu.screen()
            if condition(last):
                last.save(output / f"{label}.png")
                return last
            time.sleep(0.16)
        last.save(output / f"{label}-failed.png")
        return None

    def click(point):
        native.click(point)
        time.sleep(0.16)
        native.move((1162, 380))

    with (output / "app.log").open("w") as log:
        process = subprocess.Popen(
            [str(launcher)], cwd=output, env=env, stdout=log, stderr=log, start_new_session=True,
        )
        try:
            expanded = screenshot("expanded-home", local_pin_y, timeout=60)
            assert expanded is not None, "Local pin failed to render"
            first_y = local_pin_y(expanded)
            if collapsed:
                click((224, 40))
                home = screenshot("collapsed-home", lambda shot: (local_pin_y(shot) or 0) > first_y + 30)
                assert home is not None, "Sidebar did not collapse"
                first_y = local_pin_y(home)
            else:
                home = expanded

            # Real mouse events cross the activation threshold and the next row's midpoint
            # in separate events. A drag helper that teleports directly to the target misses that path.
            pin_x = 65 if collapsed else 125
            native.move((pin_x, first_y))
            time.sleep(0.12)
            native.button(1)
            time.sleep(0.10)
            try:
                for delta in range(2, 43, 2):
                    native.move((pin_x, first_y + delta))
                    time.sleep(0.045)
                time.sleep(0.20)
                held = menu.screen()
                held.save(output / "drag-held.png")
            finally:
                native.button(0)
                native.move((1162, 380))

            dropped = screenshot("dropped", lambda shot: local_pin_y(shot) == first_y + 42, timeout=5)
            current = dropped or menu.screen()
            current_y = local_pin_y(current)
            assert current_y is not None, "Dragged pin disappeared"
            app_x = 110 if collapsed else 255
            title = lambda shot, name: has_text(shot, (app_x, 14, app_x + 365, 65), name)
            detail = lambda shot: has_text(shot, (app_x, 80, app_x + 900, 345), "Fixture Local Playlist")
            downloads_button = (65, 455) if collapsed else (119, 344)
            home_marker = (43, 184) if collapsed else (52, 133)
            downloads_marker = (43, downloads_button[1]) if collapsed else (52, downloads_button[1])
            pin_probe = (43, current_y) if collapsed else (81, current_y + 15)

            click(downloads_button)
            downloads = screenshot("downloads", lambda shot: title(shot, "Downloads"))
            assert downloads is not None, "Downloads failed to open"
            click((pin_x, current_y))
            pin = screenshot("pin", detail)
            assert pin is not None, "The local pin's playlist failed to open"
            click((62, 91))
            back = screenshot("back", lambda shot: title(shot, "Downloads"))
            assert back is not None, "Back did not restore Downloads"
            native.forward()
            forward = screenshot("forward", detail, timeout=5)

            def selected(shot, marker):
                red, green, blue = shot.getpixel(marker)[:3]
                return red > green * 1.7 and green > blue * 1.5

            def pin_selected(shot):
                current = shot.getpixel(pin_probe)
                baseline = downloads.getpixel(pin_probe)
                return sum(abs(channel - background) for channel, background in zip(current, baseline)) > 10

            return {
                "reordered_only_after_release": dropped is not None and local_pin_y(held) == first_y,
                "drag_did_not_open_playlist": current.getpixel(home_marker) == home.getpixel(home_marker)
                and title(current, "Home"),
                "pin_click_selected_only_the_pin": pin_selected(pin)
                and not selected(pin, downloads_marker),
                "back_restored_downloads_selection": not pin_selected(back)
                and selected(back, downloads_marker),
                "alt_right_restored_pin_selection": forward is not None
                and pin_selected(forward)
                and not selected(forward, downloads_marker),
            }
        finally:
            menu.screen().save(output / "last-frame.png")
            os.killpg(process.pid, signal.SIGTERM)
            try:
                process.wait(timeout=5)
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGKILL)
                process.wait()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("launcher", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    args.output.mkdir(parents=True)
    results = {}
    for mode in ("expanded", "collapsed"):
        try:
            results[mode] = exercise(args.launcher.resolve(), args.output.resolve() / mode, mode == "collapsed")
        except AssertionError as error:
            results[mode] = {"error": str(error)}
    report = json.dumps(results, indent=2)
    (args.output / "results.json").write_text(report + "\n")
    print(report)
    return 0 if all(all(value is True for value in mode.values()) for mode in results.values()) else 1


if __name__ == "__main__":
    sys.exit(main())
