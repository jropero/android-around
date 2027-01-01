#!/usr/bin/env python3
"""Put the timelines of Around and Monitor side by side: what the radios heard when apps did things.

    adb exec-out run-as uk.co.ekult.around sh -c 'cd files && tar cf - history recordings' | tar xf - -C ~/around-data
    adb exec-out run-as uk.co.ekult.monitor sh -c 'cd files && tar cf - events.jsonl starts.json servers.json' | tar xf - -C ~/around-monitor
    python3 tools/together.py ~/around-data ~/around-monitor [--near 180] [--all] [days|scans|near]

The copies hold real data; keep them outside the repo and delete them afterwards. What this prints has real names,
addresses, network names, apps and servers of the owner's own data; keep it out of the repo. Only totals and devices
are described; never coordinates or raw dumps.
"""
import datetime
import gzip
import json
import sys
from bisect import bisect_left
from collections import Counter, defaultdict
from pathlib import Path

import scans

HIGHLIGHT = {
    "PRIVATE", "PRIVATE_REFUSED", "SENSITIVE_SEEN", "UPLOAD", "ENABLED_AGAIN", "FORCE_STOP",
    "CRASH", "ANR", "NATIVE_CRASH", "RESOURCES", "SYSTEM_FAILURE", "OFFLINE", "WIFI_OFF", "HOT",
}


def local(ms):
    return datetime.datetime.fromtimestamp(ms / 1000)


def day_of(ms):
    return local(ms).date().isoformat()


def day_of_epoch(day):
    return datetime.datetime.fromtimestamp(day * 86_400, datetime.timezone.utc).date().isoformat()


def band(freq):
    if 2400 <= freq <= 2500:
        return "2.4 GHz"
    if 4900 <= freq <= 5924:
        return "5 GHz"
    if 5925 <= freq <= 7125:
        return "6 GHz"
    return "other"


def around_scans(folder):
    found = []
    for sub, pattern, zipped, long_scan in (("history", "*.json.gz", True, False), ("recordings", "*.json", False, True)):
        directory = folder / sub
        if not directory.is_dir():
            continue
        for path in sorted(directory.glob(pattern)):
            try:
                obj = json.loads(gzip.decompress(path.read_bytes()) if zipped else path.read_bytes())
                if "at" not in obj:
                    continue
            except Exception:
                continue
            scan = {
                "at": obj["at"], "length": obj.get("length", 0), "long": long_scan,
                "devices": [d for d in obj.get("devices") or []],
                "points": obj.get("points") or [], "state": None, "own": None,
                "light": [], "moving": False, "turning": False, "accel": 0, "gyro": 0,
            }
            own = next((p for p in scan["points"] if p.get("inUse")), None)
            if own:
                scan["own"] = {"ssid": own.get("ssid", ""), "band": band(own.get("frequency", 0)), "level": own.get("level", 0)}
            log = directory / f"{obj['at']}.log.gz"
            if log.exists():
                for p in scans.lines(log):
                    if not p:
                        continue
                    kind = p[0]
                    try:
                        if kind == "x" and scan["state"] is None and len(p) >= 9:
                            scan["state"] = {
                                "screen": p[2] == "1", "battery": int(p[3]), "charging": p[4] == "1",
                                "network": p[5], "location": p[6] == "1", "bluetooth": p[7] == "1", "wifi": p[8] == "1",
                            }
                        elif kind == "o" and scan["own"] is None and len(p) >= 7:
                            scan["own"] = {"ssid": p[3], "band": band(int(p[5])), "level": int(p[4])}
                        elif kind == "i" and len(p) >= 3:
                            lux = float(p[2])
                            if lux >= 0:
                                scan["light"].append(lux)
                        elif kind == "a" and len(p) >= 5:
                            x, y, z = float(p[2]), float(p[3]), float(p[4])
                            scan["accel"] += 1
                            if abs((x * x + y * y + z * z) ** 0.5 - 9.81) > 2.0:
                                scan["moving"] = True
                        elif kind == "y" and len(p) >= 5:
                            x, y, z = float(p[2]), float(p[3]), float(p[4])
                            scan["gyro"] += 1
                            if (x * x + y * y + z * z) ** 0.5 > 1.0:
                                scan["turning"] = True
                    except ValueError:
                        continue
            scan["named"] = sorted({d.get("name") for d in scan["devices"] if d.get("name")})
            found.append(scan)
    found.sort(key=lambda s: s["at"])
    return found


