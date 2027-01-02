#!/usr/bin/env python3
"""Disguised copies of scans, to test with all kinds of data: python3 tools/disguise.py <folder with scans> <folder for the copies>

The originals are only read. In the copies names are invented, addresses, serial numbers and payloads scrambled (the same
one always in the same way, with a key that is thrown away), the way is moved to the middle of the ocean and turned, and
the time is moved. What is needed for testing stays: levels, times, makers, kinds of messages, how things belong together.
That hides who and where, but it is still derived from a real walk: the copies must not get into the repo either.
"""
import gzip
import hashlib
import hmac
import json
import random
import re
import secrets
import sys
from math import cos, pi, radians, sin
from pathlib import Path

KEY = secrets.token_bytes(32)
TURN = random.SystemRandom().uniform(0.5, 5.5)
SHIFT = -(random.SystemRandom().randrange(20 * 3600, 30 * 3600) * 1000)
names, networks = {}, {}


def scramble(data: bytes, what="") -> bytes:
    out = b""
    while len(out) < len(data):
        out += hmac.new(KEY, what.encode() + bytes([len(out) & 255]) + data, hashlib.sha256).digest()
    return out[:len(data)]


def address(text):
    """The maker stays, and so do neighbours: boxes are recognised by them."""
    if not re.fullmatch(r"(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}", text):
        return "00:00:00:00:00:00"
    b = bytes.fromhex(text.replace(":", ""))
    new = b[:3] + scramble(b[1:5], "address")[:2] + b[5:]
    joined = ":".join(f"{x:02x}" for x in new)
    return joined.upper() if text.upper() == text else joined


def name(text):
    return names.setdefault(text, f"Device {len(names) + 1}") if text else text


def network(text):
    return networks.setdefault(text, f"Network {len(networks) + 1}") if text else text


def apple(data):
    """Kind and length of each message stay, and the state of a finder."""
    out, at = b"", 0
    while at + 1 < len(data):
        kind, size = data[at], data[at + 1]
        body = data[at + 2:at + 2 + size]
        keep = {0x12: 1, 0x10: 1, 0x07: 3}.get(kind, 0)
        out += bytes([kind, size]) + body[:keep] + scramble(body[keep:], "apple")
        at += 2 + size
    return out + data[at:at + 1] if len(out) < len(data) else out


def advert(text):
    raw, out, at = bytes.fromhex(text), b"", 0
    while at + 1 < len(raw) and raw[at]:
        kind, data = raw[at + 1], raw[at + 2:at + 1 + raw[at]]
        if kind in (0x08, 0x09):
            data = name(data.decode("utf-8", "replace")).encode()
        elif kind == 0xFF:
            data = data[:2] + (apple(data[2:]) if data[:2] == b"\x4c\x00" else scramble(data[2:], "maker"))
        elif kind == 0x16:
            data = data[:3] + scramble(data[3:], "service")
        elif kind not in (0x01, 0x02, 0x03, 0x0A, 0x14, 0x19):
            data = scramble(data, "block")
        out += bytes([len(data) + 1, kind]) + data
        at += raw[at] + 1
    return out.hex()


# What a beacon says about its abilities; all others may name somebody or something.
PLAIN = {1, 3, 7, 11, 35, 42, 45, 48, 50, 54, 61, 70, 127, 191, 192, 195, 256 + 35}


def element(number, data, ssid):
    if number == 0:
        return network(ssid).encode()
    if number in PLAIN:
        return data
    if number == 221:
        if data[:4] != bytes.fromhex("0050f204"):
            return data[:4] + scramble(data[4:], "vendor")
        out, at = data[:4], 4
        while at + 4 <= len(data):
            kind, size = int.from_bytes(data[at:at + 2]), int.from_bytes(data[at + 2:at + 4])
            body = data[at + 4:at + 4 + size]
            # Maker and model of a box stay; its name, serial number and the rest do not.
            out += data[at:at + 4] + (body if kind in (0x1021, 0x1023) else b"Box"[:size].ljust(len(body)) if kind == 0x1011 else scramble(body, "wps"))
            at += 4 + size
        return out
    return scramble(data, "element")


