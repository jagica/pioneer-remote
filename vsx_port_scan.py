"""Scan all TCP ports of the receiver and look for a DLNA renderer.

Usage:  python vsx_port_scan.py 192.168.178.4
Takes about 1-2 minutes. Read-only.
"""
import socket
import sys
import urllib.request
from concurrent.futures import ThreadPoolExecutor


def is_open(ip, port):
    try:
        socket.create_connection((ip, port), timeout=0.6).close()
        return port
    except OSError:
        return None


PATHS = ["/", "/description.xml", "/DeviceDescription.xml", "/dmr/description.xml",
         "/rootDesc.xml", "/upnp/description.xml", "/dd.xml", "/desc.xml", "/MediaRenderer/desc.xml"]


def main():
    ip = sys.argv[1]
    print("Scanning 65535 ports ...")
    with ThreadPoolExecutor(400) as ex:
        ports = sorted(p for p in ex.map(lambda p: is_open(ip, p), range(1, 65536)) if p)
    print("Open ports:", ports)
    for port in ports:
        for path in PATHS:
            url = f"http://{ip}:{port}{path}"
            try:
                body = urllib.request.urlopen(url, timeout=3).read(30000).decode("utf-8", "replace")
            except Exception:
                continue
            tag = "AVTransport FOUND" if "AVTransport" in body else ("UPnP device" if "<root" in body else "")
            first = body.strip().replace("\n", " ")[:90]
            print(f"  {url}  {tag}  {first}")
            if tag:
                break


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    main()
