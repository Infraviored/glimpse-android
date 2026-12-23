#!/usr/bin/env python3
"""Photograph every screen and state of the debug app in a headless emulator.

Walks the UI by text and content description (uiautomator dump), writes numbered PNGs and an
index.md. Read-only on the server: see NEVER and Ui.tap. Needs only the standard library.
"""
import argparse
import base64
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.error
import urllib.request
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
AVD = "glimpse-ux"
PORT = 5584
SERIAL = f"emulator-{PORT}"
PKG = "com.infraviored.glimpse.debug"
ACTIVITY = f"{PKG}/com.infraviored.glimpse.MainActivity"
IMAGE = "system-images;android-36;google_apis;x86_64"
MEDIA = re.compile(r"\.(jpe?g|png|gif|webp|heic|tiff?|mp4|mov|webm|mkv|avi|m4v)$", re.I)
VIDEO = re.compile(r"\.(mp4|mov|webm|mkv|avi|m4v)$", re.I)

# Labels that change data (or the session) the moment they are tapped, or confirm a question.
# The walk never taps them.
NEVER = [
    "Favorit", "Aus Favoriten entfernen", "Als privat markieren", "Nicht mehr privat",
    "Heikel", "Als heikel markieren", "Als nicht heikel markieren", "Bis hierher heikel",
    "Ohne heikle Bilder", "Ohne heikle", "Heikle Bilder kennzeichnen",
    "Heikle Bilder auf den Kacheln markieren", "Diesen Ordner ausblenden", "Ausblenden",
    "Einblenden", "Ausgeblendet", "Ausblenden aufheben", "Wieder anzeigen", "Abmelden",
    "Speichern", "Anlegen", "Verschlagworten", "Hierher verschieben", "Hierher kopieren",
    "Korrigieren", "Ordner ignorieren", "Entsperren", "Zurückholen", "Rückgängig",
]
# These open a question and also answer it: only tapped while no sheet or dialog is open.
OPENERS = [r"Löschen", r"Zusammenführen", r"Keine Duplikate", r"\d+ löschen"]


PHOTO = re.compile(r"\.(jpe?g|png|webp|heic)$", re.I)


class Missing(Exception):
    """A state that cannot be reached: recorded, the run goes on."""


class Abort(Exception):
    """The whole run must stop (refused login)."""


def sdk_dir():
    for var in ("ANDROID_SDK_ROOT", "ANDROID_HOME"):
        if os.environ.get(var):
            return Path(os.environ[var])
    props = ROOT / "local.properties"
    if props.exists():
        for line in props.read_text().splitlines():
            if line.startswith("sdk.dir="):
                return Path(line.split("=", 1)[1].strip())
    sys.exit("No Android SDK: set ANDROID_SDK_ROOT or sdk.dir in local.properties")


SDK = sdk_dir()


def adb(*args, data=None, timeout=60, check=True):
    """adb, always with our own serial."""
    r = subprocess.run([str(SDK / "platform-tools/adb"), "-s", SERIAL, *args],
                       input=data, capture_output=True, timeout=timeout)
    if check and r.returncode != 0:
        raise RuntimeError(f"adb {args[0]} {args[1:3]} failed: {r.stderr.decode(errors='replace').strip()}")
    return r.stdout


def shell(cmd, **kw):
    return adb("shell", cmd, **kw).decode(errors="replace")


# ---------------------------------------------------------------------------------- emulator

def running():
    out = subprocess.run([str(SDK / "platform-tools/adb"), "devices"], capture_output=True, timeout=30).stdout.decode()
    return any(line.startswith(SERIAL + "\t") for line in out.splitlines())


def require_ours():
    name = adb("emu", "avd", "name").decode().split()[0]
    if name != AVD:
        sys.exit(f"{SERIAL} runs the AVD '{name}', not '{AVD}': not touching it")


def create_avd():
    home = Path(os.environ.get("ANDROID_AVD_HOME", Path.home() / ".android/avd"))
    if (home / f"{AVD}.ini").exists():
        return
    print(f"creating AVD {AVD}")
    subprocess.run([str(SDK / "cmdline-tools/latest/bin/avdmanager"), "create", "avd", "-n", AVD, "-k", IMAGE],
                   input=b"no\n", check=True, capture_output=True, timeout=120, env=emulator_env())
    config = home / f"{AVD}.avd/config.ini"
    want = {"hw.lcd.width": "720", "hw.lcd.height": "1560", "hw.lcd.density": "280",
            "hw.ramSize": "2048", "hw.cpu.ncore": "2", "hw.keyboard": "yes"}
    lines = [l for l in config.read_text().splitlines() if l.split("=")[0].strip() not in want]
    config.write_text("\n".join(lines + [f"{k}={v}" for k, v in want.items()]) + "\n")


def emulator_env():
    return dict(os.environ, ANDROID_SDK_ROOT=str(SDK), ANDROID_HOME=str(SDK))


def start_emulator():
    if running():
        require_ours()
        german()
        return
    create_avd()
    log = Path(tempfile.gettempdir()) / f"{AVD}-emulator.log"
    print(f"starting emulator {SERIAL} (log: {log})")
    with open(log, "wb") as out:
        proc = subprocess.Popen(
            [str(SDK / "emulator/emulator"), "-avd", AVD, "-port", str(PORT), "-no-window", "-no-audio",
             "-no-boot-anim", "-gpu", "swiftshader_indirect", "-cores", "2", "-memory", "2048",
             "-no-snapshot", "-no-metrics", "-timezone", "Europe/Berlin",
             "-prop", "persist.sys.locale=de-DE"],
            stdout=out, stderr=out, env=emulator_env(), start_new_session=True)
    end = time.time() + 420
    while time.time() < end:
        if proc.poll() is not None:
            sys.exit(f"emulator exited, see {log}")
        if running() and shell("getprop sys.boot_completed", check=False).strip() == "1":
            require_ours()
            time.sleep(10)
            german()
            return
        time.sleep(5)
    sys.exit(f"emulator did not boot in time, see {log}")


def german():
    """System dialogs (the share sheet) in German too: restarts Android once."""
    if shell("getprop persist.sys.locale").strip() == "de-DE":
        return
    adb("root", check=False)
    adb("wait-for-device", timeout=60)
    shell("setprop persist.sys.locale de-DE; stop; sleep 3; setprop sys.boot_completed 0; start")
    end = time.time() + 240
    while shell("getprop sys.boot_completed", check=False).strip() != "1":
        if time.time() > end:
            sys.exit("Android did not come back after the language change")
        time.sleep(5)
    time.sleep(15)
    adb("unroot", check=False)
    adb("wait-for-device", timeout=60)


def stop_emulator():
    if running():
        require_ours()
        adb("emu", "kill", check=False)
        print(f"emulator {SERIAL} shut down")


# ---------------------------------------------------------------------------------- UI

class Node:
    def __init__(self, el):
        self.text = el.get("text", "")
        self.desc = el.get("content-desc", "")
        self.cls = el.get("class", "")
        self.pkg = el.get("package", "")
        self.enabled = el.get("enabled") == "true"
        x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", el.get("bounds", "[0,0][0,0]")))
        self.box = (x1, y1, x2, y2)
        self.x, self.y = (x1 + x2) // 2, (y1 + y2) // 2

    @property
    def label(self):
        return self.text or self.desc


