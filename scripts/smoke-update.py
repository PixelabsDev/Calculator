"""Use UIAutomator on the clean English CI emulator to check retained history."""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

PACKAGE = "com.aistudio.calculator.gtypxz"


def adb(*args):
    return subprocess.check_output(["adb", *args], timeout=25, text=True)


def find(label, tap=False):
    for _ in range(8):
        time.sleep(0.4)
        adb("shell", "uiautomator", "dump", "/sdcard/calculator.xml")
        root = ET.fromstring(adb("exec-out", "cat", "/sdcard/calculator.xml"))
        for node in root.iter("node"):
            if node.get("package") != PACKAGE:
                continue
            values = [node.get(key, "").replace(" ", "") for key in ("content-desc", "text")]
            if label.replace(" ", "") not in values:
                continue
            if tap:
                left, top, right, bottom = map(int, re.findall(r"\d+", node.attrib["bounds"]))
                adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
            return
    raise SystemExit(f"Could not find {label} in calculator")


if __name__ == "__main__":
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/com.example.MainActivity")
    if sys.argv[1] == "before":
        for key in ("7", "Plus", "8", "Equals"):
            find(key, tap=True)
        find("15")
    find("Calculation History", tap=True)
    find("7+8")
    find("15")
    print("Verified calculation and saved history", sys.argv[1], "upgrade")
