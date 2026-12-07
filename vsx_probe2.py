"""Find the inputs and listening modes the receiver really offers.

Steps through inputs (like INPUT +) and listening modes (like the mode
buttons), then restores your input and mode. Waits for every answer.
Sound and picture switch during the test (about 3-4 minutes).

Usage:  python vsx_probe2.py 192.168.178.4
Writes: vsx_report2.txt next to this script.
"""
import os
import socket
import sys
import time

IP = None
PORT = 8102
NET_INPUTS = {"26", "38", "40", "41", "44", "45", "53"}  # slow to start


class Link:
    def __init__(self, ip):
        self.ip = ip
        self.s = None
        self.buf = ""
        self.connect()

    def connect(self):
        for attempt in range(10):
            try:
                if self.s:
                    self.s.close()
                self.s = socket.create_connection((self.ip, PORT), timeout=5)
                self.s.settimeout(0.2)
                self.buf = ""
                self.raw("")
                time.sleep(0.5)
                self.drain()
                return
            except OSError:
                print("  (reconnecting ...)")
                time.sleep(3)
        sys.exit("Lost the receiver. Check it, then run again.")

    def raw(self, cmd):
        try:
            self.s.sendall((cmd + "\r").encode("ascii"))
        except OSError:
            self.connect()
            self.s.sendall((cmd + "\r").encode("ascii"))

    def lines(self, timeout):
        """Yield lines as they arrive, until timeout."""
        end = time.time() + timeout
        while time.time() < end:
            if "\n" in self.buf or "\r" in self.buf:
                self.buf = self.buf.replace("\r", "\n")
                line, self.buf = self.buf.split("\n", 1)
                if line.strip():
                    yield line.strip()
                continue
            try:
                chunk = self.s.recv(4096)
                if not chunk:
                    self.connect()
                    return
                self.buf += chunk.decode("latin-1")
            except socket.timeout:
                pass
            except OSError:
                self.connect()
                return

    def drain(self):
        for _ in self.lines(0.3):
            pass

    def ask(self, cmd, prefix, timeout=4.0, tries=3):
        """Send cmd and wait for the first line starting with prefix."""
        for _ in range(tries):
            self.drain()
            self.raw(cmd)
            for line in self.lines(timeout):
                if line.startswith(prefix):
                    return line
        return None

    def press(self, cmd, settle):
        self.drain()
        self.raw(cmd)
        for _ in self.lines(settle):
            pass


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    r = Link(sys.argv[1])
    out = []

    if r.ask("?P", "PWR") != "PWR0":
        sys.exit("Please switch the receiver ON first.")
    orig_fn = r.ask("?F", "FN")
    orig_sr = r.ask("?S", "SR")
    print("Start:", orig_fn, orig_sr)
    out.append(f"Start: {orig_fn} {orig_sr}")

    # ---------------- inputs
    print("Stepping through inputs ...")
    seen = [orig_fn[2:4]] if orig_fn else []
    for _ in range(40):
        r.press("FU", 1.0)
        fn = r.ask("?F", "FN", timeout=6.0)
        if fn is None:
            print("  no answer, waiting ...")
            time.sleep(5)
            fn = r.ask("?F", "FN", timeout=6.0)
            if fn is None:
                break
        code = fn[2:4]
        if code in NET_INPUTS:
            time.sleep(4)  # let the network module settle
        if code in seen:
            break
        seen.append(code)
        print(" ", code)
    out.append("\n== INPUTS (INPUT + cycle) ==")
    out.append(" ".join(seen))

    # back to the original input
    if orig_fn:
        r.press(orig_fn[2:4] + "FN", 4.0)
        print("Input restored:", r.ask("?F", "FN"))

    # ---------------- listening modes
    groups = [("0005SR", "AUTO/DIRECT"), ("0001SR", "STEREO"), ("0010SR", "STANDARD"),
              ("0100SR", "ADVANCED SURROUND"), ("0050SR", "THX"), ("0200SR", "ECO")]
    out.append(f"\n== LISTENING MODES (input {orig_fn}) ==")
    for cmd, label in groups:
        codes = []
        for _ in range(25):
            r.press(cmd, 1.2)
            sr = r.ask("?S", "SR", timeout=3.0)
            if sr is None or sr[2:] in codes:
                break
            codes.append(sr[2:])
        line = f"{label:18} " + (", ".join(codes) if codes else "(none)")
        print(" ", line)
        out.append(line)

    # ---------------- restore
    if orig_sr:
        r.press(orig_sr[2:] + "SR", 1.5)
    end_fn, end_sr = r.ask("?F", "FN"), r.ask("?S", "SR")
    print("Restored:", end_fn, end_sr)
    out.append(f"\nRestored: {end_fn} {end_sr}")

    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "vsx_report2.txt")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")
    print("\nSaved:", path)


if __name__ == "__main__":
    main()