def cell(text):
    """Only the technology and the signal."""
    kind = re.search(r"CellInfo(\w+)", text)
    signal = re.search(r"CellSignalStrength\w*:? ?\{?[^}]*?(?:rsrp|ssRsrp|rssi) ?= ?(-?\d+)", text)
    return f"CellInfo{kind[1] if kind else ''} cell-{scramble(re.sub(r'(?i)(timestamp|age|signal).*', '', text).encode()).hex()[:6]} level {signal[1] if signal else '?'}"


def mover(first):
    lat0, lon0 = first
    def move(lat, lon):
        north, east = (lat - lat0) * 111_320, (lon - lon0) * 111_320 * cos(radians(lat0))
        return (north * cos(TURN) - east * sin(TURN)) / 111_320, (east * cos(TURN) + north * sin(TURN)) / 111_320
    return move


def log(source, target, at):
    move = None
    with gzip.open(source, "rt", encoding="utf-8", errors="replace") as file, gzip.open(target, "wt", encoding="utf-8") as out:
        for line in file:
            p = line.rstrip("\n").split("\t")
            if p[0].startswith("#"):
                p = ["# around 1", f"started {at}"]
            elif p[0] == "A":
                p[2] = address(p[2])
                p[5:] = [name(" ".join(p[5:]))]
            elif p[0] == "D":
                p[2] = advert(p[2])
            elif p[0] == "W":
                ssid = p[3]
                p[2], p[3] = address(p[2]), network(ssid)
                for i in range(10, len(p)):
                    if m := re.fullmatch(r"(\d+)/(\d+)/([0-9a-f]*)", p[i]):
                        p[i] = f"{m[1]}/{m[2]}/{element(int(m[1]), bytes.fromhex(m[3]), ssid).hex()}"
                    else:
                        p[i] = ""
            elif p[0] == "o":
                p[2], p[3] = address(p[2]), network(p[3])
            elif p[0] == "l":
                p[2] = address(p[2])
            elif p[0] == "c":
                p = [p[0], p[1], cell(" ".join(p[2:]))]
            elif p[0] == "g":
                lat, lon = float(p[2]), float(p[3])
                move = move or mover((lat, lon))
                p[2], p[3] = (f"{x:.7f}" for x in move(lat, lon))
                p[5] = "0.0"
                p[7] = f"{(float(p[7]) + TURN * 180 / pi) % 360:.1f}"
            elif p[0] == "s":
                # Where the satellites stand would tell the place.
                sky = [one.split(":") for one in p[2:]]
                p[2:] = [":".join([s[0], str(scramble(s[1].encode())[0]), s[2], str(scramble(s[3].encode())[0] % 90), str(scramble(s[4].encode())[0]), s[5]]) for s in sky if len(s) == 6]
            elif p[0] not in ("b", "w", "m", "r", "x", "a", "y", "i"):
                continue  # a new kind of line: not without looking at what it says
            out.write("\t".join(p) + "\n")


def main():
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    source, target = map(Path, sys.argv[1:])
    if source.resolve() == target.resolve():
        sys.exit("The copies need another folder.")
    target.mkdir(parents=True, exist_ok=True)
    for file in sorted(source.glob("*.json*")):
        scan = json.loads(gzip.decompress(file.read_bytes()) if file.suffix == ".gz" else file.read_bytes())
        start, new = scan["at"], scan["at"] + SHIFT
        scan["at"] = new
        for d in scan["devices"]:
            d["address"], d["adverts"] = address(d["address"]), [advert(a) for a in d["adverts"]]
            if d.get("name"):
                d["name"] = name(d["name"])
        for p in scan["points"]:
            p["elements"] = [{"first": e["first"], "second": element(e["first"], bytes.fromhex(e["second"]), p["ssid"]).hex()} for e in p["elements"]]
            p["bssid"], p["ssid"] = address(p["bssid"]), network(p["ssid"])
        if scan.get("fixes"):
            move = mover((scan["fixes"][0]["lat"], scan["fixes"][0]["lon"]))
            for f in scan["fixes"]:
                f["lat"], f["lon"] = move(f["lat"], f["lon"])
        (target / f"{new}-{scan['length']}-{len(scan['devices'])}.json.gz").write_bytes(gzip.compress(json.dumps(scan).encode()))
        raw = source / f"{start}.log.gz"
        if raw.exists():
            log(raw, target / f"{new}.log.gz", new)
        print(f"copied a scan with {len(scan['devices'])} devices" + (" and its log" if raw.exists() else ""))


if __name__ == "__main__":
    main()