class Ui:
    dismissed = 0  # "not responding" dialogs waited out

    def __init__(self):
        w, h = re.findall(r"(\d+)x(\d+)", shell("wm size"))[-1]
        self.w, self.h = int(w), int(h)

    def dump(self):
        for _ in range(4):
            out = shell("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml",
                        check=False, timeout=90)
            if "<hierarchy" in out:
                nodes = [Node(e) for e in ET.fromstring(out[out.index("<?xml"):]).iter("node")]
                if any("App-Passwort wurde entfernt" in n.text for n in nodes):
                    raise Abort("the server refused the app password (401): stopped")
                # "isn't responding" of a system process on a busy host: wait it out
                wait = [n for n in nodes if n.pkg == "android" and n.text in ("Wait", "Warten")]
                if wait:
                    self.dismissed += 1
                    self.tap_node(wait[0])
                    continue
                return nodes
            time.sleep(2)
        return []

    def find(self, pattern, nodes=None):
        rx = re.compile(pattern)
        return [n for n in (self.dump() if nodes is None else nodes) if rx.fullmatch(n.label)]

    def wait(self, pattern, timeout=45):
        end = time.time() + timeout
        while True:
            found = self.find(pattern)
            if found:
                return found
            if time.time() > end:
                raise Missing(f"'{pattern}' did not appear within {timeout}s")
            time.sleep(1)

    def tap_node(self, n):
        shell(f"input tap {n.x} {n.y}")
        time.sleep(1)

    def tap(self, pattern, timeout=20, index=0):
        nodes = self.wait(pattern, timeout)
        node = nodes[index if index < len(nodes) else -1]
        if node.label in NEVER:
            raise RuntimeError(f"refusing to tap '{node.label}': it changes data")
        if any(re.fullmatch(o, node.label) for o in OPENERS) and self.find("Abbrechen"):
            raise RuntimeError(f"refusing to tap '{node.label}' inside a dialog: it would confirm")
        self.tap_node(node)
        return node

    def field(self, timeout=45):
        """The text field on screen (its placeholder is not part of the UI tree)."""
        end = time.time() + timeout
        while True:
            found = [n for n in self.dump() if n.cls == "android.widget.EditText"]
            if found:
                return found[0]
            if time.time() > end:
                raise Missing("no text field")
            time.sleep(1)

    def media(self, pattern=MEDIA):
        """Picture tiles on screen (their description is the file name), top left first."""
        tiles = [n for n in self.dump() if pattern.search(n.desc) and n.y < self.h * 0.82]
        return sorted(tiles, key=lambda n: (n.y, n.x))

    def wait_media(self, pattern=MEDIA, timeout=60):
        end = time.time() + timeout
        while True:
            tiles = self.media(pattern)
            if tiles:
                return tiles
            if time.time() > end:
                raise Missing(f"no picture tile within {timeout}s")
            time.sleep(2)

    def long_press(self, n, hold=900):
        shell(f"input swipe {n.x} {n.y} {n.x} {n.y} {hold}")
        time.sleep(1)

    def back(self):
        shell("input keyevent BACK")
        time.sleep(1.2)

    def key(self, name):
        shell(f"input keyevent {name}")
        time.sleep(0.5)

    def close_keyboard(self, timeout=20):
        end = time.time() + timeout
        while time.time() < end:
            if "mInputShown=true" in shell("dumpsys input_method"):
                self.back()
                return
            time.sleep(1)

    def type(self, text):
        shell("input text '%s'" % text.replace(" ", "%s"))
        time.sleep(1)

    def swipe_up(self, part=0.5):
        x = self.w // 2
        shell(f"input swipe {x} {int(self.h * 0.75)} {x} {int(self.h * (0.75 - part))} 500")
        time.sleep(1.5)

    def png(self):
        return adb("exec-out", "screencap", "-p", timeout=60)

    def settle(self, timeout=30):
        """Wait until two pictures in a row are the same (images loaded, animations done)."""
        time.sleep(1.5)
        last = self.png()
        end = time.time() + timeout
        while time.time() < end:
            time.sleep(2)
            now = self.png()
            if now == last:
                return now, True
            last = now
        return last, False


# ---------------------------------------------------------------------------------- recording

class Recorder:
    def __init__(self, ui, out, only, plan):
        self.ui, self.out, self.only, self.plan = ui, out, only, plan
        self.index = out / "index.json"
        self.entries = json.loads(self.index.read_text()) if self.index.exists() else {}
        self.path = []  # taps since the app was started
        self.warning = ""

    def wanted(self, slug):
        return not self.only or any(part in slug for part in self.only)

    def number(self, slug):
        return self.plan.index(slug) + 1

    def forget(self, slug):
        for old in self.out.glob(f"*_{slug}.png"):
            old.unlink()

    def shot(self, slug, screen, settle=30):
        if not self.wanted(slug):
            return
        # a "not responding" dialog of a busy machine must not end up in the picture
        for _ in range(3):
            if settle:
                self.ui.dump()  # dismisses the dialog
            data, stable = self.ui.settle(settle) if settle else (self.ui.png(), True)
            seen = self.ui.dismissed
            nodes = self.ui.dump()
            if not settle or self.ui.dismissed == seen:
                break
        problems = [n.text for n in nodes if re.search(r"Laden fehlgeschlagen|Das hat nicht geklappt|nicht verfügbar", n.text)]
        if any(n.cls.endswith("ProgressBar") for n in nodes):
            problems.append("a progress indicator was still showing")
        if not stable:
            problems.append(f"the picture was still changing after {settle}s")
        self.forget(slug)
        name = f"{self.number(slug):03d}_{slug}.png"
        (self.out / name).write_bytes(data)
        self.entries[slug] = {"n": self.number(slug), "file": name, "screen": screen,
                              "how": " > ".join(self.path), "problems": "; ".join(problems)}
        self.save()
        print(f"  {name}" + (f"  [{'; '.join(problems)}]" if problems else ""))

    def missing(self, slug, reason):
        if not self.wanted(slug):
            return
        self.forget(slug)
        self.entries[slug] = {"n": self.number(slug), "file": "", "screen": slug,
                              "how": " > ".join(self.path), "problems": f"MISSING: {reason}"}
        self.save()
        print(f"  missing {slug}: {reason}")

    def save(self):
        self.index.write_text(json.dumps(self.entries, ensure_ascii=False, indent=1))
        notes_file = self.out / "notes.json"
        notes = json.loads(notes_file.read_text()) if notes_file.exists() else {}
        cell = lambda s: s.replace("|", "\\|").replace("\n", " ")
        rows = ["# Glimpse for Android: screens", "", *([f"**Warning:** {self.warning}", ""] if self.warning else []),
                "| File | Screen | How it was reached | Problems seen |", "|---|---|---|---|"]
        for slug, e in sorted(self.entries.items(), key=lambda kv: kv[1]["n"]):
            problems = "; ".join(p for p in (e["problems"], notes.get(slug, "")) if p)
            rows.append(f"| {e['file'] or '(missing)'} | {cell(e['screen'])} | {cell(e['how'])} | {cell(problems)} |")
        (self.out / "index.md").write_text("\n".join(rows) + "\n")


