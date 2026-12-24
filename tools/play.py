"""Plays the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The pushes made are read back from the app's own save, so a touch that only looks right does not pass.
What lies where is read from what the game tells a screen reader, and where everything should come to lie after a push is worked out here again.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.ssukssuk.debug"; D = 2.625
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def steps(): m = re.search(r'name="log">([^<]*)<', save()); return [s for s in (m[1] if m else "").split(",") if s]
def number(): m = re.search(r'name="patch" value="(\d+)"', save()); return int(m[1]) if m else 1
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def drag(a, b, ms=260): sh(f"input swipe {int(a[0])} {int(a[1])} {int(b[0])} {int(b[1])} {ms}"); time.sleep(.5)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.7)
def check(ok, what, seconds=6):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save a moment after the screen shows the change,
    and on a slow emulator that moment can outlast the pause after a tap."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok: shot("failed"); raise SystemExit(what)
def wait(f, seconds=4):
    """What f gives, asked again for a few seconds while it gives nothing: the save and the screen reader's tree both lag a little behind a touch."""
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def press(p, done, what, seconds=8):
    """Taps p and waits for done. The emulator now and then loses a tap while the game is still warming up: it is then tapped once more, and that is said."""
    tap(p)
    if not wait(done, seconds): print("a second tap for:", what, flush=True); tap(p)
    check(done, what, seconds)