def load_monitor(folder):
    events = []
    path = folder / "events.jsonl"
    if path.exists():
        for line in path.read_text(errors="replace").splitlines():
            try:
                e = json.loads(line)
                if "time" in e:
                    events.append(e)
            except Exception:
                continue
    events.sort(key=lambda e: e["time"])
    starts = []
    path = folder / "starts.json"
    if path.exists():
        try:
            data = json.loads(path.read_text())
            starts = data.get("uses", []) if isinstance(data, dict) else data
        except Exception:
            pass
    servers = []
    path = folder / "servers.json"
    if path.exists():
        try:
            data = json.loads(path.read_text())
            servers = data if isinstance(data, list) else []
        except Exception:
            pass
    return events, starts, servers


def context_text(scan):
    parts = []
    st = scan.get("state")
    if st:
        parts.append("screen " + ("on" if st["screen"] else "off"))
        parts.append("battery %d%%%s" % (st["battery"], ", charging" if st["charging"] else ""))
        parts.append(st["network"])
        if not st["location"]:
            parts.append("location off")
        if not st["bluetooth"]:
            parts.append("bluetooth off")
        if not st["wifi"]:
            parts.append("wifi off")
    else:
        parts.append("no phone state")
    own = scan.get("own")
    if own:
        parts.append("own %s (%s)" % (own["ssid"] or "(hidden)", own["band"]))
    if scan["light"]:
        parts.append("light %.0f lux" % (sum(scan["light"]) / len(scan["light"])))
    if scan["moving"]:
        parts.append("moving")
    if scan["turning"]:
        parts.append("turning")
    return "; ".join(parts)


def radio_text(scan):
    named = scan["named"]
    shown = ", ".join(named[:4]) + (" …" if len(named) > 4 else "")
    return "%d devices%s, %d access points" % (len(scan["devices"]), " (named: " + shown + ")" if shown else "", len(scan["points"]))


def scan_line(scan):
    how = p_local(scan["at"]).strftime("%d %b %H:%M")
    length = "%.1f min" % (scan["length"] / 60_000) if scan["long"] else "%d s" % round(scan["length"] / 1000)
    return "%s (%s) | %s | %s" % (how, length, context_text(scan), radio_text(scan))


def p_local(ms):
    return datetime.datetime.fromtimestamp(ms / 1000)


def join_scans(scans_, events, starts, servers, show_all):
    times = [e["time"] for e in events]
    by_day = defaultdict(list)
    for start in starts:
        if start.get("last"):
            by_day[day_of_epoch(start["day"])].append(start)
    serv_by_day = defaultdict(list)
    for row in servers:
        if row.get("last"):
            serv_by_day[day_of_epoch(row["day"])].append(row)
    hits = 0
    print("\n== Monitor activity inside the same scan ==")
    for scan in scans_:
        end = scan["at"] + scan["length"]
        lo = bisect_left(times, scan["at"])
        hi = bisect_left(times, end)
        evs = [(e["time"], e) for e in events[lo:hi] if show_all or e.get("kind") not in ROUTINE]
        d = day_of(scan["at"])
        sts = [(s["last"], s) for s in by_day[d] if scan["at"] <= s["last"] <= end]
        srv = [(s["last"], s) for s in serv_by_day[d] if scan["at"] <= s["last"] <= end]
        if not evs and not sts and not srv:
            continue
        hits += 1
        print("\n" + scan_line(scan))
        items = []
        for t, e in evs:
            detail = (e.get("detail") or "").strip()
            app = e.get("app") or ""
            items.append((t, "%-18s %-28s %s" % (e.get("kind", "?"), app, detail[:80])))
        for t, s in sts:
            items.append((t, "%-18s %-28s (%s, x%s%s)" % ("START", s.get("app", ""), s.get("why", ""), s.get("times", 1),
                                                        ", " + s.get("code", "") if s.get("code") else "")))
        for t, s in srv:
            items.append((t, "%-18s %-28s -> %s (x%s%s)" % ("LOOKUP", s.get("app", ""), s.get("server", ""), s.get("count", 1),
                                                           ", blocked %s" % s.get("blocked") if s.get("blocked") else "")))
        items.sort()
        for t, text in items[:12]:
            print("  %s %s" % (local(t).strftime("%H:%M:%S"), text))
        if len(items) > 12:
            print("  … and %d more in this scan" % (len(items) - 12))
    if not hits:
        print("No Monitor events, starts or lookups fell inside an Around scan.")


