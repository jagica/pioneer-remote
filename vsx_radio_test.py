"""Test: can the receiver play an internet radio stream sent over DLNA?

1. Finds the receiver's DLNA renderer on the network.
2. Picks a station from radio-browser.info (MP3, plain http).
3. Sends it to the receiver and asks you if you hear it.

Usage:  python vsx_radio_test.py 192.168.178.4 [station name]
Writes: vsx_radio_report.txt next to this script.
"""
import json
import os
import re
import socket
import sys
import time
import urllib.parse
import urllib.request
import xml.etree.ElementTree as ET

AVT = "urn:schemas-upnp-org:service:AVTransport:1"
out = []


def log(t=""):
    print(t)
    out.append(str(t))


def local_ip_for(ip):
    """IP of this PC on the network that reaches the receiver."""
    t = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    t.connect((ip, 9))
    me = t.getsockname()[0]
    t.close()
    return me


def discover(ip):
    """SSDP search on the right adapter; returns description URLs from the receiver."""
    me = local_ip_for(ip)
    log(f"   this PC: {me}")
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    s.bind((me, 0))
    s.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_IF, socket.inet_aton(me))
    s.setsockopt(socket.IPPROTO_IP, socket.IP_MULTICAST_TTL, 2)
    s.settimeout(1)
    for st in (AVT, "urn:schemas-upnp-org:device:MediaRenderer:1", "ssdp:all"):
        msg = ("M-SEARCH * HTTP/1.1\r\nHOST: 239.255.255.250:1900\r\nMAN: \"ssdp:discover\"\r\n"
               f"MX: 2\r\nST: {st}\r\n\r\n").encode()
        s.sendto(msg, ("239.255.255.250", 1900))
        s.sendto(msg, (ip, 1900))  # unicast too
    found, end = set(), time.time() + 5
    while time.time() < end:
        try:
            data, addr = s.recvfrom(8192)
        except socket.timeout:
            continue
        except OSError:
            break
        if addr[0] != ip:
            continue
        m = re.search(r"(?im)^location:\s*(\S+)", data.decode("latin-1"))
        if m:
            found.add(m.group(1))
    return sorted(found)


def probe_ports(ip):
    """Fallback: try DLNA description addresses directly."""
    ports = [49152, 49153, 49154, 49155, 8080, 1900, 52235, 55000, 8008, 80]
    paths = ["/description.xml", "/DeviceDescription.xml", "/dmr/description.xml", "/rootDesc.xml",
             "/upnp/description.xml", "/dd.xml", "/desc.xml", "/MediaRenderer/desc.xml", "/"]
    hits = []
    for port in ports:
        try:
            socket.create_connection((ip, port), timeout=2).close()
        except OSError:
            continue
        log(f"   port {port} open")
        for path in paths:
            url = f"http://{ip}:{port}{path}"
            try:
                body = urllib.request.urlopen(url, timeout=4).read(30000).decode("utf-8", "replace")
            except Exception:
                continue
            if "AVTransport" in body:
                log(f"   description: {url}")
                hits.append(url)
                break
    return hits


def wake_network(ip):
    """Switch to MEDIA SERVER so the receiver starts its network player."""
    s = socket.create_connection((ip, 8102), timeout=3)
    s.sendall(b"\r")
    time.sleep(0.3)
    s.sendall(b"?F\r")
    time.sleep(0.8)
    s.settimeout(0.5)
    try:
        old = s.recv(4096).decode("latin-1")
    except socket.timeout:
        old = ""
    m = re.search(r"FN(\d\d)", old)
    s.sendall(b"44FN\r")
    s.close()
    return m.group(1) if m else None


def control_url(desc_url):
    xml = urllib.request.urlopen(desc_url, timeout=5).read()
    root = ET.fromstring(xml)
    ns = {"d": "urn:schemas-upnp-org:device-1-0"}
    name = root.findtext(".//d:friendlyName", default="?", namespaces=ns)
    for svc in root.iter("{urn:schemas-upnp-org:device-1-0}service"):
        if svc.findtext("d:serviceType", namespaces=ns) == AVT:
            return name, urllib.parse.urljoin(desc_url, svc.findtext("d:controlURL", namespaces=ns))
    return name, None


