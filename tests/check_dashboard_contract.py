#!/usr/bin/env python3
"""Static coverage check for dashboard tap and long-press smoke tests."""
import ast
from pathlib import Path
import re

root=Path(__file__).resolve().parents[1]
java=(root/"app/src/main/java/com/nihal/triberdrive/MainActivity.java").read_text()
smoke=ast.parse((root/"tests/smoke_dashboard.py").read_text())
cases=next(ast.literal_eval(node.value) for node in smoke.body
           if isinstance(node,ast.Assign) and any(isinstance(t,ast.Name) and t.id=="tests" for t in node.targets))
controls={m.group(5):tuple(int(m.group(i)) for i in range(1,5))
          for m in re.finditer(r'spot\((\d+),(\d+),(\d+),(\d+),"([^"]+)"',java)}
timeline=re.search(r'new Hotspot\(progress,(\d+),(\d+),(\d+),(\d+)\)',java)
assert timeline,"Missing timeline tap target"
controls["Music timeline"]=tuple(int(t) for t in timeline.groups())
longs=set(re.findall(r'longClick\(spots\.get\(spots\.size\(\)-1\)\.v,"([^"]+)"',java))
short_cases={c[0]:c[1] for c in cases if len(c)<4 or not c[3]}
long_cases={c[0]:c[1] for c in cases if len(c)>=4 and c[3]}
assert short_cases==controls, f"Tap coverage/geometry mismatch: {set(controls)^set(short_cases)}"
assert set(long_cases)==longs, f"Long-press coverage mismatch: {longs^set(long_cases)}"
assert all(controls[label]==rect for label,rect in long_cases.items()), "Incorrect long-press geometry"
assert len(controls)==24 and len(longs)==3, "Unexpected dashboard control count; update the audit intentionally"
assert not re.search(r'(?:\(\)|v)\s*->\s*\{\s*\}',java), "Empty dashboard callback"
print(f"Dashboard contract passed: {len(controls)} tap and {len(longs)} long-press routes covered")

def body(name):
    return java.split("private void "+name+"(){",1)[1].split("\n    }",1)[0]
assert "google.navigation:q=Home" in body("goHome")
assert "requestPermissions" not in body("goHome") and "setHome()" not in java
assert "AlertDialog" not in body("youtube") and "knownMoving()" in body("youtube")
assert "openPackage(YOUTUBE)" in body("youtube")
assert "ACTION_WIFI_SETTINGS" not in java and "ACTION_BLUETOOTH_SETTINGS" not in java
assert "controls.bluetoothOn" in java and "controls.wifiOn" in java
assert java.count(".recordBounds()")==2
