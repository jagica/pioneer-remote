"""Find when tone control is allowed. Restores mode, EQ and tone.

Usage:  python vsx_tone_test2.py 192.168.178.4
Writes: vsx_tone_report.txt next to this script.
"""
import os
import socket
import sys
import time


def talk(s, cmd, wait=1.5):
    s.sendall((cmd + "\r").encode("ascii"))
    end, data = time.time() + wait, b""
    while time.time() < end:
        try:
            data += s.recv(4096)
        except socket.timeout:
            pass
    lines = [l.strip() for l in data.decode("latin-1").replace("\r", "\n").split("\n") if l.strip()]
    return " | ".join(l for l in lines if not l.startswith("FL")) or "(no answer)"


def first(s, cmd, prefix):
    for part in talk(s, cmd).split(" | "):
        if part.startswith(prefix):
            return part
    return None


def main():
    s = socket.create_connection((sys.argv[1], 8102), timeout=3)
    s.settimeout(0.1)
    talk(s, "", 0.5)
    out = []

    def log(text):
        print(text)
        out.append(text)

    sr = first(s, "?S", "SR")
    eq = first(s, "?ATC", "ATC")
    to = first(s, "?TO", "TO")
    log(f"Start: {sr} {eq} {to}")

    tests = [
        ("Classical, EQ on", []),
        ("Stereo", ["0009SR"]),
        ("Auto Surround", ["0006SR"]),
        ("Classical, EQ off", [sr[2:] + "SR" if sr else "0107SR", "0ATC"]),
        ("Stereo, EQ off", ["0009SR"]),
    ]
    for label, setup in tests:
        for c in setup:
            talk(s, c, 2.0)
        r = talk(s, "1TO")
        log(f"{label:20} 1TO -> {r}")

    # restore (tone first, while it is still allowed)
    if to:
        talk(s, to[2:] + "TO", 1.5)
    if eq:
        talk(s, eq[3:] + "ATC", 1.5)
    if sr:
        talk(s, sr[2:] + "SR", 2.0)
    log(f"Restored: {first(s, '?S', 'SR')} {first(s, '?ATC', 'ATC')} {first(s, '?TO', 'TO')}")
    s.close()

    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "vsx_tone_report.txt")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main()
