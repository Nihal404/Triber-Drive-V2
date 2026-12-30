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

def test(label, logical, expected):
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
    adb("shell", "input", "tap", str(tapx), str(tapy))
    def responded(root):
        nodes = list(root.iter("node"))
        return True if any(n.get("text","").startswith(expected) for n in nodes) else None
    wait_for(responded)
    print(f"PASS: {label}: {actual} -> {expected}", flush=True)

tests = [
    ("All apps", (1226,928,190,106), "All apps"),
    ("Weather settings", (396,516,352,122), "Weather"),
    ("Fuel history", (573,672,151,48), "Fuel history (latest 200)"),
    ("Log fuel refill", (398,672,161,48), "Log fuel refill"),
    ("Choose Metrolist or YouTube media source", (800,198,278,62), "Media source"),
    ("YouTube (parked)", (1009,928,190,106), "Parked use only"),
]
try:
    for test_case in tests:
        test(*test_case)
finally:
    # Only the debug tag; no location, typed fuel/financial data or notifications.
    print(adb("logcat", "-d", "-s", "TriberTouch:D", "*:S"))
print("All dashboard touch smoke tests passed.")
