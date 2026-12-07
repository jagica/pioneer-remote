"""Read the channel levels (one per speaker). Read-only, changes nothing.

Usage:  python vsx_level_test.py 192.168.178.4
Writes: vsx_level_report.txt next to this script.
"""
import os
import socket
import sys
import time

CHANNELS = [("L__", "Front L"), ("R__", "Front R"), ("C__", "Center"),
            ("SL_", "Surround L"), ("SR_", "Surround R"),
            ("SBL", "Surr. back L"), ("SBR", "Surr. back R"), ("SB_", "Surr. back"),
            ("LH_", "Front height L"), ("RH_", "Front height R"),
            ("LW_", "Front wide L"), ("RW_", "Front wide R"), ("SW_", "Subwoofer")]


def talk(s, cmd, wait=0.8):
    s.sendall((cmd + "\r").encode("ascii"))
    end, data = time.time() + wait, b""
    while time.time() < end:
        try:
            data += s.recv(4096)
        except socket.timeout:
            pass
    lines = [l.strip() for l in data.decode("latin-1").replace("\r", "\n").split("\n") if l.strip()]
    return " | ".join(l for l in lines if not l.startswith("FL")) or "(no answer)"


def main():
    s = socket.create_connection((sys.argv[1], 8102), timeout=3)
    s.settimeout(0.1)
    talk(s, "", 0.5)
    out = [f"Mode: {talk(s, '?S')}   MCACC: {talk(s, '?MC')}   Speakers: {talk(s, '?SPK')}", ""]
    for code, name in CHANNELS:
        out.append(f"?{code}CLV  {name:16} -> {talk(s, '?' + code + 'CLV')}")
    s.close()
    print("\n".join(out))
    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "vsx_level_report.txt")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")
    print("\nSaved:", path)


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main()
