#!/usr/bin/env python3
"""What the raw logs of the 10-minute scans tell, in totals only: never a name, an address or a position.

    adb exec-out run-as uk.co.ekult.around cat files/recordings/<start>.log.gz > <start>.log.gz
    python3 tools/scans.py <folder or files>

The format of a log is in RawLog.kt. Keep the logs outside of the repo.
"""
import gzip
import sys
import zlib
from collections import Counter, defaultdict
from math import cos, hypot, radians
from pathlib import Path
from statistics import median

STEP = 10_000
STILL, GOOD = 8.0, 40.0  # as in Route.kt


def lines(path):
    """A log that was cut off is read as far as it goes."""
    try:
        with gzip.open(path, "rt", encoding="utf-8", errors="replace") as file:
            for line in file:
                yield line.rstrip("\n").split("\t")
    except (EOFError, zlib.error):
        return


def blocks(advert):
    """Type and data of each block of an advert."""
    raw, at = bytes.fromhex(advert), 0
    while at + 1 < len(raw) and raw[at]:
        yield raw[at + 1], raw[at + 2:at + 1 + raw[at]]
        at += raw[at] + 1


def find_my(advert):
    """What sends Apple's Find My, and whether its owner was near; else None."""
    for kind, data in blocks(advert):
        if kind == 0xFF and data[:3] == b"\x4c\x00\x12" and len(data) > 4:
            if data[3] != 25:
                return "owner near"
            return "AirTag away" if data[4] >> 4 & 3 == 1 else "other away"
    return None


def bars(values):
    most = max(values, default=0) or 1
    return "".join(" ▁▂▃▄▅▆▇█"[round(8 * v / most)] for v in values)


def stay(seconds):
    for limit, label in ((0, "once"), (30, "under 30 s"), (120, "30 s to 2 min"), (300, "2 to 5 min")):
        if seconds <= limit:
            return label
    return "over 5 min"


def nearness(level):
    return "very near" if level >= -55 else "near" if level >= -70 else "further away" if level >= -85 else "hardly heard"


def report(path):
    kinds, adverts, tags = {}, {}, defaultdict(set)
    heard, points, fixes, end = defaultdict(list), set(), [], 0
    for p in lines(path):
        if p[0] == "A":
            kinds[p[1]] = p[3]
        elif p[0] == "D":
            adverts[p[1]] = p[2]
        elif p[0] == "b":
            heard[p[2]].append((int(p[1]), int(p[4])))
            end = max(end, int(p[1]))
            if found := find_my(adverts[p[3]]):
                tags[found].add(p[2])
        elif p[0] == "w":
            points.add(p[2])
        elif p[0] == "g" and float(p[4]) <= GOOD:
            fixes.append((int(p[1]), float(p[2]), float(p[3]), float(p[4])))
    if not heard:
        return print("nothing heard")
    steps = end // STEP + 1
    print(f"{end / 60_000:.1f} min, {len(heard)} addresses, {sum(map(len, heard.values()))} messages, {len(points)} access points")
    print("  kinds of address:", dict(Counter(kinds.values()).most_common()))
    print("  Find My:", {k: len(v) for k, v in tags.items()} or "none")
    spans = [(e[-1][0] - e[0][0]) / 1000 for e in heard.values()]
    print(f"  heard for: median {median(spans):.0f} s;", dict(Counter(map(stay, spans)).most_common()))
    print("  nearest it came:", dict(Counter(nearness(max(l for _, l in e)) for e in heard.values()).most_common()))

    now, came, left = [0] * steps, [0] * steps, [0] * steps
    for events in heard.values():
        for step in {t // STEP for t, _ in events}:
            now[step] += 1
        came[events[0][0] // STEP] += 1
        left[events[-1][0] // STEP] += 1
    print(f"  heard per 10 s |{bars(now)}| {min(now)} to {max(now)}")
    print(f"  new            |{bars(came)}| at most {max(came)}, median {median(came):.0f}")
    print(f"  last heard     |{bars(left)}| at most {max(left)}")

    if fixes:
        _, lat0, lon0, _ = fixes[0]
        x0 = y0 = 0.0
        walked = [0.0] * steps
        for t, lat, lon, accuracy in fixes:
            x, y = (lon - lon0) * 111_320 * cos(radians(lat0)), (lat - lat0) * 111_320
            moved = hypot(x - x0, y - y0)
            if moved >= max(STILL, accuracy):
                walked[min(t // STEP, steps - 1)] += moved
                x0, y0 = x, y
        print(f"  walked         |{bars(walked)}| {sum(walked):.0f} m, positions from {fixes[0][0] / 1000:.0f} s on")
        moving, still = [], []
        for step in range(fixes[0][0] // STEP, steps):
            (moving if sum(walked[max(0, step - 1):step + 2]) > 0 else still).append(came[step])
        for label, new in (("walking", moving), ("standing", still)):
            if new:
                print(f"  new per 10 s while {label}: {sum(new) / len(new):.1f} ({len(new)} steps)")
    gaps = sorted(b[0] - a[0] for e in heard.values() for a, b in zip(e, e[1:]))
    if gaps:
        print(f"  silence between two messages of a device: median {median(gaps) / 1000:.1f} s, 95% under {gaps[int(len(gaps) * .95)] / 1000:.0f} s")


def main():
    given = [Path(a) for a in sys.argv[1:]]
    files = [f for one in given for f in (sorted(one.glob("*.log.gz")) if one.is_dir() else [one])]
    if not files:
        sys.exit(__doc__)
    for number, file in enumerate(files, 1):
        print(f"\nscan {number}:", end=" ")
        report(file)


if __name__ == "__main__":
    main()