# ---------------------------------------------------------------------------------- the walk

class Walk:
    def __init__(self, ui, rec):
        self.ui, self.rec = ui, rec

    def step(self, text):
        self.rec.path.append(text)

    def restart(self):
        """Back to the timeline, whatever was open."""
        shell(f"am force-stop {PKG}")
        shell(f"am start -W -n {ACTIVITY}", timeout=90)
        self.rec.path = ["start app"]
        self.ui.wait("Fotos durchsuchen", 90)

    def tap(self, pattern, note=None, **kw):
        node = self.ui.tap(pattern, **kw)
        self.step(note or f"tap '{node.label}'")

    def back(self):
        self.ui.back()
        self.step("back")

    def open_tab(self, name):
        self.restart()
        if name != "Zeitleiste":
            self.tap(name, f"tab '{name}'")

    def open_tile(self, pattern=PHOTO, index=0):
        tiles = self.ui.wait_media(pattern)
        self.ui.tap_node(tiles[min(index, len(tiles) - 1)])
        self.step("tap a video" if pattern is VIDEO else "tap a photo")

    def select(self, count=1):
        tiles = self.ui.wait_media()
        if len(tiles) < count:
            raise Missing(f"only {len(tiles)} picture(s) on screen, {count} needed")
        for hold in (900, 1800, 3000):
            self.ui.long_press(tiles[0], hold)
            try:
                self.ui.wait(r"1 ausgewählt", 8)
                break
            except Missing:
                if hold == 3000:
                    raise
                if self.ui.find("Info"):
                    self.ui.back()
                tiles = self.ui.wait_media()
        self.step("long-press a picture")
        for t in tiles[1:count]:
            self.ui.tap_node(t)
            self.step("tap another picture")

    def scroll_shots(self, slugs, screen, part=0.45):
        """One shot per step down, until nothing moves any more."""
        last = self.ui.settle()[0]
        for i, slug in enumerate(slugs):
            self.ui.swipe_up(part)
            now = self.ui.settle()[0]
            if now == last:
                for rest in slugs[i:]:
                    self.rec.missing(rest, "nothing further to scroll to")
                return
            last = now
            self.step("scroll down")
            self.rec.shot(slug, f"{screen}, scrolled {i + 1}")

    def results(self):
        """Search results are there: pictures, or the empty state."""
        end = time.time() + 60
        time.sleep(2)
        while not (self.ui.find("Nichts gefunden") or self.ui.media()):
            if time.time() > end:
                raise Missing("no results and no empty state within 60s")
            time.sleep(2)

    def search_for(self, words):
        self.tap("Fotos durchsuchen", "tap the search lens")
        self.ui.wait("Zurück")
        time.sleep(1)
        self.ui.type(words)
        self.ui.key("ENTER")
        self.step(f"type '{words}', search")

    def attempt(self, slug, fn):
        """One sub-state: when it cannot be reached, note it and go on."""
        path = list(self.rec.path)
        try:
            fn()
        except Missing as e:
            self.rec.missing(slug, str(e))
        finally:
            self.rec.path = path


def sheet(w, row, slug, screen, after=None, close=1, expect=None):
    """Tap a row or button, photograph what opens, go back."""
    def run():
        w.tap(row)
        time.sleep(1.5)
        if expect:
            w.ui.wait(expect)
        w.rec.shot(slug, screen)
        if after:
            after()
        for _ in range(close):
            w.ui.back()
    w.attempt(slug, run)


def s_timeline(w):
    w.restart()
    w.ui.wait_media()
    w.rec.shot("timeline", "Timeline")

    def scrubber():
        w.ui.swipe_up(0.55)
        shell(f"input swipe {w.ui.w // 2} {int(w.ui.h * 0.75)} {w.ui.w // 2} {int(w.ui.h * 0.25)} 300")
        w.step("scroll fast")
        w.rec.shot("timeline-scrubber", "Timeline with the year scrubber (while scrolling)", settle=0)
    w.attempt("timeline-scrubber", scrubber)
    w.restart()
    w.ui.wait_media()
    w.scroll_shots(["timeline-scrolled-1", "timeline-scrolled-2"], "Timeline", part=0.55)


def s_account(w):
    def account():
        w.restart()
        w.tap("Konto", "tap the avatar")
        w.ui.wait("Abmelden")

    account()
    w.rec.shot("account-sheet", "Account sheet (settings)")

    def private():
        account()
        w.tap("Privaten Bereich entsperren")
        w.ui.wait("Entsperren")
        w.rec.shot("private-unlock", "Private area: unlock sheet (nothing typed)")
    w.attempt("private-unlock", private)

    def sensitive():
        account()
        w.tap("Heikle Bilder")
        w.ui.wait("Heikle Bilder kennzeichnen")
        w.rec.shot("sensitive-sheet", "Sensitive pictures sheet")
        w.scroll_shots(["sensitive-sheet-scrolled"], "Sensitive pictures sheet")
        w.attempt("sensitive-trainer", trainer)

    def trainer():
        w.tap("Filter trainieren")
        w.rec.shot("sensitive-trainer", "Train the sensitive filter")
    w.attempt("sensitive-sheet", sensitive)

    def hidden():
        account()
        w.tap("Ausgeblendete Ordner")
        w.rec.shot("hidden-folders", "Hidden folders sheet")
    w.attempt("hidden-folders", hidden)


def s_duplicates(w):
    def screen():
        w.restart()
        w.tap("Konto", "tap the avatar")
        w.tap("Duplikate")
        w.ui.wait(r".*(gleicher oder fast gleicher|Keine Duplikate gefunden).*", 90)

    screen()
    w.rec.shot("duplicates", "Duplicates")
    if w.ui.find("Keine Duplikate gefunden."):
        for slug in ("duplicates-delete-dialog", "duplicates-dismiss-dialog", "duplicates-scrolled"):
            w.rec.missing(slug, "the account has no duplicates")
        return
    sheet(w, r"\d+ löschen", "duplicates-delete-dialog", "Duplicates: delete question (not confirmed)", expect="Abbrechen")
    sheet(w, "Keine Duplikate", "duplicates-dismiss-dialog", "Duplicates: 'not duplicates' question (not confirmed)", expect="Abbrechen")
    screen()  # a sheet closed with back must not have taken the screen with it
    w.scroll_shots(["duplicates-scrolled"], "Duplicates")


