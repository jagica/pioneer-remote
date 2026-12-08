"""Find a playable stream for one station and test it on the receiver.

Usage:  python vsx_station_test.py 192.168.178.4 "Classic 21" [extra_url ...]
Lists every match on radio-browser.info, then plays each plain-http
candidate on the receiver and asks if you hear it.
"""
import json
import sys
import time
import urllib.parse
import urllib.request

sys.path.insert(0, ".")
from vsx_radio_test import control_url, esc, probe_ports, soap, wake_network  # noqa: E402


def matches(name):
    url = ("https://de1.api.radio-browser.info/json/stations/search?"
           + urllib.parse.urlencode({"name": name, "limit": "60", "order": "votes", "reverse": "true"}))
    req = urllib.request.Request(url, headers={"User-Agent": "pioneer-remote-test"})
    return json.load(urllib.request.urlopen(req, timeout=15))


def play(ctrl, title, url):
    meta = ('<DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" '
            'xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">'
            f'<item id="1" parentID="0" restricted="1"><dc:title>{esc(title)}</dc:title>'
            '<upnp:class>object.item.audioItem.audioBroadcast</upnp:class>'
            f'<res protocolInfo="http-get:*:audio/mpeg:*">{esc(url)}</res></item></DIDL-Lite>')
    a = soap(ctrl, "SetAVTransportURI", {"InstanceID": 0, "CurrentURI": esc(url), "CurrentURIMetaData": esc(meta)})
    b = soap(ctrl, "Play", {"InstanceID": 0, "Speed": 1})
    return a[0], b[0]


def main():
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    ip, name, extra = sys.argv[1], sys.argv[2], sys.argv[3:]

    print(f"== '{name}' on radio-browser.info ==")
    cands = []
    for s in matches(name):
        u = s.get("url_resolved", "")
        ok = u.startswith("http://") and s.get("hls", 0) == 0
        print(f"  {'*' if ok else ' '} {s['name'].strip()[:38]:38} {s.get('codec', ''):5} "
              f"{s.get('bitrate', 0):4} kbps  {u}")
        if ok and u not in cands:
            cands.append(u)
    for u in extra:
        if u not in cands:
            cands.append(u)
    print("  (* = plain http, worth trying)\n")
    if not cands:
        print("No plain-http stream to try.")
        return

    wake_network(ip)
    print("Waking the receiver's network player (8 s) ...")
    time.sleep(8)
    descs = probe_ports(ip)
    if not descs:
        print("Network player not found.")
        return
    ctrl = control_url(descs[0])[1]

    for u in cands:
        print(f"Trying: {u}")
        print("   ", play(ctrl, name, u))
        time.sleep(7)
        if input("   Do you hear it? (y/n) ").strip().lower().startswith("y"):
            print(f"\n>>> WORKING STREAM: {u}")
            input("Press Enter to stop ...")
            break
    soap(ctrl, "Stop", {"InstanceID": 0})


if __name__ == "__main__":
    main()