ROUTINE = {
    "CACHED", "CLOSED", "BUCKET", "RESTRICTED", "TASK_REMOVED", "SERVICE_STARTED", "LOW_MEMORY",
    "RESOURCES", "MAKER", "GAP", "SHUTDOWN", "STARTED", "DEEP_SLEEP", "LIGHT_SLEEP", "WIFI_LINKED",
    "WIFI_UNLINKED", "WIFI_DEFAULT", "MOBILE_DEFAULT", "CHARGER_ON", "CHARGER_OFF", "CHARGED",
    "VOLTAGE_SAG", "BATTERY_FALL", "NO_SERVICE", "UNREADABLE", "UPDATED", "CHANGED", "INSTALLED",
}


def nearest_scan(scans_, t):
    if not scans_:
        return None, None
    # scans are sorted and spaced; find the last one starting at or before t
    lo, hi = 0, len(scans_)
    while lo < hi:
        mid = (lo + hi) // 2
        if scans_[mid]["at"] <= t:
            lo = mid + 1
        else:
            hi = mid
    best, dist = None, None
    for i in (lo - 1, lo):
        if 0 <= i < len(scans_):
            s = scans_[i]
            if s["at"] <= t <= s["at"] + s["length"]:
                d = 0
            else:
                d = min(abs(t - s["at"]), abs(t - (s["at"] + s["length"])))
            if d < (dist if dist is not None else 10**18):
                best, dist = s, d
    return best, dist


def join_near(scans_, events, near_ms, limit=40):
    print("\n== Notable Monitor events and what Around had around them (within %d s) ==" % round(near_ms / 1000))
    first = scans_[0]["at"] if scans_ else 0
    last = scans_[-1]["at"] + scans_[-1]["length"] if scans_ else 0
    shown = total = 0
    for e in events:
        kind = e.get("kind")
        if kind in ROUTINE and not e.get("important"):
            continue
        if not (e.get("important") or kind in HIGHLIGHT):
            continue
        if not (first <= e["time"] <= last):
            continue
        scan, dist = nearest_scan(scans_, e["time"])
        if scan is None or dist is None or dist > near_ms:
            continue
        total += 1
        if shown >= limit:
            continue
        shown += 1
        detail = (e.get("detail") or "").strip()
        print("  %s %-16s %-26s %s" % (
            local(e["time"]).strftime("%d %b %H:%M:%S"), kind, (e.get("app") or "")[:26], detail[:70]))
        if scan["at"] <= e["time"] <= scan["at"] + scan["length"]:
            which = "scan " + local(scan["at"]).strftime("%d %b %H:%M")
        else:
            which = "nearest scan %s (%.0f s away)" % (local(scan["at"]).strftime("%d %b %H:%M"), dist / 1000)
        print("      %s | %s" % (which, context_text(scan) + " | " + radio_text(scan)))
    print("  %d notable events near a scan%s" % (total, "; first %d shown" % shown if total > shown else ""))


