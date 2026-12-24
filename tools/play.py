"""Flies the game by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
A finger held down is `input swipe` from a point to the same point for some time. How a flight goes is read from what the screen tells a screen reader
("2번째 밤, 별 7/29, 멈춤") and from the app's own save (which night is next, the most stars of each night flown).
The script does not know where the stars hang, so it does not expect a number of them: it checks that the screen and the save agree, and that the best is kept.
"""
import re, subprocess, sys, time
from pathlib import Path

DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
PKG = "com.jeiel85.dungsil.debug"
OUT.mkdir(parents=True, exist_ok=True)

def adb(*a, raw=False, wait=240):
    # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
    try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
    except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
    return r if raw else r.decode("utf-8", "replace")
def sh(c): return adb("shell", c)
def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true")
def screen(tries=3):
    xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
    # Another app of the emulator that hangs puts its dialog over the game: it is told to wait, and the screen is read again.
    m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
    if not m or not tries: return xml
    x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1)
    return screen(tries - 1)
def tap(p): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(.6)
def check(ok, what, seconds=8):
    """ok may be a function: it is then asked again for a few seconds. The game writes its save at once, but pieces take a moment to walk and the computer takes its time."""
    if callable(ok):
        end = time.time() + seconds; good = ok()
        while not good and time.time() < end: time.sleep(.5); good = ok()
        ok = good
    print("ok" if ok else "FAILED", what, flush=True)
    if not ok:
        shot("failed"); xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
        print("on the screen:", re.findall(r'(?:text|content-desc)="([^"]+)"', xml)[:40], "| saved:", book(), flush=True)
        raise SystemExit(what)
def wait(f, seconds=8):
    end = time.time() + seconds; v = f()
    while not v and time.time() < end: time.sleep(.5); v = f()
    return v
def box(words, xml=None):
    """Where the thing on the screen is that says exactly these words, or None."""
    m = re.search(rf'(?:text|content-desc)="{re.escape(words)}"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return tuple(int(m[k]) for k in (1, 2, 3, 4)) if m else None
def find(words, xml=None):
    b = box(words, xml); return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2) if b else None
def said(xml=None): return re.findall(r'(?:text|content-desc)="([^"]+)"', xml or screen())
def book():
    """What the game last wrote down: the night that comes next and the most stars of each night flown. A new game has written nothing."""
    m = re.search(r'name="book">([^<]*)<', save()); p = (m[1] if m else "1;1;").split(";")
    return {"next": int(p[1]), "most": [int(v) for v in p[2].split(".") if v]}
def sound(): return (re.search(r'name="sound" value="(\w+)"', save()) or [0, "true"])[1]
def sky(xml=None):
    """The flight as the screen tells it: which night, the stars gathered and to gather, and whether it waits ("누르면 떠올라요", "멈춤"), is over ("다 날았어요") or is on its way ("")."""
    m = re.search(r'content-desc="(\d+)번째 밤, 별 (\d+)/(\d+)(?:, ([^"]+))?"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml or screen())
    return {"night": int(m[1]), "got": int(m[2]), "of": int(m[3]), "is": m[4] or "", "box": tuple(int(m[k]) for k in (5, 6, 7, 8))} if m else None
def start(saved=None, fresh=False):
    """Starts the game: as it was left, with a save written down, or `fresh` with nothing written down at all. Gives the screen as it came up."""
    sh(f"am force-stop {PKG}")
    if saved is not None or fresh:
        xml = '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map>' + (f'<string name="book">{saved}</string>' if saved else "") + "</map>"
        subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'mkdir -p shared_prefs; cat > shared_prefs/play.xml'"], input=xml.encode(), check=True)
    sh(f"am start -W -n {PKG}/com.jeiel85.dungsil.ui.MainActivity"); began = time.time(); xml = screen()
    while not sky(xml):
        if time.time() - began > 40: check(False, "the game came up")
        xml = screen()
    return xml
def hold(ms, at=None):
    """A finger held down in the middle of the sky for so long."""
    x, y = at or MIDDLE; sh(f"input swipe {x} {y} {x} {y} {ms}")
def to_the_end(pattern=None, limit=70):
    """Lets the flight go to its end, with a finger going down and up as told (milliseconds down, seconds up), and gives what the screen says then."""
    began = time.time()
    while time.time() - began < limit:
        s = sky()
        if s and s["is"] == "다 날았어요": return s
        if pattern: hold(pattern[0]); time.sleep(pattern[1])
        else: time.sleep(1.5)
    return None

adb("install", "-r", DEBUG)
sh("settings put global hide_error_dialogs 1")  # dialogs about other apps of the emulator would cover the game
sh("cmd overlay enable com.android.internal.systemui.navbar.gestural || true"); time.sleep(3)
def settle(limit=90):
    """For a minute or so after the emulator says it is up it is still busy starting its own apps. The game is started once the processors are mostly idle."""
    def idle():
        try: a = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]; time.sleep(2); b = [int(v) for v in sh("head -1 /proc/stat").split()[1:9]]
        except (ValueError, subprocess.CalledProcessError): return None
        d = [y - x for x, y in zip(a, b)]; return d[3] / max(1, sum(d))
    began = time.time(); share = idle()
    while share is not None and share < .6 and time.time() - began < limit: time.sleep(3); share = idle()
    print("how busy the emulator is could not be read" if share is None else f"the emulator was {share:.0%} idle after {time.time() - began:.0f} s", flush=True)


