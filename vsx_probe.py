"""Read-only probe of a Pioneer receiver. Changes nothing.

Usage:  python vsx_probe.py 192.168.178.4
Writes: vsx_report.txt next to this script.
"""
import os
import socket
import sys
import time

QUERIES = [
    # basic
    ("?P", "power main"), ("?V", "volume main"), ("?M", "mute main"),
    ("?F", "input main"), ("?S", "listening mode set"), ("?L", "listening mode playing"),
    ("?FL", "front display"), ("?AST", "audio status"), ("?VST", "video status"),
    ("?SPK", "speakers"), ("?HO", "HDMI out"),
    # sound
    ("?MC", "MCACC memory"), ("?TO", "tone"), ("?BA", "bass"), ("?TR", "treble"),
    ("?IS", "phase control"), ("?ATA", "sound retriever"), ("?ATC", "EQ"),
    ("?ATD", "standing wave"), ("?ATE", "phase control plus"), ("?ATF", "sound delay"),
    ("?ATG", "digital noise reduction"), ("?ATH", "dialog enhancement"),
    ("?ATI", "hi-bit"), ("?ATJ", "dual mono"), ("?ATK", "fixed PCM"),
    ("?ATL", "dynamic range control"), ("?ATM", "LFE attenuation"),
    ("?ATN", "SACD gain"), ("?ATO", "auto delay"), ("?ATP", "center width"),
    ("?ATQ", "panorama"), ("?ATR", "dimension"), ("?ATS", "center image"),
    ("?ATT", "effect"), ("?ATU", "height gain"), ("?ATV", "virtual surround back"),
    ("?ATW", "loudness"), ("?ATY", "virtual height"),
    # zones
    ("?AP", "zone 2 power"), ("?ZV", "zone 2 volume"), ("?Z2M", "zone 2 mute"),
    ("?ZS", "zone 2 input"), ("?ZEP", "HDZone power"), ("?ZEA", "HDZone input"),
    ("?BP", "zone 3 power"),
    # tuner / net
    ("?FR", "tuner frequency"), ("?PR", "tuner preset"),
    ("?GAP", "network/USB screen"), ("?GIA", "network/USB info"),
]


def talk(s, cmd, wait=0.6):
    s.sendall((cmd + "\r").encode("ascii"))
    end, data = time.time() + wait, b""
    while time.time() < end:
        try:
            chunk = s.recv(4096)
            if not chunk:
                break
            data += chunk
        except socket.timeout:
            pass
    return [l for l in data.decode("latin-1").replace("\r", "\n").split("\n") if l.strip()]


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    ip = sys.argv[1]
    s = None
    for port in (8102, 23):
        try:
            s = socket.create_connection((ip, port), timeout=3)
            break
        except OSError:
            pass
    if s is None:
        sys.exit("Receiver not reachable on ports 8102/23.")
    s.settimeout(0.1)
    out = [f"Receiver {ip}:{port}", ""]
    talk(s, "", 0.3)  # wake

    out.append("== QUERIES ==")
    for cmd, label in QUERIES:
        resp = talk(s, cmd)
        line = f"{cmd:6} {label:26} -> {' | '.join(resp) if resp else '(no answer)'}"
        print(line)
        out.append(line)

    out += ["", "== INPUT NAMES (?RGBxx) =="]
    for n in range(0, 61):
        code = f"{n:02d}"
        resp = [r for r in talk(s, "?RGB" + code, 0.4) if r.startswith("RGB")]
        if resp:
            line = f"{code} -> {resp[0]}"
            print(line)
            out.append(line)
    s.close()

    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "vsx_report.txt")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")
    print("\nSaved:", path)


if __name__ == "__main__":
    main()
