"""Test bass +/- in each listening mode. Restores mode, tone and bass.

Usage:  python vsx_tone_test3.py 192.168.178.4
Writes: vsx_tone_report3.txt next to this script.
"""
import os
import socket
import sys
import time

MODES = [("0006", "Auto Surround"), ("0151", "ALC"), ("0007", "Direct"), ("0008", "Pure Direct"),
         ("0009", "Stereo"), ("0112", "Extended Stereo"), ("0003", "F.S. Surround"),
         ("0013", "PLII Movie"), ("0014", "PLII Music"), ("0012", "Pro Logic"),
         ("0037", "Neo:X Cinema"), ("0212", "Eco Mode 1")]


def talk(s, cmd, wait=1.2):
    s.sendall((cmd + "\r").encode("ascii"))
    end, data = time.time() + wait, b""
    while time.time() < end:
        try:
            data += s.recv(4096)
        except socket.timeout:
            pass
    lines = [l.strip() for l in data.decode("latin-1").replace("\r", "\n").split("\n") if l.strip()]
    return [l for l in lines if not l.startswith(("FL", "AU", "LM", "AP", "AST", "VST"))]


def pick(lines, prefix):
    for l in lines:
        if l.startswith(prefix) or l.startswith("E0"):
            return l
    return "(no answer)"


def main():
    s = socket.create_connection((sys.argv[1], 8102), timeout=3)
    s.settimeout(0.1)
    talk(s, "", 0.5)
    out = []

    def log(t):
        print(t)
        out.append(t)

    sr = pick(talk(s, "?S"), "SR")
    to = pick(talk(s, "?TO"), "TO")
    ba = pick(talk(s, "?BA"), "BA")
    log(f"Start: {sr} {to} {ba}")
    log(f"{'mode':16} {'1TO':6} {'BI':6} {'after':6} {'BD':6} {'after':6}")
    for code, name in MODES:
        talk(s, code + "SR", 2.0)
        now = pick(talk(s, "?S"), "SR")
        t = pick(talk(s, "1TO"), "TO")
        bi = pick(talk(s, "BI"), "BA")
        a1 = pick(talk(s, "?BA"), "BA")
        bd = pick(talk(s, "BD"), "BA")
        a2 = pick(talk(s, "?BA"), "BA")
        log(f"{name:16} {t:6} {bi:6} {a1:6} {bd:6} {a2:6}   ({now})")

    # restore: tone + bass in Stereo (allowed), then the original mode
    talk(s, "0009SR", 2.0)
    if ba.startswith("BA"):
        cur = pick(talk(s, "?BA"), "BA")
        if cur.startswith("BA"):
            diff = int(ba[2:]) - int(cur[2:])
            for _ in range(abs(diff)):
                talk(s, "BD" if diff > 0 else "BI", 0.6)
    if to.startswith("TO"):
        talk(s, to[2:] + "TO")
    if sr.startswith("SR"):
        talk(s, sr[2:] + "SR", 2.0)
    log(f"Restored: {pick(talk(s, '?S'), 'SR')} {pick(talk(s, '?TO'), 'TO')} {pick(talk(s, '?BA'), 'BA')}")
    s.close()

    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "vsx_tone_report3.txt")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main()
