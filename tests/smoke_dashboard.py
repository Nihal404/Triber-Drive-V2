#!/usr/bin/env python3
"""Smoke-test actual dashboard hit targets on a dedicated, stationary Android emulator."""
import argparse
import re
import subprocess
import time
import xml.etree.ElementTree as ET

p = argparse.ArgumentParser()
p.add_argument("--package", default="com.nihal.triberdrive.v2")
p.add_argument("--serial")
args = p.parse_args()
base = ["adb"] + (["-s", args.serial] if args.serial else [])

def adb(*cmd, timeout=30):
    return subprocess.check_output(base + list(cmd), text=True, stderr=subprocess.STDOUT, timeout=timeout)

def dump():
    adb("shell", "uiautomator", "dump", "/sdcard/triber-smoke.xml", timeout=30)
    return ET.fromstring(adb("shell", "cat", "/sdcard/triber-smoke.xml"))

def wait_for(predicate, seconds=15):
    end = time.monotonic() + seconds
    last_error = None
    while time.monotonic() < end:
        try:
            root = dump()
            result = predicate(root)
            if result is not None:
                return result
        except (ET.ParseError, subprocess.SubprocessError) as exc:
            last_error = exc
        time.sleep(1)
    raise AssertionError(f"UI condition not found: {last_error}")

def rect(node):
    m = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
    return tuple(map(int, m.groups())) if m else None

def locate(root, label):
    nodes = list(root.iter("node"))
    target = next((n for n in nodes if n.get("content-desc") == label and n.get("package") == args.package), None)
    boxes = [rect(n) for n in nodes if n.get("package") == args.package and rect(n)]
    if target is None or not boxes:
        return None
    viewport = max(boxes, key=lambda b: (b[2]-b[0])*(b[3]-b[1]))
    return rect(target), viewport

def launch():
    adb("shell", "am", "force-stop", args.package)
    adb("shell", "am", "start", "-W", "-n", args.package + "/com.nihal.triberdrive.MainActivity")

def logs():
    return adb("logcat", "-d", "-s", "TriberTouch:D", "*:S")

def wait_log(action, label, before, seconds=8):
    expected=": "+action+" "+label
    baseline=sum(line.endswith(expected) for line in before.splitlines())
    failure=": action failed "+label+" "
    failed_before=before.count(failure)
    end=time.monotonic()+seconds
    while time.monotonic()<end:
        current=logs()
        if current.count(failure)>failed_before:
            raise AssertionError("Dashboard action threw: "+label)
        if sum(line.endswith(expected) for line in current.splitlines())>baseline:
            time.sleep(.4)
            if logs().count(failure)>failed_before:
                raise AssertionError("Dashboard action threw: "+label)
            return
        time.sleep(.4)
    raise AssertionError(f"No {action} callback observed for {label}")

def test(label, logical, expected=None, long_press=False):
    launch()
    target, viewport = wait_for(lambda root: locate(root, label))
    if not target:
        raise AssertionError(f"No bounds for {label}")
    l,t,r,b = viewport
    sx = min((r-l)/1920, (b-t)/1080)
    dx = l + ((r-l)-1920*sx)/2
    dy = t + ((b-t)-1080*sx)/2
    x,y,w,h = logical
    actual = target
    intended = (dx+x*sx, dy+y*sx, dx+(x+w)*sx, dy+(y+h)*sx)
    if actual[2]-actual[0] <= 1 or actual[3]-actual[1] <= 1:
        raise AssertionError(f"Collapsed target: {label}: {actual}")
    if any(abs(a-e)>4 for a,e in zip(actual,intended)):
        raise AssertionError(f"Misaligned target: {label}: actual {actual}, expected {intended}")
    tapx = round(dx+(x+w/2)*sx)
    tapy = round(dy+(y+h/2)*sx)
    before=logs()
    if long_press:
        adb("shell","input","swipe",str(tapx),str(tapy),str(tapx),str(tapy),"1000")
    else:
        adb("shell","input","tap",str(tapx),str(tapy))
    action="long-clicked" if long_press else "clicked"
    wait_log(action,label,before)
    if expected:
        def responded(root):
            return True if any(n.get("text","").startswith(expected) or n.get("content-desc","").startswith(expected) for n in root.iter("node")) else None
        wait_for(responded)
        result="callback AND visible response: "+expected
    else:
        result="callback routed; external/system effect not certified"
    print(f"PASS: {action} {label}: {target} -> {result}",flush=True)

# Every visible interactive dashboard target, with app-owned dialog checks where predictable.
# Hardware, third-party player, location/network and OS settings effects require separate tests.
tests=[
    ("GPS speed, enable location",(24,516,352,122),"GPS speed"),
    ("Weather settings",(396,516,352,122),"Weather"),
    ("Fuel and mileage options",(24,654,724,218),"Fuel & mileage"),
    ("Log fuel refill",(398,672,161,48),"Log fuel refill"),
    ("Fuel history",(573,672,151,48),"Fuel history (latest 200)"),
    ("Bluetooth",(54,945,116,92)),
    ("Wi-Fi",(190,945,116,92)),
    ("Brightness; long-press for screen curtain",(326,945,116,92)),
    ("Volume down",(462,945,116,92)),
    ("Volume up",(598,945,116,92)),
    ("Navigate home",(800,50,286,80),"Home destination"),
    ("Clock and date; long-press for screen curtain",(1140,50,540,80)),
    ("Wi-Fi settings",(1717,45,71,80)),
    ("Bluetooth settings",(1802,45,71,80)),
    ("Choose Metrolist or YouTube media source",(800,198,278,62),"Media source"),
    ("Previous track",(950,460,110,110)),
    ("Next track",(1600,460,110,110)),
    ("Play or pause",(1273,710,114,80)),
    ("Mute",(1744,712,112,76)),
    ("Music timeline",(852,814,948,50)),
    ("Maps",(792,928,190,106)),
    ("YouTube (parked)",(1009,928,190,106),"Parked use only"),
    ("All apps",(1226,928,190,106),"All apps"),
    ("Files",(1443,928,190,106)),
    ("Phone",(1660,928,190,106)),
    ("Navigate home",(800,50,286,80),"Home destination",True),
    ("Clock and date; long-press for screen curtain",(1140,50,540,80),"Screen curtain. Tap to restore dashboard.",True),
    ("Brightness; long-press for screen curtain",(326,945,116,92),"Screen curtain. Tap to restore dashboard.",True),
    ("All apps",(1226,928,190,106),"Triber Drive V2",True),
]
try:
    for test_case in tests:
        test(*test_case)
finally:
    print(logs())
print("All 25 dashboard tap routes and 4 long-press routes passed.")
