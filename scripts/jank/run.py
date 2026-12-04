#!/usr/bin/env python3
"""
Drives Game Library on a connected emulator/phone through adb and records real frame timing per scenario.

  python3 scripts/jank/run.py --out jank-out [--trace]

Needs the app installed (benchmark or debug build: those carry the demo library). For each scenario:
`dumpsys gfxinfo <pkg> reset` before, `dumpsys gfxinfo <pkg>` + framestats after, and a screenshot. Writes
<out>/results.json and <out>/summary.md (also printed). Cold start: `am start -W` TotalTime, 3 runs.
"""
import argparse
import shutil
import json
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PKG = "com.emotionalleaves.gamelibrary"
ACT = PKG + "/.MainActivity"


def adb(*args, timeout=60, check=False, binary=False):
    try:
        r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    except subprocess.TimeoutExpired:
        print("adb timeout:", " ".join(args), flush=True)
        return b"" if binary else ""
    if check and r.returncode != 0:
        raise RuntimeError("adb %s failed: %s" % (" ".join(args), r.stderr.decode(errors="replace")))
    return r.stdout if binary else r.stdout.decode(errors="replace")


def sh(cmd, timeout=60):
    return adb("shell", cmd, timeout=timeout)


class Device:
    def __init__(self, out):
        self.out = out
        m = re.search(r"(\d+)x(\d+)", sh("wm size").split("Override size:")[-1])
        self.w, self.h = int(m.group(1)), int(m.group(2))
        dm = re.search(r"(\d+)", sh("wm density").split("Override density:")[-1])
        self.density = int(dm.group(1)) / 160.0 if dm else 2.625
        print("screen %dx%d density %.2f" % (self.w, self.h, self.density), flush=True)

    def dp(self, v):
        return int(v * self.density)

    def tap(self, x, y):
        sh("input tap %d %d" % (x, y))

    def swipe(self, x1, y1, x2, y2, ms):
        sh("input swipe %d %d %d %d %d" % (x1, y1, x2, y2, ms))

    # Vertical swipes run down the left margin (10dp in, outside every card), so a slow device that delivers the
    # finger late can never turn a fling into a tap on a card.
    def edge(self):
        return self.dp(10)

    def fling_up(self, n=1, ms=120, pause=0.9):
        for _ in range(n):
            self.swipe(self.edge(), int(self.h * 0.78), self.edge(), int(self.h * 0.28), ms)
            time.sleep(pause)

    def fling_down(self, n=1, ms=120, pause=0.9):
        for _ in range(n):
            self.swipe(self.edge(), int(self.h * 0.30), self.edge(), int(self.h * 0.80), ms)
            time.sleep(pause)

    def drag_up(self, n=1, ms=600, pause=0.5):
        """A slow finger drag (no fling): what reading a list looks like."""
        for _ in range(n):
            self.swipe(self.edge(), int(self.h * 0.72), self.edge(), int(self.h * 0.38), ms)
            time.sleep(pause)

    def nav_tab(self, i):
        """The bottom bar: five equal tabs, just above the system navigation (gesture) bar."""
        self.tap(int(self.w * (i + 0.5) / 5), self.h - self.dp(48) - self.dp(24))

    def home(self):
        """Back to Today with nothing on top (the app's own "today" shortcut), whatever happened before."""
        sh("am start -n %s --es open today" % ACT)
        time.sleep(2)

    def back(self):
        sh("input keyevent 4")

    def dump(self):
        for _ in range(3):
            o = sh("uiautomator dump --compressed /sdcard/ui.xml >/dev/null 2>&1; cat /sdcard/ui.xml", timeout=40)
            if "<hierarchy" in o:
                try:
                    return ET.fromstring(o[o.index("<?xml"):] if "<?xml" in o else o[o.index("<hierarchy"):])
                except ET.ParseError:
                    pass
            time.sleep(1)
        print("  (uiautomator dump failed)", flush=True)
        return None

    def first_tile(self, below=0.35):
        """The top-left clickable tile in the lower part of the screen (a cover in a grid)."""
        root = self.dump()
        if root is None:
            return None
        best = None
        for n in root.iter("node"):
            if n.get("clickable") != "true":
                continue
            b = re.findall(r"\d+", n.get("bounds", ""))
            if len(b) != 4:
                continue
            x1, y1, x2, y2 = map(int, b)
            if y1 < self.h * below or y2 > self.h - self.dp(90) or (x2 - x1) > self.w // 2 or (y2 - y1) < self.dp(80):
                continue
            k = (y1 // 20, x1)
            if best is None or k < best[0]:
                best = (k, ((x1 + x2) // 2, (y1 + y2) // 2))
        return best[1] if best else None

    def focus(self):
        o = sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -2")
        return " ".join(o.split())[:200]

    def find(self, text=None, desc=None, exact=False):
        root = self.dump()
        if root is None:
            return None
        best = None
        for n in root.iter("node"):
            t = n.get("text") or ""; d = n.get("content-desc") or ""
            ok = False
            if text is not None:
                ok = (t == text) if exact else (text.lower() in t.lower())
            if desc is not None and not ok:
                ok = (d == desc) if exact else (desc.lower() in d.lower())
            if ok:
                b = re.findall(r"\d+", n.get("bounds", ""))
                if len(b) == 4:
                    x1, y1, x2, y2 = map(int, b)
                    if x2 > x1 and y2 > y1 and y1 < self.h - self.dp(70):
                        best = ((x1 + x2) // 2, (y1 + y2) // 2)
                        break
        return best

    def tap_text(self, text=None, desc=None, exact=False, scroll=0, fallback=None):
        for i in range(scroll + 1):
            p = self.find(text, desc, exact)
            if p:
                self.tap(*p)
                return True
            if i < scroll:
                self.drag_up(1, ms=400, pause=0.8)
        if fallback:
            print("  (not found: %s / %s, tapping fallback %s)" % (text, desc, fallback), flush=True)
            self.tap(*fallback)
            return True
        print("  (not found: %s / %s)" % (text, desc), flush=True)
        self.save_dump("notfound_%s" % re.sub(r"\W", "_", str(text or desc)))
        return False

    def save_dump(self, name):
        o = sh("cat /sdcard/ui.xml")
        with open(os.path.join(self.out, "shots", name + ".xml"), "w") as f:
            f.write(o)

    def shot(self, name):
        data = adb("exec-out", "screencap -p", binary=True, timeout=30)
        if data:
            with open(os.path.join(self.out, "shots", name + ".png"), "wb") as f:
                f.write(data)


GFX_KEYS = {
    "frames": r"Total frames rendered:\s*(\d+)",
    "janky": r"Janky frames:\s*(\d+)",
    "janky_pct": r"Janky frames:\s*\d+\s*\(([\d.]+)%\)",
    "janky_legacy_pct": r"Janky frames \(legacy\):\s*\d+\s*\(([\d.]+)%\)",
    "p50": r"^50th percentile:\s*(\d+)ms",
    "p90": r"^90th percentile:\s*(\d+)ms",
    "p95": r"^95th percentile:\s*(\d+)ms",
    "p99": r"^99th percentile:\s*(\d+)ms",
    "gpu_p50": r"50th gpu percentile:\s*(\d+)ms",
    "gpu_p90": r"90th gpu percentile:\s*(\d+)ms",
    "gpu_p99": r"99th gpu percentile:\s*(\d+)ms",
    "missed_vsync": r"Number Missed Vsync:\s*(\d+)",
    "slow_ui": r"Number Slow UI thread:\s*(\d+)",
    "slow_bitmap": r"Number Slow bitmap uploads:\s*(\d+)",
    "slow_draw": r"Number Slow issue draw commands:\s*(\d+)",
    "deadline_missed": r"Number Frame deadline missed:\s*(\d+)",
}


def parse_gfx(text):
    # Only the app's own process section (the first "Stats since" block).
    out = {}
    for k, pat in GFX_KEYS.items():
        m = re.search(pat, text, re.M)
        if m:
            out[k] = float(m.group(1)) if "." in m.group(1) else int(m.group(1))
    return out


def parse_framestats(text):
    """Per-frame durations (ms) from the PROFILEDATA blocks: FrameCompleted - IntendedVsync, and the UI thread part."""
    frames = []
    for block in re.findall(r"---PROFILEDATA---\n(.*?)---PROFILEDATA---", text, re.S):
        lines = block.strip().splitlines()
        if not lines:
            continue
        hdr = lines[0].rstrip(",").split(",")
        try:
            i_flags = hdr.index("Flags"); i_iv = hdr.index("IntendedVsync"); i_done = hdr.index("FrameCompleted")
            i_hs = hdr.index("HandleInputStart"); i_dd = hdr.index("DrawStart") if "DrawStart" in hdr else None
            i_sync = hdr.index("SyncStart")
        except ValueError:
            continue
        for ln in lines[1:]:
            c = ln.rstrip(",").split(",")
            if len(c) < len(hdr):
                continue
            try:
                if int(c[i_flags]) != 0:
                    continue
                iv = int(c[i_iv]); done = int(c[i_done])
                total = (done - iv) / 1e6
                ui = (int(c[i_sync]) - iv) / 1e6
                if 0 < total < 5000:
                    frames.append((total, ui))
            except ValueError:
                continue
    return frames


def median(xs):
    xs = sorted(x for x in xs if x)
    return xs[len(xs) // 2] if xs else None


def pct(vals, p):
    if not vals:
        return None
    s = sorted(vals)
    k = min(len(s) - 1, max(0, int(round(p / 100.0 * (len(s) - 1)))))
    return round(s[k], 1)


def alive():
    return "ok" in adb("shell", "echo ok", timeout=20)


class Run:
    def __init__(self, dev, out):
        self.dev = dev; self.out = out; self.results = {}; self.order = []

    def scenario(self, name, fn, settle=1.2, setup=None):
        print("== %s" % name, flush=True)
        if getattr(self, "dead", False) or not alive():
            self.dead = True
            print("  emulator not responding: skipped", flush=True)
            self.results[name] = {"skipped": "emulator not responding"}; self.order.append(name)
            return
        if setup:
            try:
                setup()
            except Exception as e:
                print("  setup error: %r" % e, flush=True)
            time.sleep(0.8)
        sh("dumpsys gfxinfo %s reset" % PKG)
        t0 = time.time()
        try:
            fn()
        except Exception as e:  # keep going: a missing button shouldn't lose the other numbers
            print("  scenario error: %r" % e, flush=True)
        time.sleep(settle)
        gfx = sh("dumpsys gfxinfo %s" % PKG)
        fs = sh("dumpsys gfxinfo %s framestats" % PKG)
        with open(os.path.join(self.out, "gfx", name + ".txt"), "w") as f:
            f.write(gfx)
        with open(os.path.join(self.out, "gfx", name + "_framestats.txt"), "w") as f:
            f.write(fs)
        r = parse_gfx(gfx)
        fr = parse_framestats(fs)
        if fr:
            tot = [a for a, _ in fr]; ui = [b for _, b in fr]
            r["fs_frames"] = len(fr)
            r["fs_p50"] = pct(tot, 50); r["fs_p90"] = pct(tot, 90); r["fs_p99"] = pct(tot, 99)
            r["fs_ui_p50"] = pct(ui, 50); r["fs_ui_p90"] = pct(ui, 90); r["fs_ui_p99"] = pct(ui, 99)
            r["fs_over_16"] = sum(1 for t in tot if t > 16.7)
            r["fs_over_33"] = sum(1 for t in tot if t > 33.4)
        r["seconds"] = round(time.time() - t0, 1)
        f = self.dev.focus()
        if PKG not in f:
            r["focus_lost"] = f
            print("  !! focus not on the app: %s" % f, flush=True)
            # Keep whatever explains it, then carry on with the app open again.
            crash = adb("logcat", "-d", "-b", "crash", timeout=30)
            with open(os.path.join(self.out, "crash_%s.txt" % name), "w") as fh:
                fh.write(crash)
            print(crash[-3000:], flush=True)
            launch(); time.sleep(4)
        self.results[name] = r; self.order.append(name)
        self.dev.shot(name)
        print("   %s" % json.dumps(r), flush=True)


def launch(wait=True):
    o = adb("shell", "am start -W -n %s" % ACT, timeout=90)
    m = re.search(r"TotalTime:\s*(\d+)", o)
    return int(m.group(1)) if m else None


def fully_drawn():
    """The last "Fully drawn" time (ms) the system logged for the app (it reports when Today has your library)."""
    o = adb("logcat", "-d", "-s", "ActivityTaskManager:I", timeout=30)
    ms = None
    for m in re.finditer(r"Fully drawn %s/\.MainActivity: \+(?:(\d+)s)?(\d+)ms" % re.escape(PKG), o):
        ms = int(m.group(1) or 0) * 1000 + int(m.group(2))
    return ms


def cold_start(trace_to=None, perf_to=None):
    """One cold start: (TotalTime, fully drawn) in ms. Optionally a perfetto trace and/or a simpleperf profile of it."""
    sh("am force-stop %s" % PKG); time.sleep(2)
    adb("logcat", "-c")
    tp = pp = None
    if trace_to:
        sh("rm -f /data/misc/perfetto-traces/cold.pftrace")
        tp = subprocess.Popen(["adb", "shell", "perfetto -o /data/misc/perfetto-traces/cold.pftrace -t 9s -b 96mb "
                               "sched freq idle gfx view am wm dalvik binder_driver res input ss aidl --app %s" % PKG])
        time.sleep(2.5)
    if perf_to:
        sh("rm -f /data/local/tmp/cold.data")
        pp = subprocess.Popen(["adb", "shell", "simpleperf record --app %s -g -f 1500 --duration 7 -o /data/local/tmp/cold.data" % PKG])
        time.sleep(2.5)
    t = launch()
    time.sleep(6)
    fd = fully_drawn()
    if tp:
        try:
            tp.wait(timeout=60)
        except subprocess.TimeoutExpired:
            tp.kill()
        adb("pull", "/data/misc/perfetto-traces/cold.pftrace", trace_to, timeout=120)
    if pp:
        try:
            pp.wait(timeout=60)
        except subprocess.TimeoutExpired:
            pp.kill()
        sh("simpleperf report -i /data/local/tmp/cold.data --children --sort comm,symbol --percent-limit 0.5 -o /data/local/tmp/cold_report.txt", timeout=240)
        sh("simpleperf report -i /data/local/tmp/cold.data --sort comm,symbol --percent-limit 0.3 -o /data/local/tmp/cold_self.txt", timeout=240)
        adb("pull", "/data/local/tmp/cold_report.txt", perf_to + "_children.txt", timeout=60)
        adb("pull", "/data/local/tmp/cold_self.txt", perf_to + "_self.txt", timeout=60)
    return t, fd


def sf_layers(out, name):
    """Where SurfaceFlinger puts the app's layers (the trailer's SurfaceView: position, crop, scale)."""
    o = sh("dumpsys SurfaceFlinger --list; dumpsys SurfaceFlinger | grep -B2 -A22 'SurfaceView'", timeout=60)
    with open(os.path.join(out, "shots", name + "_sf.txt"), "w") as f:
        f.write(o)


def visual(dev, out):
    """Trailers, looked at: playing on Today and on a game page, scrolled, and through screen changes (animations
    slowed 6x so screenshots land mid-transition)."""
    print("== visual", flush=True)
    sh("cmd statusbar collapse"); time.sleep(0.5)
    sh("am force-stop %s" % PKG); time.sleep(1)   # no measurement switches left over from an A/B pass
    launch(); time.sleep(3)
    dev.home(); time.sleep(10)
    dev.shot("v1_today_playing"); sf_layers(out, "v1_today_playing")
    dev.swipe(dev.edge(), int(dev.h * 0.60), dev.edge(), int(dev.h * 0.45), 700); time.sleep(0.3)
    dev.shot("v2_today_scrolled_a"); time.sleep(2.5)
    dev.shot("v2_today_scrolled_b"); sf_layers(out, "v2_today_scrolled_b")
    dev.fling_down(1, pause=4)
    sh("settings put global window_animation_scale 6; settings put global transition_animation_scale 6; settings put global animator_duration_scale 6")
    try:
        time.sleep(1)
        p = dev.find(desc="Open ")
        dev.tap(*(p or (dev.w // 2, dev.dp(200))))
        for i in range(4):
            dev.shot("v3_open_%d" % i)
        time.sleep(12)
        dev.shot("v4_game_playing"); sf_layers(out, "v4_game_playing")
        dev.back()
        for i in range(4):
            dev.shot("v5_back_%d" % i)
        time.sleep(12)
        dev.shot("v6_today_again")
        dev.nav_tab(1)
        for i in range(3):
            dev.shot("v7_tab_%d" % i)
        time.sleep(3)
    finally:
        sh("settings put global window_animation_scale 1; settings put global transition_animation_scale 1; settings put global animator_duration_scale 1")


def prepare_apk(path):
    """Installs [path] over the app (its data stays), with the compile state a release install reaches."""
    print(adb("install", "-r", "-g", path, timeout=240), flush=True)
    sh("am force-stop %s" % PKG)
    launch(); time.sleep(5)
    print(sh("am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE %s/androidx.profileinstaller.ProfileInstallReceiver" % PKG), flush=True)
    time.sleep(3)
    sh("am force-stop %s" % PKG)
    print(sh("cmd package compile -f -m speed-profile %s" % PKG, timeout=300), flush=True)
    print(sh("dumpsys package dexopt | grep -A3 '\\[%s\\]'" % PKG), flush=True)
    launch(); time.sleep(5)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="jank-out")
    ap.add_argument("--trace", action="store_true", help="also record a perfetto trace of the Library fling")
    ap.add_argument("--label", default="")
    ap.add_argument("--size", default="720x1600", help="wm size for the run ('' keeps the device's own)")
    ap.add_argument("--density", default="280")
    ap.add_argument("--ab", default="calm:set=calm_visuals=true", help="A/B passes, see below; '' to skip")
    ap.add_argument("--apk", default="app-under-test.apk", help="the APK under test (reinstalled after --base-apk)")
    ap.add_argument("--base-apk", default="", help="an older build: cold starts of both, side by side, at the end")
    ap.add_argument("--visual", action="store_true", help="screen recordings of trailers and screen changes (contact sheets)")
    a = ap.parse_args()
    for d in ("shots", "gfx", "traces"):
        os.makedirs(os.path.join(a.out, d), exist_ok=True)
    # The system finishes its own start-up work first (a busy system shows "isn't responding" dialogs that eat taps).
    sh("settings put global hide_error_dialogs 1")
    sh("settings put global window_animation_scale 1; settings put global transition_animation_scale 1; settings put global animator_duration_scale 1")
    sh("svc power stayon true; input keyevent 224; wm dismiss-keyguard")
    if a.size:
        sh("wm size %s; wm density %s" % (a.size, a.density))
    print("letting the system settle...", flush=True)
    time.sleep(60)
    sh("input keyevent 3")
    dev = Device(a.out)
    sh("pm grant %s android.permission.POST_NOTIFICATIONS" % PKG)

    # 1. Seed the demo library (debug/benchmark builds only), let the first launch settle its one-time work.
    sh("am force-stop %s" % PKG)
    print("seeding:", adb("shell", "am start -W -n %s --ez gl_demo true" % ACT, timeout=180), flush=True)
    time.sleep(12)
    dev.shot("00_seeded")
    # Release-like compile state: the baseline profile installed (as profileinstaller does) and compiled.
    print(sh("am broadcast -a androidx.profileinstaller.action.INSTALL_PROFILE %s/androidx.profileinstaller.ProfileInstallReceiver" % PKG), flush=True)
    time.sleep(3)
    sh("am force-stop %s" % PKG)
    print(sh("cmd package compile -f -m speed-profile %s" % PKG, timeout=300), flush=True)

    # Warm the cover cache once (what a returning user has): scroll Today, the Library shelves and the grid.
    launch(); time.sleep(6)
    dev.fling_up(4, pause=1.2); dev.fling_down(4, pause=0.6)
    dev.nav_tab(1); time.sleep(3)
    dev.fling_up(8, pause=1.2); dev.fling_down(8, pause=0.4)
    dev.tap_text(text="Grid", exact=True); time.sleep(2)
    dev.fling_up(10, pause=1.2); dev.fling_down(10, pause=0.4)
    dev.tap_text(text="Shelf", exact=True); time.sleep(1)
    dev.nav_tab(0); time.sleep(1)

    # 2. Cold start, 3 runs.
    cold = []; drawn = []
    for i in range(3):
        t, fd = cold_start(); cold.append(t); drawn.append(fd)
        print("cold start %d: %s ms (fully drawn %s ms)" % (i + 1, t, fd), flush=True)
    run = Run(dev, a.out)
    run.results["cold_start"] = {"runs_ms": cold, "median_ms": median(cold), "fully_drawn_ms": drawn, "fully_drawn_median_ms": median(drawn)}
    dev.shot("01_cold_start")
    time.sleep(3)

    # What matters most first (the emulator has been seen to hang for good with a video playing; whatever ran before
    # that is kept): cold starts side by side, then the look of the trailers, then the frame timing passes.
    if a.base_apk:
        # Cold start, the older build and this one side by side (same emulator, same data, same compile state).
        cmp = {}
        for tag, path in (("base", a.base_apk), ("test", a.apk)):
            prepare_apk(path)
            ts = []; fds = []
            cold_start(trace_to=os.path.join(a.out, "traces", "cold_%s.pftrace" % tag),
                       perf_to=os.path.join(a.out, "traces", "cold_%s_simpleperf" % tag) if tag == "test" else None)
            for i in range(5):
                t, fd = cold_start(); ts.append(t); fds.append(fd)
                print("%s cold start %d: %s ms (fully drawn %s ms)" % (tag, i + 1, t, fd), flush=True)
            cmp[tag] = {"runs_ms": ts, "median_ms": median(ts), "fully_drawn_ms": fds, "fully_drawn_median_ms": median(fds)}
        run.results["cold_compare"] = cmp
    elif a.trace:
        cold_start(trace_to=os.path.join(a.out, "traces", "cold_test.pftrace"), perf_to=os.path.join(a.out, "traces", "cold_test_simpleperf"))

    if a.visual:
        try:
            visual(dev, a.out)
        except Exception as e:  # never lose the rest of the run to the pictures
            print("visual failed: %r" % e, flush=True)


    def today_scroll():
        dev.fling_up(5); dev.fling_down(5); dev.drag_up(3); dev.fling_down(2)

    def shelf():
        dev.fling_up(6); dev.fling_down(6)
        # Sideways through the first shelf row (slowish, so a late finger is still a swipe).
        y = int(dev.h * 0.40)
        for _ in range(3):
            dev.swipe(int(dev.w * 0.85), y, int(dev.w * 0.15), y, 220); time.sleep(0.8)

    def to_library():
        dev.home(); dev.nav_tab(1); time.sleep(2.5)

    def game_page_scroll():
        dev.fling_up(3); dev.fling_down(3)
        y = int(dev.h * 0.65)
        for _ in range(2):
            dev.swipe(int(dev.w * 0.85), y, int(dev.w * 0.15), y, 220); time.sleep(1.0)
        for _ in range(2):
            dev.swipe(int(dev.w * 0.15), y, int(dev.w * 0.85), y, 220); time.sleep(1.0)
        dev.fling_up(2); dev.fling_down(2)

    def open_first_game():
        to_library(); time.sleep(1)
        p = dev.first_tile()
        dev.tap(*(p or (dev.dp(16 + 52), int(dev.h * 0.45))))
        time.sleep(3.5)

    def main_pass(tag=""):
        run.scenario(tag + "today_idle", lambda: time.sleep(5), setup=lambda: (dev.home(), time.sleep(2)))
        run.scenario(tag + "today_scroll", today_scroll, setup=dev.home)
        run.scenario(tag + "library_open", lambda: (dev.nav_tab(1), time.sleep(2.5)), setup=dev.home)
        run.scenario(tag + "library_shelf_fling", shelf, setup=to_library)
        run.scenario(tag + "game_page_scroll", game_page_scroll, setup=open_first_game)
        run.scenario(tag + "game_page_back", lambda: (dev.back(), time.sleep(2.5)))

    main_pass()

    def set_view(names):
        """The Library's view: a chip (older layout) or the View menu (newer)."""
        for n in names:
            p = dev.find(text=n, exact=True)
            if p:
                dev.tap(*p); return True
        if dev.tap_text(desc="View:"):
            time.sleep(1.2)
            for n in names:
                p = dev.find(text=n, exact=True)
                if p:
                    dev.tap(*p); return True
            dev.back()
        dev.save_dump("library_no_view_%s" % names[0])
        return False

    def grid_setup():
        to_library()
        set_view(["Grid"])
        time.sleep(2.5)
    run.scenario("library_grid_fling", lambda: (dev.fling_up(8), dev.fling_down(8)), setup=grid_setup)
    run.results["library_grid_fling"]["note"] = "grid view"

    def open_game():
        p = dev.first_tile()
        dev.tap(*(p or (dev.dp(16 + 52), int(dev.h * 0.45))))
        time.sleep(3)
    def back_to_shelf():
        # The Library remembers its view: back to the shelves for every later pass (after the game page has been measured).
        to_library(); set_view(["Shelves", "Shelf"]); time.sleep(1)
    run.scenario("game_open", open_game, setup=lambda: (dev.fling_down(4, pause=0.3), time.sleep(1)), settle=0.5)

    def game_scroll():
        dev.fling_up(3); dev.fling_down(3)
        for t in ("Achievements", "News", "Notes", "Overview"):
            dev.tap_text(text=t, exact=True); time.sleep(1.2)
        dev.fling_up(2); dev.fling_down(2)
        y = int(dev.h * 0.65)
        for _ in range(2):
            dev.swipe(int(dev.w * 0.85), y, int(dev.w * 0.15), y, 220); time.sleep(1.0)
        for _ in range(2):
            dev.swipe(int(dev.w * 0.15), y, int(dev.w * 0.85), y, 220); time.sleep(1.0)
    run.scenario("game_tabs_scroll", game_scroll)
    run.scenario("game_back", lambda: (dev.back(), time.sleep(2.5)))

    def insights_open():
        dev.tap_text(text="Insights", scroll=6); time.sleep(3)
    back_to_shelf()
    run.scenario("insights_open", insights_open, setup=lambda: (dev.home(), dev.nav_tab(3), time.sleep(2.5)))
    run.scenario("insights_scroll", lambda: (dev.fling_up(6), dev.fling_down(6)))

    def search():
        dev.tap_text(desc="Search everything", fallback=(dev.w - dev.dp(40), dev.dp(80))); time.sleep(2.5)
        sh("input text st"); time.sleep(1.5)
        sh("input text ar"); time.sleep(1.5)
        sh("input keyevent 67"); sh("input keyevent 67"); sh("input keyevent 67"); time.sleep(1)
        sh("input text hades"); time.sleep(2)
        sh("input keyevent 111"); time.sleep(1)
        dev.fling_up(2); dev.fling_down(2)
    run.scenario("search_type", search, setup=dev.home)

    # Control: the same kind of fling in the system Settings app, so the emulator's own speed is on record.
    def control():
        sh("am start -W -a android.settings.SETTINGS", timeout=60); time.sleep(3)
        sh("dumpsys gfxinfo com.android.settings reset")
        dev.fling_up(4); dev.fling_down(4)
        time.sleep(1)
        g = sh("dumpsys gfxinfo com.android.settings")
        with open(os.path.join(a.out, "gfx", "control_settings.txt"), "w") as f:
            f.write(g)
        r = parse_gfx(g); r["control"] = True
        run.results["control_settings_fling"] = r; run.order.append("control_settings_fling")
        dev.shot("control_settings")
        print("== control_settings_fling\n   %s" % json.dumps(r), flush=True)
        sh("input keyevent 3"); time.sleep(1)
    control()

    # A/B passes: "name:set=k=v,k2=v2:off=knob1,knob2;name2:..." (set: saved settings, undone afterwards; off: the
    # debug-only measurement switches in PerfKnobs, gone when the process ends).
    for spec in [x for x in a.ab.split(";") if x.strip()]:
        parts = spec.split(":")
        name = parts[0]; sets = ""; offs = ""
        for p_ in parts[1:]:
            if p_.startswith("set="): sets = p_[4:]
            if p_.startswith("off="): offs = p_[4:]
        sh("am force-stop %s" % PKG)
        extra = " --ez gl_demo true" + (" --es gl_set %s" % sets if sets else "") + (" --es gl_off %s" % offs if offs else "")
        adb("shell", "am start -W -n %s%s" % (ACT, extra), timeout=90)
        time.sleep(5)
        main_pass(name + "_")
        undo = ",".join(kv.split("=")[0] + "=false" for kv in sets.split(",") if kv.endswith("=true"))
        if undo:
            sh("am force-stop %s" % PKG)
            adb("shell", "am start -W -n %s --ez gl_demo true --es gl_set %s" % (ACT, undo), timeout=90)
            time.sleep(3)
    run.results["ab_settings"] = a.ab

    if a.trace:
        # Perfetto traces (with the app's own trace sections) of a Library fling and of Today's scroll with its trailer,
        # in a fresh process (no measurement switches left over from an A/B pass).
        def traced(name, actions, secs=14):
            sh("rm -f /data/misc/perfetto-traces/t.pftrace")
            p = subprocess.Popen(["adb", "shell", "perfetto -o /data/misc/perfetto-traces/t.pftrace -t %ds -b 64mb sched freq gfx view am wm input dalvik binder_driver --app %s" % (secs, PKG)])
            time.sleep(2)
            actions()
            try:
                p.wait(timeout=60)
            except subprocess.TimeoutExpired:
                p.kill()
            adb("pull", "/data/misc/perfetto-traces/t.pftrace", os.path.join(a.out, "traces", name + ".pftrace"), timeout=120)
        sh("am force-stop %s" % PKG); launch(); time.sleep(4)
        dev.home(); dev.nav_tab(1); time.sleep(2)
        traced("library_fling", lambda: (dev.fling_up(5), dev.fling_down(5)))
        dev.home(); time.sleep(9)
        traced("today_scroll", today_scroll, secs=24)
        sh("cmd statusbar collapse")

    sh("dumpsys meminfo %s > /sdcard/meminfo.txt" % PKG)
    adb("pull", "/sdcard/meminfo.txt", os.path.join(a.out, "meminfo.txt"))

    with open(os.path.join(a.out, "results.json"), "w") as f:
        json.dump({"label": a.label, "order": run.order, "results": run.results}, f, indent=1)
    md = summary(a.label, run)
    with open(os.path.join(a.out, "summary.md"), "w") as f:
        f.write(md)
    print(md, flush=True)


def summary(label, run):
    c = run.results.get("cold_start", {})
    lines = ["# Game Library frame timing %s" % label, "",
             "Cold start (am start -W TotalTime): %s ms (median %s ms); fully drawn (Today has the library): %s (median %s ms)" % (
                 c.get("runs_ms"), c.get("median_ms"), c.get("fully_drawn_ms"), c.get("fully_drawn_median_ms")), "",
             "| scenario | frames | janky % | p50 | p90 | p95 | p99 | framestats p50/p90/p99 (UI p90) | >16ms | >33ms |",
             "|---|---|---|---|---|---|---|---|---|---|"]
    if run.results.get("ab_settings"):
        lines.insert(3, "A/B passes (prefixed rows): %s" % run.results["ab_settings"])
        lines.insert(4, "")
    for n in run.order:
        r = run.results[n]
        lines.append("| %s | %s | %s | %s | %s | %s | %s | %s/%s/%s (%s) | %s | %s |" % (
            n, r.get("frames"), r.get("janky_pct"), r.get("p50"), r.get("p90"), r.get("p95"), r.get("p99"),
            r.get("fs_p50"), r.get("fs_p90"), r.get("fs_p99"), r.get("fs_ui_p90"), r.get("fs_over_16"), r.get("fs_over_33")))
    cc = run.results.get("cold_compare")
    if cc:
        lines += ["", "Cold start, side by side (5 each, after one traced start):", "", "| build | TotalTime runs | median | fully drawn runs | median |", "|---|---|---|---|---|"]
        for tag, r in cc.items():
            lines.append("| %s | %s | %s | %s | %s |" % (tag, r["runs_ms"], r["median_ms"], r["fully_drawn_ms"], r["fully_drawn_median_ms"]))
    return "\n".join(lines) + "\n"


if __name__ == "__main__":
    sys.exit(main())