def s_search(w):
    w.restart()
    w.tap("Fotos durchsuchen", "tap the search lens")
    w.rec.shot("search-empty", "Search, nothing typed (keyboard open)")
    w.ui.close_keyboard()
    w.rec.shot("search-suggestions", "Search suggestions without keyboard")
    w.scroll_shots(["search-suggestions-scrolled"], "Search suggestions")

    w.restart()
    w.search_for("astronaut")
    w.ui.wait_media()
    w.rec.shot("search-results", "Search results")

    def selection():
        w.select(1)
        w.rec.shot("search-selection", "Search results: one selected")
        w.tap("Mehr")
        w.rec.shot("search-selection-more", "Search results: 'more' sheet")
        w.ui.back()
        w.ui.back()
    w.attempt("search-selection", selection)

    for label, slug in (("Fotos", "search-type-photos"), ("Videos", "search-type-videos")):
        def chip(label=label, slug=slug):
            w.tap(label, f"filter chip '{label}'")
            w.results()
            w.rec.shot(slug, f"Search results: only {label}")
        w.attempt(slug, chip)

    def person():
        w.restart()
        w.tap("Fotos durchsuchen", "tap the search lens")
        w.ui.close_keyboard()
        nodes = w.ui.wait("Personen")
        below = [n for n in w.ui.dump() if n.text and n.y > nodes[0].y + 60 and n.y < nodes[0].y + 320]
        if not below:
            raise Missing("no people offered in search")
        w.ui.tap_node(below[0])
        w.step(f"tap the person '{below[0].text}'")
        w.results()
        w.rec.shot("search-person-filter", "Search filtered by a person")
    w.attempt("search-person-filter", person)

    def tag():
        w.restart()
        w.tap("Fotos durchsuchen", "tap the search lens")
        w.ui.close_keyboard()
        for _ in range(3):
            if w.ui.find("#.+"):
                break
            w.ui.swipe_up()
        if not w.ui.find("#.+"):
            raise Missing("the account offers no tags")
        w.tap("#.+")
        w.results()
        w.rec.shot("search-tag-filter", "Search filtered by a tag")
    w.attempt("search-tag-filter", tag)

    def nothing():
        # Semantic search always finds something: narrow a person down until nothing is left
        w.restart()
        w.tap("Fotos durchsuchen", "tap the search lens")
        w.ui.close_keyboard()
        heading = w.ui.wait("Personen")[0].y
        people = sorted((n for n in w.ui.dump() if n.text and heading + 60 < n.y < heading + 320), key=lambda n: n.x)
        if not people:
            raise Missing("no people offered in search")
        w.ui.tap_node(people[-1])
        w.step(f"tap the person '{people[-1].text}'")
        w.tap("Videos", "filter chip 'Videos'")
        w.results()
        if not w.ui.find("Nichts gefunden"):
            raise Missing("every filter combination tried had results")
        w.rec.shot("search-no-results", "Search without results")
    w.attempt("search-no-results", nothing)

    def recent():
        w.restart()
        w.tap("Fotos durchsuchen", "tap the search lens")
        w.ui.close_keyboard()
        w.ui.wait("Zuletzt gesucht")
        w.rec.shot("search-recent", "Search with recent searches")
    w.attempt("search-recent", recent)


def person_tiles(w):
    """People on the People tab: the named tiles below the filter field."""
    top = w.ui.field(60).y
    skip = re.compile(r"Zeitleiste|Personen|Ordner|Karte|Fotos durchsuchen|.*ausgeblendet|Noch ohne Namen|.*zeigen")
    end = time.time() + 45
    while True:
        tiles = [n for n in w.ui.dump() if n.text and n.y > top + 80 and n.y < w.ui.h * 0.78 and not skip.fullmatch(n.text)]
        if tiles:
            return sorted(tiles, key=lambda n: (n.y, n.x))
        if time.time() > end:
            raise Missing("no named people")
        time.sleep(2)


def s_people(w):
    w.open_tab("Personen")
    person_tiles(w)
    w.rec.shot("people", "People")
    w.scroll_shots(["people-scrolled"], "People")

    def unnamed():
        w.open_tab("Personen")
        for _ in range(8):
            if w.ui.find(r"(Alle )?\d+ zeigen"):
                break
            w.ui.swipe_up()
        w.tap(r"(Alle )?\d+ zeigen")
        w.rec.shot("people-unnamed", "People: unnamed shown")
    w.attempt("people-unnamed", unnamed)

    def selecting():
        w.open_tab("Personen")
        tiles = person_tiles(w)
        w.ui.long_press(tiles[0])
        w.step("long-press a person")
        w.ui.wait("1 ausgewählt")
        w.rec.shot("people-selection-1", "People: one selected")
        if len(tiles) < 2:
            raise Missing("only one person")
        w.ui.tap_node(tiles[1])
        w.step("tap another person")
        w.ui.wait("2 ausgewählt")
        w.rec.shot("people-selection-2", "People: two selected")
        sheet(w, "Zusammenführen", "people-merge-sheet", "Merge people sheet (not confirmed)")
    w.attempt("people-selection-1", selecting)


def s_person(w):
    def person():
        w.open_tab("Personen")
        tile = person_tiles(w)[0]
        w.ui.tap_node(tile)
        w.step(f"tap the person '{tile.text}'")
        w.ui.wait_media()

    person()
    w.rec.shot("person", "A person's page")
    w.scroll_shots(["person-scrolled"], "Person page")

    def info():
        person()
        w.open_tile()
        w.tap("Info")
        w.ui.wait("Auf diesem Foto")
        w.rec.shot("person-viewer-info", "Viewer: info sheet of a photo with recognised people")
    w.attempt("person-viewer-info", info)

    def rename():
        person()
        w.tap("Umbenennen", "tap the name")
        w.rec.shot("person-rename", "Person: name editor (not saved)")
    w.attempt("person-rename", rename)

    def selection():
        person()
        w.select(1)
        w.rec.shot("person-selection", "Person page: one selected")
        w.tap("Mehr")
        w.rec.shot("person-selection-more", "Person page: 'more' sheet")
        w.scroll_shots(["person-selection-more-scrolled"], "Person page: 'more' sheet")
        for _ in range(3):
            if w.ui.find("Nicht .+ …"):
                break
            w.ui.swipe_up(0.3)
        sheet(w, "Nicht .+ …", "person-not-this-person", "'Not this person' sheet (not confirmed)")
    w.attempt("person-selection", selection)


def s_map(w):
    w.open_tab("Karte")
    w.ui.wait(r"© OpenStreetMap")
    time.sleep(5)
    w.rec.shot("map", "Map", settle=45)

    def place():
        if w.ui.find("Noch keine Bilder mit Ort"):
            raise Missing("the account has no pictures with a place")
        w.tap(r"[\d.]+ Fotos? hier")
        w.ui.wait("Hinzoomen")
        w.rec.shot("map-place-sheet", "Map: the pictures of this view")
        w.tap("Hinzoomen")
        time.sleep(5)
        w.rec.shot("map-zoomed", "Map after 'zoom in'", settle=45)
    w.attempt("map-place-sheet", place)


def s_folders(w):
    w.open_tab("Ordner")
    time.sleep(3)
    w.rec.shot("folders", "Folders")

    def subfolders():
        w.open_tab("Ordner")
        w.tap("Space", "open folder 'Space'")
        time.sleep(3)
        w.rec.shot("folder-subfolders", "A folder with sub folders")
    w.attempt("folder-subfolders", subfolders)
    w.open_tab("Ordner")
    w.ui.wait("Space")

    def inside():
        # Go down the first folder of each level until there are pictures
        for _ in range(4):
            if w.ui.media():
                break
            anchor = w.ui.find("Ordner|Zurück")
            names = [n for n in w.ui.dump() if n.text and not n.text.startswith("/") and n.y > anchor[0].y + 50
                     and n.y < w.ui.h * 0.78 and n.x < w.ui.w * 0.7]
            if not names:
                break
            first = sorted(names, key=lambda n: n.y)[1 if names[0].label == "Ordner" else 0]
            w.ui.tap_node(first)
            w.step(f"open folder '{first.text}'")
            time.sleep(3)
        w.ui.wait_media()
        w.rec.shot("folder-inside", "Inside a folder")
        w.select(1)
        w.rec.shot("folder-selection", "Folder: one selected")
    w.attempt("folder-inside", inside)


