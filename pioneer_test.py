"""Test the Pioneer VSX-1123 network control from a PC.

Usage:
    python pioneer_test.py 192.168.1.50            # read status
    python pioneer_test.py 192.168.1.50 VU VU MO   # send commands

Common commands: PO (on), PF (off), VU / VD (volume), MO / MF (mute),
25FN (input BD), 04FN (DVD), ?P ?V ?F (queries).
"""
import socket
import sys
import time

PORTS = (8102, 23)


def connect(ip):
    for port in PORTS:
        try:
            s = socket.create_connection((ip, port), timeout=3)
            print(f"Connected to {ip}:{port}")
            return s
        except OSError:
            print(f"No answer on port {port}")
    sys.exit("Receiver not reachable. Check IP and Network Standby.")


def send(s, cmd):
    s.sendall((cmd + "\r").encode("ascii"))
    time.sleep(0.2)


def read_all(s, wait=1.0):
    s.settimeout(wait)
    data = b""
    try:
        while True:
            chunk = s.recv(4096)
            if not chunk:
                break
            data += chunk
    except socket.timeout:
        pass
    return data.decode("latin-1").split()


def volume_db(line):
    v = int(line[3:6])
    return "min" if v == 0 else f"{(v - 161) / 2:.1f} dB"


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    ip, cmds = sys.argv[1], sys.argv[2:] or ["?P", "?V", "?M", "?F"]
    s = connect(ip)
    send(s, "")  # wake the network module
    for c in cmds:
        send(s, c)
    for line in read_all(s):
        extra = f"  -> {volume_db(line)}" if line.startswith("VOL") else ""
        print(line + extra)
    s.close()


if __name__ == "__main__":
    main()