# A new game: the first night, nothing gathered, waiting for a finger.
settle(); xml = start(fresh=True); shot("1-ready"); s = sky(xml); words = said(xml)
check(s and s["night"] == 1 and s["got"] == 0 and s["of"] >= 15 and s["is"] == "누르면 떠올라요", f"the first night waits, with stars to gather: {s}")
x0, y0, x1, y1 = s["box"]; MIDDLE = ((x0 + x1) // 2, (y0 + y1) // 2); check(x1 - x0 >= 1000 and y1 - y0 >= 2000, f"the sky fills the screen: {s['box']}")
check("누르고 있으면 올라가고, 떼면 내려가요" in words and "1번째 밤" in words and f"별 0/{s['of']}" in words and all(find(w, xml) for w in ("소리 끄기", "밤 고르기")), f"it says what a finger does, and the tools are there: {words[:10]}")
OF = s["of"]

# A finger down starts the flight; back makes it wait without leaving the game; another finger takes it on.
hold(1500); check(lambda: (sky() or {"is": "?"})["is"] == "", "a finger down and the lantern is on its way"); shot("2-flying")
sh("input keyevent 4"); check(lambda: (sky() or {}).get("is") == "멈춤" and "누르면 이어서 날아요" in said(), "back makes the flight wait, and the game stays")
sh("input keyevent 3"); time.sleep(1.5); sh(f"am start -n {PKG}/com.jeiel85.dungsil.ui.MainActivity"); check(lambda: (sky() or {}).get("is") == "멈춤", "left and come back to, it still waits")
hold(300); check(lambda: (sky() or {"is": "?"})["is"] == "", "a finger takes it on")
# Left alone it comes down on the hills and rides them to the end of the night.
s = to_the_end(); check(s is not None, "the flight comes to its end by itself"); first = s["got"]; time.sleep(1); shot("3-done"); words = said()
check(0 <= first <= OF and f"별 {first}/{OF}" in words and "다시" in words and "다음 밤" in words, f"the end tells the stars gathered and offers again and the next night: {first}")
check(lambda: book() == {"next": 2, "most": [first]}, f"and that is written down, with the second night next: {book()}")

# Again: the same night from its beginning, the most so far told; flown with a finger going down and up, the better of the two flights is kept.
tap(find("다시")); check(lambda: (lambda s: s and s["night"] == 1 and s["got"] == 0 and s["is"] == "누르면 떠올라요")(sky()), "again begins the same night anew")
check(lambda: book()["next"] == 1, "and the night being flown again is the one written down as next")
check(f"가장 많이 모은 별 {first}/{OF}" in said(), "and tells the most gathered so far")
s = to_the_end(pattern=(450, .45)); check(s is not None, "flown with a finger going down and up, the flight comes to its end"); second = s["got"]; shot("4-done-again")
check(lambda: book() == {"next": 2, "most": [max(first, second)]}, f"the better of the two flights is kept: {first}, {second}, {book()}")
print("stars gathered: left alone", first, "/ with a finger going down and up", second, "of", OF)

# The next night; the list of nights; a night flown before.
tap(find("다음 밤")); s = wait(lambda: (lambda s: s if s and s["night"] == 2 else None)(sky())); check(s and s["got"] == 0 and s["is"] == "누르면 떠올라요" and s["of"] != 0, f"the next night waits: {s}"); shot("5-second-night")
tap(find("밤 고르기")); check(lambda: all(w in said() for w in ("1번째 밤", "2번째 밤", f"별 {max(first, second)}/{OF}", "아직 안 날아 봄")) and "3번째 밤" not in said(), "the list holds the night flown and the next one, no more"); shot("6-nights")
sh("input keyevent 4"); check(lambda: sky() is not None and "아직 안 날아 봄" not in said(), "back closes the list")
tap(find("밤 고르기")); tap(find("1번째 밤")); check(lambda: (sky() or {}).get("night") == 1 and book()["next"] == 1, "a night flown before can be chosen, and that is written down")
xml = start(); check(sky(xml)["night"] == 1, "closed and opened again, it is the night that was chosen")
xml = start("1;4;9.9.9"); s = sky(xml); check(s["night"] == 4 and "가장 많이 모은 별" not in " ".join(said(xml)), f"a save with three nights flown opens on the fourth, which has no best yet: {s}")
tap(find("밤 고르기")); check(lambda: all(f"{n}번째 밤" in said() for n in (1, 2, 3, 4)) and "5번째 밤" not in said(), "and its list holds four nights"); tap(find("뒤로"))

# The sound.
tap(find("소리 끄기")); check(lambda: find("소리 켜기") and sound() == "false", "the sound can be turned off, and that is kept")
tap(find("소리 켜기")); check(lambda: find("소리 끄기") and sound() == "true", "and on again")

# Other shapes of screen: on its side, a short window, a narrow one, and large letters. The sky fills the window, the tools stay in reach, a finger still starts the flight.
def fits(what, width, height):
    xml = start("1;2;5"); s = sky(xml); x0, y0, x1, y1 = s["box"]
    check(x0 == 0 and x1 == width and y1 - y0 >= height * .8 and s["night"] == 2, f"{what}: the sky fills the window: {s['box']}")
    t = [box(w, xml) for w in ("소리 끄기", "밤 고르기", "누르고 있으면 올라가고, 떼면 내려가요")]; check(all(b and 0 <= b[0] and b[2] <= width and b[3] <= height for b in t), f"{what}: the tools and the words are on the screen: {t}")
    hold(1200, ((x0 + x1) // 2, (y0 + y1) // 2)); check(lambda: (sky() or {"is": "?"})["is"] == "", f"{what}: a finger starts the flight"); shot(f"size-{what}")
for size in ("2400x1080", "1080x1300", "720x1600"):
    sh(f"wm size {size}"); time.sleep(3); fits(size, *map(int, size.split("x")))
sh("wm size reset"); time.sleep(3)
sh("settings put system font_scale 1.3"); time.sleep(2); fits("large-letters", 1080, 2400); sh("settings put system font_scale 1.0"); time.sleep(2)

start("1;2;5")
print(sh(f"monkey -p {PKG} -s 7 --throttle 15 --pct-touch 60 --pct-motion 30 --pct-rotation 5 --pct-syskeys 0 --pct-appswitch 5 --ignore-security-exceptions 3000 2>&1 | tail -3"))
sh("cmd statusbar collapse"); sh("input keyevent 4")  # the monkey sometimes leaves the shade of the system, or a dialog opened from it, over the game
# Other apps on the emulator crash too, so keep every trace but judge only by this game's.
crashes = adb("logcat", "-b", "crash", "-d"); (OUT / "crashes.txt").write_text(crashes, "utf-8")
check(f"Process: {PKG}" not in crashes and f">>> {PKG} <<<" not in crashes, "the game never crashed"); print(adb("logcat", "-d", "-s", "Dungsil:W")[-300:])
b = book(); check(1 <= b["next"] <= len(b["most"]) + 1 and all(v >= 0 for v in b["most"]), f"and what it wrote down is still a book of nights: {b}")
sh("input keyevent 3"); time.sleep(1)  # home first: what the monkey left open is not in the way of the next start
adb("install", "-r", RELEASE); sh("am start -n com.jeiel85.dungsil/.ui.MainActivity")
check(lambda: "com.jeiel85.dungsil/" in sh("dumpsys activity activities | grep topResumed || true"), "the shrunk release build runs", 30); time.sleep(6); shot("9-release")
check(lambda: sky() is not None, "and shows a night to fly", 20)