def s_selection(w):
    w.restart()
    w.select(1)
    w.rec.shot("selection-one", "Timeline: one selected")

    def more_rows(rows, prefix):
        for row, slug, screen in rows:
            def run(row=row, slug=slug, screen=screen):
                w.tap("Mehr")
                for _ in range(3):
                    if w.ui.find(row):
                        break
                    w.ui.swipe_up(0.3)
                sheet(w, row, prefix + slug, screen)
            w.attempt(prefix + slug, run)

    def more():
        w.tap("Mehr")
        w.rec.shot("selection-one-more", "Selection (one): 'more' sheet")
        w.scroll_shots(["selection-one-more-scrolled"], "Selection 'more' sheet")
        w.ui.back()
    w.attempt("selection-one-more", more)
    rows = [("In Ordner verschieben …", "move", "Move: folder picker (not confirmed)"),
            ("In Ordner kopieren …", "copy", "Copy: folder picker (not confirmed)"),
            ("Zu Album hinzufügen …", "album", "Add to album sheet (nothing chosen)"),
            ("Verschlagworten …", "tag", "Tag sheet (nothing applied)")]
    more_rows(rows, "selection-")
    sheet(w, "Löschen", "selection-one-delete", "Delete question, one picture (not confirmed)")
    sheet(w, "Teilen", "selection-one-share", "Android share sheet, one picture")

    def several():
        w.restart()
        w.select(3)
        w.rec.shot("selection-three", "Timeline: three selected")
        w.tap("Mehr")
        w.rec.shot("selection-three-more", "Selection (three): 'more' sheet, single-picture actions disabled")
        w.ui.back()
        more_rows(rows[:1], "selection-three-")
        sheet(w, "Löschen", "selection-three-delete", "Delete question, several pictures (not confirmed)")
        sheet(w, "Teilen", "selection-three-share", "Android share sheet, several pictures")
    w.attempt("selection-three", several)


def info_rows(w, prefix):
    for row, slug, screen in (
            ("In Ordner verschieben …", "move", "from info: move folder picker"),
            ("Zu Album hinzufügen …", "album", "from info: album sheet"),
            ("Verschlagworten …", "tag", "from info: tag sheet"),
            ("Diesen Ordner ignorieren …", "ignore-folder", "from info: ignore-folder question (not confirmed)")):
        if slug == "ignore-folder" and not w.admin:
            w.rec.missing(prefix + slug, "only offered to Glimpse admins, this account is none")
            continue

        def run(row=row, slug=slug, screen=screen):
            w.tap("Info")
            for _ in range(5):
                if w.ui.find(row):
                    break
                w.ui.swipe_up(0.35)
            sheet(w, row, prefix + slug, screen)
        w.attempt(prefix + slug, run)
        for _ in range(3):
            if not w.ui.find("In Ordner .+|Auf diesem Foto|Diesen Ordner ausblenden"):
                break
            w.ui.back()


def s_viewer_photo(w):
    def viewer():
        w.restart()
        w.open_tile()
        w.ui.wait("Info")

    viewer()
    w.rec.shot("viewer-photo", "Viewer: photo")

    def bare():
        shell(f"input tap {w.ui.w // 2} {w.ui.h // 2}")
        w.step("tap the photo")
        w.rec.shot("viewer-photo-bare", "Viewer: controls hidden")
        shell(f"input tap {w.ui.w // 2} {w.ui.h // 2}")
        time.sleep(1.5)
    w.attempt("viewer-photo-bare", bare)

    def info():
        viewer()  # the controls may still be hidden
        w.tap("Info")
        w.rec.shot("viewer-info", "Viewer: info sheet")
        w.scroll_shots(["viewer-info-scrolled-1", "viewer-info-scrolled-2"], "Info sheet", part=0.4)
        w.ui.back()
    w.attempt("viewer-info", info)
    viewer()
    info_rows(w, "viewer-info-")
    viewer()
    sheet(w, "Teilen", "viewer-share", "Viewer: Android share sheet")
    viewer()
    sheet(w, "Löschen", "viewer-delete", "Viewer: delete question (not confirmed)")

    def similar():
        viewer()
        w.tap("Ähnliche")
        w.results()
        w.rec.shot("similar-results", "Similar pictures")
    w.attempt("similar-results", similar)


def s_viewer_video(w):
    w.restart()
    w.search_for("astronaut")
    w.ui.wait_media()
    w.tap("Videos", "filter chip 'Videos'")
    w.results()
    if w.ui.find("Nichts gefunden"):
        raise Missing("the search finds no video")
    w.open_tile(VIDEO)
    w.ui.wait("Info")
    w.rec.shot("viewer-video", "Viewer: video before or while playing", settle=12)

    def play():
        if w.ui.find("Abspielen"):
            w.tap("Abspielen")
        time.sleep(5)
        if w.ui.find("Pause"):
            w.tap("Pause")
        w.rec.shot("viewer-video-paused", "Viewer: video paused", settle=12)
    w.attempt("viewer-video-paused", play)

    def info():
        w.tap("Info")
        w.rec.shot("viewer-video-info", "Viewer: info sheet of a video")
        w.scroll_shots(["viewer-video-info-scrolled"], "Video info sheet")
    w.attempt("viewer-video-info", info)


def airplane(on):
    shell(f"cmd connectivity airplane-mode {'enable' if on else 'disable'}")
    time.sleep(3)


def s_offline(w):
    try:
        # Gone offline while the app is open: a picture first, then the timeline and the tabs
        w.restart()
        w.ui.wait_media()

        def viewer():
            w.open_tile()
            w.ui.wait("Info")
            airplane(True)
            w.step("airplane mode on")
            for _ in range(3):  # past the pictures already loaded next to it
                shell(f"input swipe {int(w.ui.w * 0.85)} {w.ui.h // 2} {int(w.ui.w * 0.15)} {w.ui.h // 2} 200")
                time.sleep(1)
            w.step("swipe on three pictures")
            w.rec.shot("offline-viewer", "Offline: viewer, three pictures further on", settle=45)
            w.back()
            w.rec.shot("offline-timeline", "Offline: timeline loaded before")
        w.attempt("offline-viewer", viewer)
        airplane(True)
        w.step("airplane mode on")
        for slug, tab, screen in (("offline-people", "Personen", "Offline: People"),
                                  ("offline-folders", "Ordner", "Offline: Folders"),
                                  ("offline-map", "Karte", "Offline: Map")):
            def run(slug=slug, tab=tab, screen=screen):
                w.tap(tab, f"tab '{tab}'")
                time.sleep(4)
                w.rec.shot(slug, screen)
            w.attempt(slug, run)

        def search():
            w.search_for("strand")
            time.sleep(4)
            w.rec.shot("offline-search", "Offline: search")
        w.attempt("offline-search", search)

        def cold():
            w.restart()
            w.step("(still offline)")
            time.sleep(8)
            w.rec.shot("offline-start", "Offline: app started")
        w.attempt("offline-start", cold)
    finally:
        airplane(False)