BULB = "하나 밀어 주기"; W = 1080; bar, gap = 60 * D, 20 * D; top, low = 128, 63
def measure(xml):
    """Where things are is taken from the game's own screen: the bars of the emulator are not always there, and then everything lies a little lower."""
    global top, low, H, bulb, again
    b = re.search(rf'content-desc="{BULB}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml); t = re.search(r'text="\d+번째 [^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if b and t and abs((int(b[1]) + int(b[3])) / 2 - (W - 40 * D)) < 4:
        low = round(2400 - 30 * D - (int(b[2]) + int(b[4])) / 2); top = round((int(t[2]) + int(t[4])) / 2 - 30 * D)
    H = 2400 - top - low; bulb = (W - 16 * D - 24 * D, 2400 - low - 30 * D); again = (bulb[0] - 48 * D, bulb[1])
    print("bars", top, low, flush=True)
def start(n=None):
    sh(f"am force-stop {PKG}")
    if n:
        xml = f'<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map><int name="patch" value="{n}" /></map>'
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.ssukssuk.ui.MainActivity"); began = time.time()
    while "번째 화단" not in screen():
        if time.time() - began > 40: check(False, "the game came up")
    time.sleep(1); measure(screen())

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps, and a touch or a save can then come seconds late.
    The game is started once the processors are mostly idle; after `limit` seconds it is started anyway. How idle they were is said either way."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)
settle(); start()



NAMES = ["", "씨앗", "새싹", "잎", "꽃봉오리", "꽃", "열매", "나무", "큰 나무"]; ROCK = 99; LETTERS = "urdl"
def moves(): m = re.search(r'name="log">([^<]*)<', save()); return m[1] if m else ""
def patch(xml=None):
    """The patch as the screen tells it: its side, the size of what lies on every cell (0 for none, 99 for the rock), and the box of every cell. None once it is done."""
    xml = xml or screen()
    m = re.search(r'content-desc="\d+번째 화단, 가로세로 (\d+)칸', xml)
    if not m: return None
    side = int(m[1]); on, boxes = {}, {}
    for k in re.finditer(r'content-desc="(\d+)행 (\d+)열 (씨앗|새싹|잎|꽃봉오리|꽃|열매|나무|큰 나무|빈 칸|돌)"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml):
        cell = (int(k[1]) - 1) * side + int(k[2]) - 1
        on[cell] = 0 if k[3] == "빈 칸" else ROCK if k[3] == "돌" else NAMES.index(k[3]); boxes[cell] = tuple(int(k[i]) for i in (4, 5, 6, 7))
    return (side, [on[c] for c in range(side * side)], boxes) if len(on) == side * side else None
def lines(side, way): return [[{0: i * side + k, 2: (side - 1 - i) * side + k, 3: k * side + i, 1: k * side + side - 1 - i}[way] for i in range(side)] for k in range(side)]
def slid(line):
    """One line pushed toward its first cell, worked out here: runs between rocks close up, and two of a size that come to lie together become one of the next, each only once."""
    out, run, length = [], [], 0
    def close():
        made, i = [], 0
        while i < len(run):
            if i + 1 < len(run) and run[i] == run[i + 1] and run[i] < 8: made.append(run[i] + 1); i += 2
            else: made.append(run[i]); i += 1
        out.extend(made + [0] * (length - len(made))); run.clear()
    for s in line:
        if s == ROCK: close(); out.append(ROCK); length = 0
        else:
            length += 1
            if s: run.append(s)
    close(); return out
def after(side, on, way):
    want = list(on)
    for line in lines(side, way):
        for cell, s in zip(line, slid([on[c] for c in line])): want[cell] = s
    return want
def swipe(way, boxes):
    """A stroke across the middle of the bed, as long as a cell and a half."""
    xs = [b[0] for b in boxes.values()] + [b[2] for b in boxes.values()]; ys = [b[1] for b in boxes.values()] + [b[3] for b in boxes.values()]
    cx, cy = (min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2; far = (max(xs) - min(xs)) / 3; dx, dy = ((0, -1), (1, 0), (0, 1), (-1, 0))[way]
    drag((cx, cy), (cx + dx * far, cy + dy * far), 160)
def pushed(on, side, way, log, what):
    """Makes a push by a stroke and checks it: the save has its letter, and the patch lies as worked out here, with one seed or sprout more on a cell that was empty."""
    want = after(side, on, way); swipe(way, cells)
    check(lambda: moves() == log + LETTERS[way], f"{what}: the push {LETTERS[way]} was written down", 10)
    end = time.time() + 10; got = None
    while time.time() < end:
        xml = screen(); p = patch(xml)
        if p is None and "다음 화단으로" in xml: return None   # what the patch asked for has grown
        if p and p[1] != on: got = p[1]; break
        time.sleep(.4)
    check(got is not None, f"{what}: the patch tells of the push")
    new = [c for c in range(side * side) if got[c] != want[c]]
    check(len(new) == 1 and want[new[0]] == 0 and got[new[0]] in (1, 2), f"{what}: everything lies as worked out here, and one {NAMES[got[new[0]]] if len(new) == 1 else '?'} came up on a cell that was empty")
    return got

shot("1-start")
p = wait(patch, 10); check(p is not None, "the patch tells a screen reader what lies on every cell")
side, first, cells = p
check(side == 4 and first.count(1) == 2 and first.count(0) == 14, "the first patch is four by four with two seeds")
can = [w for w in range(4) if after(side, first, w) != first]; still = [w for w in range(4) if w not in can]
check(len(can) >= 2, f"worked out here, pushes {''.join(LETTERS[w] for w in can)} move something and {''.join(LETTERS[w] for w in still) or 'none'} do not")
if still:
    swipe(still[0], cells); time.sleep(1.5); check(moves() == "" and patch()[1] == first, f"a push {LETTERS[still[0]]} that moves nothing changed nothing")
else: print("every push moves something on the first patch: a push that does nothing was not tried", flush=True)
way = can[0]; second = pushed(first, side, way, "", "the first push")
press(again, lambda: moves() == "", "the button took the push back")
check(lambda: (patch() or [0, 0])[1] == first, "and the two seeds lie as at the start", 10)
again2 = pushed(first, side, way, "", "the same push again"); check(again2 == second, "and it gave the same patch as before")
start(); check(lambda: moves() == LETTERS[way] and (patch() or [0, 0])[1] == second, "the patch is as it was after a restart", 10)
# Ten more pushes by strokes, each a way that moves something, each checked against what is worked out here.
on = second
for turn in range(10):
    ways = [w for w in range(4) if after(side, on, w) != on]
    check(bool(ways), "there is a push that moves something")
    on = pushed(on, side, ways[turn % len(ways)], moves(), f"push {turn + 2}")
    if on is None: break
    if turn == 5: shot("2-growing")
def helped(times, what):
    """Presses help so many times, each press waiting for its push to be written down. Stops when what the patch asked for has grown."""
    for k in range(times):
        if "다음 화단으로" in screen(): return k
        n = len(moves()); press(bulb, lambda: len(moves()) > n or "다음 화단으로" in screen(), f"{what}: help made push {k + 1}", 10)
    return times
helped(80, "patch 1")
check(lambda: "다음 화단으로" in screen() and "꽃봉오리가 자랐어요" in screen(), "a bud grew on the first patch, and the game says so", 10)
time.sleep(2); shot("3-done")
tap((540, 2400 - low - 24 * D - 28 * D)); time.sleep(1.5); check(lambda: number() == 2, "the next patch came")

for n in (2, 8, 12, 16, 20):
    start(n); p = wait(patch, 10); check(p is not None, f"patch {n} tells what lies on it")
    rock = [c for c, s in enumerate(p[1]) if s == ROCK]
    check(p[0] == (5 if n in (12, 16, 20) else 4) and len(rock) == (1 if n in (8, 20) else 0), f"patch {n} is {p[0]} across" + (f" with a rock on cell {rock[0]}" if rock else ""))
    helped(9, f"patch {n}"); time.sleep(.8)
    if rock: check(lambda: (lambda q: q is None or [c for c, s in enumerate(q[1]) if s == ROCK] == rock)(patch()), "the rock lies where it lay")
    shot(f"patch-{n:02d}")
# Help alone grows what a patch asks for.
start(5); made = helped(150, "patch 5")
check(lambda: "다음 화단으로" in screen() and "열매가 자랐어요" in screen(), f"help alone grew a fruit on patch 5 in {made} pushes", 10)
shot("patch-05-done")
start(14); tap((1080 - 8 * D - 24 * D, top + 30 * D)); time.sleep(6); shot("4-album")
for size in ("2400x1080", "1080x420", "420x1080"):  # a phone on its side, and a sliver of a split screen both ways
    sh(f"wm size {size}"); time.sleep(3); start(21); shot(f"size-{size}")
    w, h = map(int, size.split("x"))
    for x, y in ((.3, .6), (.7, .8), (.5, .5), (.2, .5)): tap((x * w, y * h))
sh("wm size reset"); time.sleep(3); start(23)
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 45 --pct-motion 45 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Ssukssuk:W")[-300:])
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.ssukssuk/.ui.MainActivity")
check(lambda: "com.jeiel85.ssukssuk/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("5-release")