def join_days(scans_, events, starts, servers):
    print("\n== Days together ==")
    around = defaultdict(list)
    for s in scans_:
        around[day_of(s["at"])].append(s)
    ev = defaultdict(Counter)
    for e in events:
        ev[day_of(e["time"])][e.get("kind", "?")] += 1
    st = defaultdict(lambda: Counter())
    for s in starts:
        st[day_of_epoch(s["day"])][s.get("app", "?")] += int(s.get("times", 1))
    sv = defaultdict(lambda: [0, 0, set(), set()])
    for s in servers:
        d = day_of_epoch(s["day"])
        row = sv[d]
        row[0] += int(s.get("count", 1))
        row[1] += int(s.get("blocked", 0))
        row[2].add(s.get("app", "?"))
        row[3].add(s.get("server", "?"))
    days = sorted(set(around) | set(ev))
    for d in days:
        a = around.get(d, [])
        if a:
            n = len(a)
            states = [s["state"] for s in a if s["state"]]
            ns = len(states) or 1
            nets = Counter(s["network"] for s in states)
            own = sum(1 for s in a if s["own"])
            moving = sum(1 for s in a if s["moving"])
            light = [sum(s["light"]) / len(s["light"]) for s in a if s["light"]]
            around_txt = "%3d scans, %.1f devices, %.1f APs; screen on %d%%, charging %d%%, own AP %d%%, moving %d%%%s%s" % (
                n, sum(len(s["devices"]) for s in a) / n, sum(len(s["points"]) for s in a) / n,
                100 * len(states) and round(100 * sum(1 for s in states if s["screen"]) / ns),
                round(100 * sum(1 for s in states if s["charging"]) / ns), round(100 * own / n), round(100 * moving / n),
                ", light %.0f lux" % (sum(light) / len(light)) if light else "",
                " [" + ", ".join("%s %d" % pair for pair in nets.most_common()) + "]" if states else "",
            )
        else:
            around_txt = "no scans"
        c = ev.get(d, Counter())
        monitor_txt = "private %d, refused %d, camera/mic %d, uploads %d, %d starts of %d apps, %d lookups (%d blocked) by %d apps to %d servers" % (
            c["PRIVATE"], c["PRIVATE_REFUSED"], c["SENSITIVE_SEEN"], c["UPLOAD"],
            sum(st[d].values()), len(st[d]), sv[d][0], sv[d][1], len(sv[d][2]), len(sv[d][3]),
        )
        print("  %s" % d)
        print("    Around:  " + around_txt)
        print("    Monitor: " + monitor_txt)


def main():
    args = [a for a in sys.argv[1:] if not a.startswith("--")]
    flags = [a for a in sys.argv[1:] if a.startswith("--")]
    if len(args) < 2 or not Path(args[0]).is_dir() or not Path(args[1]).is_dir():
        sys.exit(__doc__)
    near = 180
    show_all = "--all" in flags
    for flag in flags:
        if flag.startswith("--near="):
            near = int(flag.split("=", 1)[1])
    sections = args[2:] or ["scans", "near", "days"]
    around, monitor = Path(args[0]), Path(args[1])
    scans_ = around_scans(around)
    events, starts, servers = load_monitor(monitor)
    if not scans_:
        sys.exit("No Around scans in " + str(around))
    print("Around: %d scans, %s – %s" % (len(scans_), p_local(scans_[0]["at"]).strftime("%d %b %H:%M"), p_local(scans_[-1]["at"]).strftime("%d %b %H:%M")))
    if events:
        print("Monitor: %d events, %d starts, %d server rows, %s – %s" % (
            len(events), len(starts), len(servers), local(events[0]["time"]).strftime("%d %b %H:%M"), local(events[-1]["time"]).strftime("%d %b %H:%M")))
    else:
        print("Monitor: no events read")
    if "scans" in sections:
        join_scans(scans_, events, starts, servers, show_all)
    if "near" in sections:
        join_near(scans_, events, near * 1000)
    if "days" in sections:
        join_days(scans_, events, starts, servers)


if __name__ == "__main__":
    main()