# ------------------------------------------------------------- filters, info sheet, sharing

FILTER_CHIPS = r"Alle|Fotos|Videos"


def lens(w):
    """The search screen with nothing typed and the keyboard away."""
    w.restart()
    w.tap("Fotos durchsuchen", "tap the search lens")
    w.ui.close_keyboard()
    w.row_y = w.ui.wait("Alle")[0].y


def chip(w, pattern):
    """Tap a filter chip; the row scrolls sideways."""
    for direction in (None, "left", "left", "right", "right", "right"):
        if direction:
            a, b = (0.9, 0.25) if direction == "left" else (0.25, 0.9)
            shell(f"input swipe {int(w.ui.w * a)} {w.row_y} {int(w.ui.w * b)} {w.row_y} 300")
            time.sleep(1)
        found = [n for n in w.ui.find(pattern) if abs(n.y - w.row_y) < 30]
        if found:
            w.ui.tap_node(found[0])
            w.step(f"filter chip '{found[0].label}'")
            time.sleep(1.5)
            return
    raise Missing(f"no filter chip '{pattern}'")


def filtered(w, timeout=150):
    """Filtered results: pictures or the empty state (a cold search takes most of a minute)."""
    time.sleep(2)
    end = time.time() + timeout
    while not (w.ui.find("Nichts gefunden|Laden fehlgeschlagen.*") or w.ui.media()):
        if time.time() > end:
            raise Missing(f"no results and no empty state within {timeout}s")
        time.sleep(3)


def pick(w, chip_name, value):
    """Choose a value in a chip's sheet and close the sheet."""
    chip(w, chip_name)
    w.tap(value)
    time.sleep(1.5)
    if chip_name == "Farbe":  # the colour sheet stays open for its slider
        w.ui.back()


def s_new_chips(w):
    lens(w)
    w.rec.shot("new-chips", "Search: the filter row")
    shell(f"input swipe {int(w.ui.w * 0.9)} {w.row_y} {int(w.ui.w * 0.1)} {w.row_y} 300")
    w.rec.shot("new-chips-end", "Search: the filter row, scrolled to the end")

    for name, slug in (("Person", "new-sheet-person"), ("Datum", "new-sheet-date"), ("Ort", "new-sheet-place"),
                       ("Farbe", "new-sheet-color"), ("Tag", "new-sheet-tag")):
        def run(name=name, slug=slug):
            lens(w)
            chip(w, name)
            time.sleep(3)
            w.rec.shot(slug, f"Search: sheet '{name}'")
            if slug == "new-sheet-date":
                w.tap("Von")
                time.sleep(2)
                w.rec.shot("new-sheet-date-picker", "Search: calendar for 'from'")
            if slug == "new-sheet-color":
                w.tap("Blau")
                time.sleep(2)
                w.rec.shot("new-sheet-color-chosen", "Search: colour chosen, slider")
        w.attempt(slug, run)


def s_new_results(w):
    def text_color():
        w.restart()
        w.search_for("flower")
        w.ui.wait_media()
        w.row_y = w.ui.wait("Alle")[0].y
        pick(w, "Farbe", "Gelb")
        filtered(w)
        w.rec.shot("new-results-text-color", "Search: words plus colour")
    w.attempt("new-results-text-color", text_color)

    def place():
        lens(w)
        pick(w, "Ort", "France")
        filtered(w)
        w.rec.shot("new-results-place", "Search: place only")
    w.attempt("new-results-place", place)

    def date_color():
        lens(w)
        pick(w, "Datum", "Letztes Jahr")
        filtered(w)
        pick(w, "Farbe", "Blau")
        filtered(w)
        w.rec.shot("new-results-date-color", "Search: date plus colour, no words")
    w.attempt("new-results-date-color", date_color)

    def nothing():
        lens(w)
        chip(w, "Favoriten")
        filtered(w)
        w.rec.shot("new-empty-favorites", "Search: favourites, none")
        chip(w, "Datum")
        w.tap("Letztes Jahr")
        filtered(w)
        pick(w, "Farbe", "Türkis")
        filtered(w)
        w.rec.shot("new-empty-filters", "Search: empty state naming several filters")
    w.attempt("new-empty-favorites", nothing)


def placed_photo(w):
    """A photo with a place, from the place filter, open in the viewer."""
    lens(w)
    pick(w, "Ort", "Paris, France|France")
    filtered(w)
    w.open_tile()
    w.ui.wait("Info")


def open_info(w):
    w.tap("Info")
    time.sleep(2)
    w.ui.wait("In Nextcloud öffnen|Herunterladen", 60)
    time.sleep(3)


def s_new_viewer(w):
    def info():
        placed_photo(w)
        open_info(w)
        w.rec.shot("new-info-top", "Viewer: info sheet")
        w.scroll_shots(["new-info-bottom", "new-info-more"], "Info sheet", part=0.4)
    w.attempt("new-info-top", info)

    for row, slug, screen in (("Diesen Tag in der Zeitleiste zeigen", "new-show-day", "The timeline at that day"),
                              ("Auf der Karte zeigen", "new-show-map", "The map at that spot")):
        def run(row=row, slug=slug, screen=screen):
            placed_photo(w)
            open_info(w)
            for _ in range(4):
                if w.ui.find(row):
                    break
                w.ui.swipe_up(0.35)
            w.tap(row)
            time.sleep(6)
            w.rec.shot(slug, screen, settle=45)
            w.back()
            time.sleep(2)
            w.rec.shot(slug + "-back", screen + ": after back")
        w.attempt(slug, run)

    def video():
        w.restart()
        w.open_tile(VIDEO)
        w.ui.wait("Info")
        open_info(w)
        w.rec.shot("new-video-info", "Viewer: info sheet of a video")
    w.attempt("new-video-info", video)

    for pattern, slug, screen in ((PHOTO, "new-delete-photo", "Delete question, photo (cancelled)"),
                                  (VIDEO, "new-delete-video", "Delete question, video (cancelled)")):
        def run(pattern=pattern, slug=slug, screen=screen):
            w.restart()
            w.open_tile(pattern)
            w.tap("Löschen")
            w.ui.wait("Abbrechen")
            w.rec.shot(slug, screen)
            w.tap("Abbrechen")
        w.attempt(slug, run)