def soap(url, action, args):
    body = "".join(f"<{k}>{v}</{k}>" for k, v in args.items())
    env = ('<?xml version="1.0" encoding="utf-8"?>'
           '<s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" '
           's:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body>'
           f'<u:{action} xmlns:u="{AVT}">{body}</u:{action}></s:Body></s:Envelope>')
    req = urllib.request.Request(url, data=env.encode("utf-8"), method="POST", headers={
        "Content-Type": 'text/xml; charset="utf-8"', "SOAPACTION": f'"{AVT}#{action}"'})
    try:
        with urllib.request.urlopen(req, timeout=8) as r:
            return r.status, r.read().decode("utf-8", "replace")[:300]
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")[:300]
    except Exception as e:
        return None, str(e)


def esc(t):
    return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;")


def stations(name):
    base = "https://de1.api.radio-browser.info/json/stations/search?"
    q = {"codec": "MP3", "hidebroken": "true", "order": "votes", "reverse": "true", "limit": "40"}
    if name:
        q["name"] = name
    else:
        q["countrycode"] = "LU"
    req = urllib.request.Request(base + urllib.parse.urlencode(q), headers={"User-Agent": "pioneer-remote-test"})
    data = json.load(urllib.request.urlopen(req, timeout=10))
    return [s for s in data if s.get("url_resolved", "").startswith("http://")]


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    ip = sys.argv[1]
    name = " ".join(sys.argv[2:])

    log("0. Checking the receiver ...")
    try:
        socket.create_connection((ip, 8102), timeout=3).close()
        log("   receiver reachable on port 8102")
    except OSError:
        log("   receiver NOT reachable. Is this PC on the same network?")
        return save()

    old_input = wake_network(ip)
    log(f"   switched to MEDIA SERVER (was input {old_input}), waiting 8 s for the network player ...")
    time.sleep(8)

    log("1. Looking for the receiver's DLNA renderer ...")
    descs = discover(ip)
    if not descs:
        log("   no SSDP answer, trying direct ports ...")
        descs = probe_ports(ip)
    log(f"   found: {descs or 'nothing'}")
    ctrl = None
    for d in descs:
        try:
            fname, c = control_url(d)
            log(f"   {fname}: AVTransport = {c}")
            ctrl = ctrl or c
        except Exception as e:
            log(f"   {d}: error {e}")
    if not ctrl:
        log("   No DLNA renderer found. Check on the receiver: Network setup > Network Standby ON,")
        log("   and that the PC is on the same network. Report saved.")
        return save()

    log("\n2. Choosing a station from radio-browser.info ...")
    st = stations(name)
    if not st:
        log("   No plain-http MP3 station found for that name.")
        return save()
    for s in st[:5]:
        log(f"   - {s['name'].strip()}  ({s.get('bitrate', '?')} kbps)  {s['url_resolved']}")

    for s in st[:3]:
        url = s["url_resolved"]
        log(f"\n3. Sending: {s['name'].strip()}")
        meta = ('<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" '
                'xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">'
                f'<item id="1" parentID="0" restricted="1"><dc:title>{esc(s["name"].strip())}</dc:title>'
                '<upnp:class>object.item.audioItem.audioBroadcast</upnp:class>'
                f'<res protocolInfo="http-get:*:audio/mpeg:*">{esc(url)}</res></item></DIDL-Lite>')
        code, txt = soap(ctrl, "SetAVTransportURI",
                         {"InstanceID": 0, "CurrentURI": esc(url), "CurrentURIMetaData": esc(meta)})
        log(f"   SetAVTransportURI -> {code} {txt[:120]}")
        code, txt = soap(ctrl, "Play", {"InstanceID": 0, "Speed": 1})
        log(f"   Play -> {code} {txt[:120]}")
        time.sleep(6)
        ans = input("   Do you hear this station? (y/n) ").strip().lower()
        log(f"   heard: {ans}")
        if ans.startswith("y"):
            input("   Press Enter to stop ...")
            break
    soap(ctrl, "Stop", {"InstanceID": 0})
    log("\nStopped.")
    save()


def save():
    path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "vsx_radio_report.txt")
    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")
    print("Saved:", path)


if __name__ == "__main__":
    main()