def s_new_writes(w):
    """The only writes of the tool, on the demo account, each undone: a public link and a
    favourite. Only with --writes."""
    if not w.writes:
        raise Missing("writes not allowed: run with --writes")

    def share():
        if w.api("GET", SHARES)["ocs"]["data"]:
            raise Missing("the account already has shares: nothing is created or deleted")
        placed_photo(w)
        w.tap("Teilen")
        w.ui.wait("Link teilen")
        w.rec.shot("new-share-choice", "Viewer: send the file or share a link")
        try:
            w.tap("Link teilen")
            time.sleep(12)
            w.rec.shot("new-share-link", "The share sheet with the new public link")
        finally:
            for share_ in w.api("GET", SHARES)["ocs"]["data"]:
                w.api("DELETE", f"{SHARES_PATH}/{share_['id']}?format=json")
                print(f"  deleted share {share_['id']}")
            left = len(w.api("GET", SHARES)["ocs"]["data"])
            print(f"  shares left: {left}")
    w.attempt("new-share-choice", share)

    def favorite():
        favorites = "/index.php/apps/glimpse/api/search?favorites=1"
        if w.api("GET", favorites)["items"]:
            raise Missing("the account already has favourites: left alone")
        placed_photo(w)
        try:
            w.ui.tap_node(w.ui.wait("Favorit")[0])
            w.step("tap 'Favorit' (on)")
            time.sleep(4)
            w.rec.shot("new-favorite-on", "Viewer: favourite on")
            w.ui.back()
            w.results()
            w.select(1)
            w.tap("Mehr")
            time.sleep(3)
            w.rec.shot("new-selection-more", "Selection (one, a favourite or not): 'more' sheet")
            w.ui.back()
            w.ui.back()
            w.open_tile()
            w.ui.tap_node(w.ui.wait("Favorit")[0])
            w.step("tap 'Favorit' (off)")
            time.sleep(4)
            w.rec.shot("new-favorite-off", "Viewer: favourite off again")
        finally:
            left = [i["fileId"] for i in w.api("GET", favorites)["items"]]
            if left:
                w.api("POST", "/index.php/apps/glimpse/api/files/favorite", {"fileIds": left, "on": False})
            print(f"  favourites left: {len(w.api('GET', favorites)['items'])} (undone by the tool: {len(left)})")
    w.attempt("new-favorite-on", favorite)


def s_new_folders(w):
    def folder():
        w.open_tab("Ordner")
        w.tap("Food", "open folder 'Food'")
        w.ui.wait_media()
        w.rec.shot("new-folder", "A folder, 'Open in Nextcloud'")
        w.select(1)
        w.tap("Mehr")
        time.sleep(1.5)
        w.rec.shot("new-folder-selection-more", "Folder: 'more' sheet for one picture")
        w.tap("In Ordner verschieben …")
        time.sleep(3)
        w.rec.shot("new-folder-picker", "Folder picker with 'New folder' (nothing moved)")
        w.ui.tap_node(w.ui.field())  # its placeholder is not part of the UI tree
        w.step("tap the new folder's name field")
        time.sleep(2)
        w.rec.shot("new-folder-new", "Folder picker: name of the new folder (nothing created)")
    w.attempt("new-folder", folder)

    def months():
        w.restart()
        w.ui.wait_media()
        month = r"(Januar|Februar|März|April|Mai|Juni|Juli|August|September|Oktober|November|Dezember) 20\d\d"
        for _ in range(12):
            if w.ui.find(month):
                break
            w.ui.swipe_up(0.5)
        w.ui.wait(month, 30)
        w.rec.shot("new-older-months", "Timeline: month headings of earlier years")
    w.attempt("new-older-months", months)


def s_new_offline(w):
    try:
        w.restart()
        w.ui.wait_media()
        airplane(True)
        w.step("airplane mode on")
        time.sleep(3)
        w.rec.shot("new-offline-hint", "Offline: the hint over cached pictures", settle=20)
        w.tap("Karte", "tab 'Karte'")
        time.sleep(8)
        w.rec.shot("new-map-error", "Offline: map error", settle=30)

        def search():
            lens(w)
            chip(w, "Favoriten")
            time.sleep(6)
            w.rec.shot("new-offline-search", "Offline: filtered search fails")
        w.attempt("new-offline-search", search)
    finally:
        airplane(False)


SECTIONS = [
    (s_timeline, ["timeline", "timeline-scrubber", "timeline-scrolled-1", "timeline-scrolled-2"]),
    (s_account, ["account-sheet", "private-unlock", "sensitive-sheet", "sensitive-sheet-scrolled",
                 "sensitive-trainer", "hidden-folders"]),
    (s_duplicates, ["duplicates", "duplicates-delete-dialog", "duplicates-dismiss-dialog", "duplicates-scrolled"]),
    (s_search, ["search-empty", "search-suggestions", "search-suggestions-scrolled", "search-results",
                "search-selection", "search-selection-more", "search-type-photos", "search-type-videos",
                "search-person-filter", "search-tag-filter", "search-no-results", "search-recent"]),
    (s_people, ["people", "people-scrolled", "people-unnamed", "people-selection-1", "people-selection-2",
                "people-merge-sheet"]),
    (s_person, ["person", "person-scrolled", "person-viewer-info", "person-rename", "person-selection", "person-selection-more",
                "person-selection-more-scrolled", "person-not-this-person"]),
    (s_map, ["map", "map-place-sheet", "map-zoomed"]),
    (s_folders, ["folders", "folder-subfolders", "folder-inside", "folder-selection"]),
    (s_selection, ["selection-one", "selection-one-more", "selection-one-more-scrolled", "selection-move",
                   "selection-copy", "selection-album", "selection-tag", "selection-one-delete",
                   "selection-one-share", "selection-three", "selection-three-more", "selection-three-move",
                   "selection-three-delete", "selection-three-share"]),
    (s_viewer_photo, ["viewer-photo", "viewer-photo-bare", "viewer-info", "viewer-info-scrolled-1",
                      "viewer-info-scrolled-2", "viewer-info-move", "viewer-info-album", "viewer-info-tag",
                      "viewer-info-ignore-folder", "viewer-share", "viewer-delete", "similar-results"]),
    (s_viewer_video, ["viewer-video", "viewer-video-paused", "viewer-video-info", "viewer-video-info-scrolled"]),
    (s_offline, ["offline-viewer", "offline-timeline", "offline-people", "offline-folders", "offline-map", "offline-search", "offline-start"]),
    (s_new_chips, ["new-chips", "new-chips-end", "new-sheet-person", "new-sheet-date", "new-sheet-date-picker",
                   "new-sheet-place", "new-sheet-color", "new-sheet-color-chosen", "new-sheet-tag"]),
    (s_new_results, ["new-results-text-color", "new-results-place", "new-results-date-color",
                     "new-empty-favorites", "new-empty-filters"]),
    (s_new_viewer, ["new-info-top", "new-info-bottom", "new-info-more", "new-show-day", "new-show-day-back",
                    "new-show-map", "new-show-map-back", "new-video-info", "new-delete-photo", "new-delete-video"]),
    (s_new_writes, ["new-share-choice", "new-share-link", "new-favorite-on", "new-selection-more", "new-favorite-off"]),
    (s_new_folders, ["new-folder", "new-folder-selection-more", "new-folder-picker", "new-folder-new", "new-older-months"]),
    (s_new_offline, ["new-offline-hint", "new-map-error", "new-offline-search"]),
]
LOGIN_SHOTS = ["login", "login-invalid-address"]
PLAN = LOGIN_SHOTS + [s for _, shots in SECTIONS for s in shots]


# ---------------------------------------------------------------------------------- login

def preflight(server, user, password):
    """One request checks the password before the app gets it: a wrong one throttles the whole
    home IP. Then, read only: settings that hide pictures, and whether the user is an admin."""
    token = base64.b64encode(f"{user}:{password}".encode()).decode()

    def get(path):
        req = urllib.request.Request(server + path, headers={
            "Authorization": f"Basic {token}", "OCS-APIRequest": "true", "Accept": "application/json"})
        with urllib.request.urlopen(req, timeout=60) as r:
            return json.load(r)

    try:
        get("/ocs/v2.php/cloud/user?format=json")
    except urllib.error.HTTPError as e:
        raise Abort(f"login check answered HTTP {e.code}: stopped, nothing else was tried")
    prefs = get("/index.php/apps/glimpse/api/prefs")
    warning = ""
    if prefs.get("sensitive_enabled") and prefs.get("sensitive_mode") != "all":
        warning = (f"The account shows sensitive pictures as '{prefs.get('sensitive_mode')}': lists are "
                   "filtered. Set it to 'all pictures' and run again.")
        print("WARNING: " + warning)
    return warning, bool(get("/index.php/apps/glimpse/api/status").get("full"))


SHARES_PATH = "/ocs/v2.php/apps/files_sharing/api/v1/shares"
SHARES = SHARES_PATH + "?format=json"


def api(server, user, password):
    token = base64.b64encode(f"{user}:{password}".encode()).decode()

    def call(method, path, body=None):
        req = urllib.request.Request(server + path, method=method, data=json.dumps(body).encode() if body else None, headers={
            "Authorization": f"Basic {token}", "OCS-APIRequest": "true", "Accept": "application/json",
            "Content-Type": "application/json"})
        try:
            with urllib.request.urlopen(req, timeout=90) as r:
                return json.load(r)
        except urllib.error.HTTPError as e:
            if e.code in (401, 429):
                raise Abort(f"the server answered HTTP {e.code}: stopped")
            raise
    return call


def fresh_app(args):
    print("installing")
    if args.root:
        adb("root")
        adb("wait-for-device")
        adb("uninstall", PKG, check=False)  # signed with another key than a debug build
    adb("install", "-r", "-g", str(args.apk), timeout=600)
    shell(f"pm clear {PKG}")
    shell(f"cmd locale set-app-locales {PKG} --locales de-DE")
    shell(f"cmd uimode night {'yes' if args.theme == 'dark' else 'no'}")
    for key in ("window_animation_scale", "transition_animation_scale", "animator_duration_scale"):
        shell(f"settings put global {key} 0")
    shell("settings put secure show_ime_with_hard_keyboard 1")
    shell("settings put secure immersive_mode_confirmations confirmed")
    airplane(False)
    # A fixed status bar: a moving clock would look like "something scrolled"
    shell("settings put global sysui_demo_allowed 1")
    for command in ("enter", "clock -e hhmm 1000", "battery -e level 100 -e plugged false",
                    "notifications -e visible false"):
        shell(f"am broadcast -a com.android.systemui.demo -e command {command}")


def login(w, args, password):
    shell(f"am start -W -n {ACTIVITY}", timeout=90)
    w.rec.path = ["start app, logged out"]
    w.ui.wait("Anmelden", 90)
    w.ui.close_keyboard(5)
    w.rec.shot("login", "Login")
    if w.rec.wanted("login-invalid-address"):
        def invalid():
            w.ui.tap_node(w.ui.field())
            w.step("tap the address field")
            w.ui.type("meine cloud")
            w.tap("Anmelden")
            w.rec.shot("login-invalid-address", "Login: invalid address")
        w.attempt("login-invalid-address", invalid)
    shell(f"am force-stop {PKG}")
    # The debug build's own door (GlimpseApplication.adoptDebugAccount); stdin keeps the
    # password out of every command line
    account = f"{args.server}\n{args.user}\n{password}\n{'blur' if args.blur else ''}\n"
    if args.root:  # a build that is not debuggable has no run-as
        home = f"/data/data/{PKG}"
        adb("shell", f"mkdir -p {home}/files && cat > {home}/files/debug-account && "
                     f"chown -R $(stat -c %u:%g {home}) {home}/files && restorecon -R {home}/files", data=account.encode())
    else:
        adb("shell", f"run-as {PKG} sh -c 'mkdir -p files && cat > files/debug-account'", data=account.encode())
    w.restart()
    w.ui.wait_media(timeout=120)


def main():
    p = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    p.add_argument("--out", type=Path, default=ROOT / "build/shots", help="output folder (default: build/shots)")
    p.add_argument("--only", action="append", default=[],
                   help="write only shots whose name contains this (may be repeated)")
    p.add_argument("--password-file", type=Path, default=os.environ.get("GLIMPSE_PASS_FILE"),
                   help="file holding the app password (or env GLIMPSE_PASS_FILE)")
    p.add_argument("--server", default="https://cloud.infraviored.com")
    p.add_argument("--user", default="glimpse-demo")
    p.add_argument("--apk", type=Path, default=ROOT / "app/build/outputs/apk/debug/app-debug.apk")
    p.add_argument("--theme", choices=["dark", "light"], default="dark")
    p.add_argument("--blur", action="store_true", help="blur all photos")
    p.add_argument("--writes", action="store_true",
                   help="allow the demo account's two writes: a public link and a favourite, both undone")
    p.add_argument("--root", action="store_true",
                   help="for a shrunk test build (release settings, id .debug, takes the test account): log in through adb root")
    p.add_argument("--keep", action="store_true", help="leave the emulator running")
    p.add_argument("--list", action="store_true", help="print the shot names and exit")
    args = p.parse_args()
    if args.list:
        print("\n".join(PLAN))
        return 0
    for part in args.only:
        if not any(part in s for s in PLAN):
            p.error(f"--only {part} matches no shot (see --list)")
    if not args.password_file or not Path(args.password_file).is_file():
        p.error("--password-file (or GLIMPSE_PASS_FILE) is required")
    if not args.apk.is_file():
        p.error(f"{args.apk} is missing: buildlock ./gradlew assembleDebug")
    password = Path(args.password_file).read_text().strip()
    args.out.mkdir(parents=True, exist_ok=True)

    warning, admin = preflight(args.server, args.user, password)
    if not args.only:  # a full run replaces the folder's pictures
        for old in [*args.out.glob("[0-9][0-9][0-9]_*.png"), args.out / "index.json"]:
            old.unlink(missing_ok=True)
    start_emulator()
    try:
        fresh_app(args)
        ui = Ui()
        rec = Recorder(ui, args.out, args.only, PLAN)
        w = Walk(ui, rec)
        w.admin, rec.warning = admin, warning
        w.writes, w.api = args.writes, api(args.server, args.user, password)
        login(w, args, password)
        for section, shots in SECTIONS:
            todo = [s for s in shots if rec.wanted(s)]
            if not todo:
                continue
            print(section.__name__[2:])
            for slug in todo:
                rec.entries.pop(slug, None)
            try:
                section(w)
                reason = "the walk did not get there"
            except Abort:
                raise
            except Exception as e:  # one broken section must not stop the run
                reason = str(e) if isinstance(e, Missing) else f"{type(e).__name__}: {e}"
                print(f"  section stopped: {reason}")
            for slug in todo:
                if slug not in rec.entries:
                    rec.missing(slug, reason)
        done = [e for e in rec.entries.values() if e["file"]]
        print(f"{len(done)} pictures, {len(rec.entries) - len(done)} missing: {args.out}/index.md")
        return 0
    finally:
        if not args.keep:
            stop_emulator()


if __name__ == "__main__":
    try:
        sys.exit(main())
    except Abort as e:
        sys.exit(str(e))
