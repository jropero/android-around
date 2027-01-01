#!/usr/bin/env python3
"""Patterns in the devices Around heard, from an export of the phone's scans.

    mkdir -p ~/around-data && chmod 700 ~/around-data
    adb exec-out run-as uk.co.ekult.around sh -c 'cd files && tar cf - history recordings collection.json' | tar xf - -C ~/around-data
    python3 tools/patterns.py ~/around-data [devices] [rhythm] [signals] [unexplained]

The copies hold real data; keep them outside the repo and delete them afterwards. What this prints has real names,
addresses and network names of what the phone heard: it is the owner's own data and stays on this computer. Only
devices are described, never coordinates or raw dumps; do not paste the output into the repo.

devices      who repeats, who hides, who is a finder, who was heard in more than one place or went along a walk
rhythm       how long addresses last, how often devices speak, how busy the messages are in the long scans
signals      makers, services, blocks and payloads that the app does not explain yet
unexplained  a deeper look at the signatures without a type: addresses, names, sizes, siblings and payloads
"""
import gzip
import json
import sys
from collections import Counter, defaultdict
from datetime import datetime
from math import cos, hypot, radians
from pathlib import Path
from statistics import median

import scans

ASSETS = Path(__file__).resolve().parent.parent / "android/app/src/main/assets"
COMPANIES, SERVICES, CARDS = {}, {}, {}
_cache = {}

# As in Route.kt and Sight.kt.
STRONG, ALONG_METRES, GOOD_METRES, STILL_METRES, GAP_MS, STEP_MS = -80, 150, 40, 8.0, 25_000, 10_000
# As in AddressKind.
FIXED = ("PUBLIC", "STATIC", "UNKNOWN")
# What Decoder.kt gives a meaning to (not merely a maker).
TYPED_COMPANIES = {0x004C: "Apple", 0x0006: "Microsoft", 0x05A7: "Sonos"}
TYPED_SERVICES = {
    0xFCB2, 0xFEAA, 0xFD5A, 0xFEED, 0xFEEC, 0xFD84, 0xFE33, 0xFA25, 0xFFFA, 0xFE2C, 0xFE61,
    0x1812, 0x180D, 0x1810, 0x1808, 0x181F, 0x1814, 0x1816, 0x1818, 0x1826, 0x181D, 0x181A, 0x1854, 0xFE0F, 0xFE07, 0xFFF6,
}
NOBODY = (0x0000, 0xFFFF)
BLOCK_NAMES = {
    0x01: "flags", 0x02: "services 16-bit", 0x03: "services 16-bit", 0x04: "services 32-bit", 0x05: "services 32-bit",
    0x06: "services 128-bit", 0x07: "services 128-bit", 0x08: "short name", 0x09: "name", 0x0A: "sending power",
    0x0D: "class of device", 0x12: "connection interval", 0x14: "looks for services", 0x15: "looks for services",
    0x16: "service data", 0x19: "appearance", 0x1A: "advertising interval", 0x1B: "device address",
    0x20: "service data 32-bit", 0x21: "service data 128-bit", 0x24: "web address", 0x29: "mesh", 0x2A: "mesh", 0x2B: "mesh",
    0x2E: "set identifier", 0x30: "broadcast name", 0x31: "encrypted data", 0xFF: "maker data",
}
ASSIGNED_BLOCKS = {
    0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x12, 0x14, 0x15, 0x16, 0x17,
    0x18, 0x19, 0x1A, 0x1B, 0x1C, 0x1D, 0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27, 0x28, 0x29, 0x2A, 0x2B,
    0x2C, 0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x32, 0x33, 0x34, 0x3D, 0x3E, 0xFF,
}
WI_FI_ELEMENTS = {
    0: "SSID", 1: "rates", 3: "channel", 5: "TIM", 7: "country", 11: "BSS load", 32: "power limit", 35: "QoS", 42: "ERP",
    45: "HT capabilities", 48: "RSN (protection)", 50: "extended rates", 51: "AP channel report", 59: "operating classes",
    61: "HT operation", 70: "radio measurement", 74: "overlapping BSS", 76: "MMO", 107: "interworking", 127: "extended caps",
    191: "VHT capabilities", 192: "VHT operation", 195: "VHT?", 221: "vendor data", 255: "extension",
}


def load_assets():
    for name, into in (("companies.txt", COMPANIES), ("services.txt", SERVICES), ("oui.txt", CARDS)):
        path = ASSETS / name
        if not path.exists():
            continue
        for line in path.read_text(errors="replace").splitlines():
            if "\t" in line:
                key, value = line.split("\t", 1)
                into[key.strip().upper()] = value.strip()


def company_name(cid):
    return COMPANIES.get("%04X" % cid)


def service_name(sid):
    return SERVICES.get("%04X" % sid)


def advert_info(hexstr):
    """Blocks, companies, services, name, shape and how much of it the app knows. Once per advert."""
    info = _cache.get(hexstr)
    if info is not None:
        return info
    try:
        raw = bytes.fromhex(hexstr)
    except ValueError:
        raw = b""
    blocks, at = [], 0
    while at + 1 < len(raw) and raw[at]:
        length = raw[at]
        if at + length >= len(raw):
            break
        blocks.append((raw[at + 1], raw[at + 2:at + 1 + length]))
        at += length + 1
    companies, services, name = [], set(), None
    for kind, data in blocks:
        if kind == 0xFF and len(data) >= 2:
            companies.append(int.from_bytes(data[:2], "little"))
        elif kind in (0x02, 0x03):
            for i in range(0, len(data) - 1, 2):
                services.add(int.from_bytes(data[i:i + 2], "little"))
        elif kind == 0x16 and len(data) >= 2:
            services.add(int.from_bytes(data[:2], "little"))
        elif kind in (0x08, 0x09) and name is None:
            name = data.decode("utf-8", "replace").strip("\x00 ").strip() or None
    shape = " ".join("%02x%s" % (kind, data[:3 if kind == 0xFF else 2 if kind == 0x16 else 0].hex()) for kind, data in blocks)
    info = {"blocks": blocks, "companies": companies, "services": services, "name": name, "shape": shape,
            "finder": scans.find_my(hexstr) if blocks else None}
    info["label"], info["status"] = classify(info)
    _cache[hexstr] = info
    return info


def classify(info):
    """("label", "typed" | "maker only" | "unknown"): what the app makes of it, as in Decoder.kt."""
    if info["finder"]:
        return "Apple Find My", "typed"
    for cid, who in TYPED_COMPANIES.items():
        if cid in info["companies"]:
            return who, "typed"
    for sid in sorted(info["services"]):
        if sid in TYPED_SERVICES:
            return service_name(sid) or "service %04X" % sid, "typed"
    if any(kind in (0x29, 0x2A, 0x2B) for kind, _ in info["blocks"]):
        return "Bluetooth Mesh", "typed"
    if any(kind == 0x19 for kind, _ in info["blocks"]):
        return "appearance", "typed"
    if info["name"] and info["name"].startswith("[TV]"):
        return "TV", "typed"
    for cid in info["companies"]:
        if cid not in NOBODY and company_name(cid):
            return company_name(cid), "maker only"
    for sid in sorted(info["services"]):
        if service_name(sid):
            return service_name(sid), "maker only"
    if info["companies"]:
        return "company %04X" % info["companies"][0], "unknown"
    if info["services"]:
        return "service %04X" % sorted(info["services"])[0], "unknown"
    if info["name"]:
        return 'name "%s"' % info["name"], "unknown"
    return "no name, no company", "unknown"


def stamp(at):
    return datetime.fromtimestamp(at / 1000)


def hm(at):
    return stamp(at).strftime("%d %b %H:%M")


def gap_text(ms):
    if ms < 1000:
        return "%d ms" % round(ms)
    if ms < 60_000:
        return "%.2f s" % (ms / 1000)
    return "%.1f min" % (ms / 60_000)


def p90(values):
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, int(len(ordered) * 0.9))] if ordered else 0


def bars(values):
    return scans.bars(values) if values else ""


# ---------- snapshots ----------

def normalise_device(raw):
    return {
        "address": raw.get("address") or "", "kind": raw.get("kind") or "UNKNOWN",
        "name": (raw.get("name") or "").strip() or None, "level": raw.get("level", -127),
        "first": raw.get("first", 0), "last": raw.get("last", 0), "times": raw.get("times", 0),
        "minutes": raw.get("minutes", 0), "adverts": raw.get("adverts") or [], "levels": raw.get("levels") or [],
    }


def load_snapshots(folder):
    short, long = [], []
    for sub, into, pattern, zipped in (("history", short, "*.json.gz", True), ("recordings", long, "*.json", False)):
        directory = folder / sub
        if not directory.is_dir():
            continue
        seen = {}
        for path in sorted(directory.glob(pattern)):
            try:
                data = gzip.decompress(path.read_bytes()) if zipped else path.read_bytes()
                obj = json.loads(data)
                if "at" not in obj:
                    continue
            except Exception:
                continue
            seen[obj["at"]] = {
                "at": obj["at"], "length": obj.get("length", 0), "long": sub == "recordings",
                "devices": [normalise_device(d) for d in obj.get("devices") or []],
                "points": obj.get("points") or [], "fixes": obj.get("fixes") or [],
            }
        into.extend(seen.values())
    short.sort(key=lambda s: s["at"])
    long.sort(key=lambda s: s["at"])
    return short, long


def finder_state(device):
    states = {advert_info(a)["finder"] for a in device["adverts"] if advert_info(a)["finder"]}
    for name in ("AirTag away", "other away", "owner near"):
        if name in states:
            return name
    return None


def labels_of(adverts):
    comp, serv = Counter(), Counter()
    for one in adverts:
        info = advert_info(one)
        for cid in info["companies"]:
            if cid not in NOBODY and company_name(cid):
                comp[company_name(cid)] += 1
        for sid in info["services"]:
            if service_name(sid):
                serv[service_name(sid)] += 1
    return comp, serv


def describe(device):
    """Its name if it says one; otherwise only the maker or service that its adverts point to."""
    if device.get("name"):
        return device["name"]
    comp, serv = labels_of(device["adverts"])
    if comp:
        return comp.most_common(1)[0][0]
    if serv:
        return serv.most_common(1)[0][0]
    return "(nothing said)"


# ---------- raw logs in one pass ----------

class Raw:
    def __init__(self):
        self.messages = 0
        self.advert_msgs = Counter()
        self.addr_adverts = defaultdict(set)
        self.addr_kind = {}
        self.label_msgs = Counter()
        self.rot = defaultdict(lambda: defaultdict(lambda: {"addresses": 0, "repeated": 0, "lifetimes": [], "per_log": []}))
        self.gaps_any = defaultdict(list)
        self.gaps_same = defaultdict(list)
        self.long_rates = {}
        self.logs = 0


def summarise_logs(folder, raw):
    paths = []
    for sub, is_long in (("history", False), ("recordings", True)):
        directory = folder / sub
        if directory.is_dir():
            for path in sorted(directory.glob("*.log.gz")):
                head = path.name.split(".")[0]
                if head.isdigit():
                    paths.append((is_long, int(head), path))
    for is_long, at, path in sorted(paths):
        raw.logs += 1
        known, adverts = {}, {}
        devices, last_any, last_same = {}, {}, {}
        minutes, new_minutes, seen, seen_kind = Counter(), Counter(), set(), defaultdict(set)
        end = 0
        for p in scans.lines(path):
            kind = p[0]
            if kind == "A" and len(p) >= 4:
                known[p[1]] = (p[2], p[3])
                raw.addr_kind[p[2]] = p[3]
            elif kind == "D" and len(p) >= 3:
                adverts[p[1]] = p[2]
            elif kind == "b" and len(p) >= 5:
                try:
                    t = int(p[1])
                except ValueError:
                    continue
                who, what = p[2], p[3]
                if who not in known or what not in adverts:
                    continue
                address, addr_kind = known[who]
                hexadv = adverts[what]
                info = advert_info(hexadv)
                label = info["label"]
                raw.messages += 1
                raw.advert_msgs[hexadv] += 1
                raw.addr_adverts[address].add(hexadv)
                raw.label_msgs[label] += 1
                record = devices.get(who)
                if record is None:
                    devices[who] = [t, t, 1]
                    if address not in seen:
                        seen.add(address)
                        new_minutes[t // 60_000] += 1
                        seen_kind[addr_kind].add(address)
                else:
                    record[1] = t
                    record[2] += 1
                end = max(end, t)
                minutes[t // 60_000] += 1
                before = last_any.get(who)
                if before is not None and t >= before:
                    raw.gaps_any[label].append(t - before)
                last_any[who] = t
                key = (who, what)
                before = last_same.get(key)
                if before is not None and t >= before:
                    raw.gaps_same[label].append(t - before)
                last_same[key] = t
        if not end:
            continue
        dataset = "long" if is_long else "short"
        span_min = end / 60_000
        for who, (first, last, count) in devices.items():
            _, addr_kind = known[who]
            entry = raw.rot[dataset][addr_kind]
            entry["addresses"] += 1
            if count >= 2:
                entry["repeated"] += 1
                entry["lifetimes"].append(last - first)
        for addr_kind, addresses in seen_kind.items():
            raw.rot[dataset][addr_kind]["per_log"].append((len(addresses), span_min))
        if is_long:
            length = int(end // 60_000) + 1
            raw.long_rates[at] = {
                "minutes": [minutes.get(i, 0) for i in range(length)],
                "new": [new_minutes.get(i, 0) for i in range(length)],
                "messages": sum(minutes.values()), "span": span_min,
            }


# ---------- devices ----------

def index_history(short):
    by_address = {}
    for scan in short:
        for device in scan["devices"]:
            address = device["address"]
            record = by_address.get(address)
            if record is None:
                record = by_address[address] = {
                    "address": address, "kind": device["kind"], "names": set(), "scans": [], "max": -127,
                    "adverts": set(), "finder": Counter(),
                }
            if device.get("name"):
                record["names"].add(device["name"])
            record["scans"].append(scan["at"])
            record["max"] = max(record["max"], device["level"])
            record["adverts"].update(device["adverts"])
            state = finder_state(device)
            if state:
                record["finder"][state] += 1
    return by_address


def wifi_places(short):
    """Scans with Wi-Fi grouped by the access points they share; places named A, B… in order of their first scan."""
    sets = {}
    for scan in short:
        found = {p.get("bssid", "").upper() for p in scan["points"] if p.get("bssid")}
        if found:
            sets[scan["at"]] = found
    ids = sorted(sets)
    parent = {a: a for a in ids}

    def find(x):
        while parent[x] != x:
            parent[x] = parent[parent[x]]
            x = parent[x]
        return x

    for i, a in enumerate(ids):
        for b in ids[i + 1:]:
            union = len(sets[a] | sets[b])
            if union and len(sets[a] & sets[b]) / union >= 0.34:
                ra, rb = find(a), find(b)
                if ra != rb:
                    parent[ra] = rb
    groups = defaultdict(list)
    for a in ids:
        groups[find(a)].append(a)
    kept = []
    for group in sorted(groups.values(), key=min):
        union_aps = set().union(*(sets[a] for a in group))
        if len(group) >= 2 or (len(group) == 1 and len(sets[group[0]]) >= 10):
            kept.append((sorted(group), union_aps))
    labels = {}
    for i, (group, _) in enumerate(kept):
        name = chr(65 + i) if i < 26 else str(i + 1)
        for at in group:
            labels[at] = name
    return labels, kept, sets, len(ids)


def section_devices(short, long):
    by_address = index_history(short)
    total_scans = len(short)
    print("\n== devices ==")
    print("%d short scans (%s – %s)." % (total_scans, hm(short[0]["at"]), hm(short[-1]["at"])) if short else "No short scans.")
    kinds = Counter()
    by_kind = defaultdict(lambda: {"addresses": 0, "two": 0, "five": 0, "named": 0})
    for record in by_address.values():
        k = record["kind"]
        kinds[k] += 1
        row = by_kind[k]
        row["addresses"] += 1
        row["two"] += len(record["scans"]) >= 2
        row["five"] += len(record["scans"]) >= 5
        row["named"] += bool(record["names"])
    print("Distinct addresses: %d" % len(by_address))
    print("  %-10s %9s %7s %7s %6s" % ("kind", "addresses", ">=2", ">=5", "named"))
    for k in ("PUBLIC", "STATIC", "CHANGING", "THROWAWAY", "UNKNOWN"):
        if by_kind[k]["addresses"]:
            r = by_kind[k]
            print("  %-10s %9d %7d %7d %6d" % (k, r["addresses"], r["two"], r["five"], r["named"]))

    fixed = [r for r in by_address.values() if r["kind"] in FIXED and not r["finder"]]
    fixed.sort(key=lambda r: (-len(r["scans"]), r["address"]))
    print("\nRegulars: fixed-address devices that are not finders: %d; seen in >=2 scans: %d, >=5: %d, >=20: %d" % (
        len(fixed), sum(len(r["scans"]) >= 2 for r in fixed), sum(len(r["scans"]) >= 5 for r in fixed),
        sum(len(r["scans"]) >= 20 for r in fixed)))
    days = sorted({stamp(scan["at"]).date() for scan in short})
    print("  %5s %-13s %-13s %-10s %5s %4s %-17s %s" % ("scans", "first", "last", "kind", "dBm", "days", "address", "what"))
    for r in fixed[:25]:
        day_set = {stamp(at).date() for at in r["scans"]}
        comp, serv = labels_of(r["adverts"])
        maker = comp.most_common(1)[0][0] if comp else (serv.most_common(1)[0][0] if serv else None)
        name = " ".join(sorted(r["names"]))
        what = name or maker or "(nothing said)"
        print("  %5d %-13s %-13s %-10s %5d %4d %-17s %s" % (
            len(r["scans"]), hm(r["scans"][0]), hm(r["scans"][-1]), r["kind"], r["max"], len(day_set),
            r["address"], what))

    # presence strips: where the most regulars are heard, one mark per scan
    top = [r for r in fixed if len(r["scans"]) >= 2][:12]
    if top and days:
        by_day = {d: [scan["at"] for scan in short if stamp(scan["at"]).date() == d] for d in days}
        width = 30
        head = " " * (width + 2)
        for d in days:
            label = d.strftime("%d %b") + " (%d)" % len(by_day[d])
            head += label + " " * max(1, len(by_day[d]) - len(label) + 1)
        print("\nPresence of the top %d, one mark per scan (five minutes):" % len(top))
        print(head.rstrip())
        for r in top:
            strip = ""
            for d in days:
                strip += "".join("#" if at in r["scans"] else "." for at in by_day[d]) + " "
            name = " ".join(sorted(r["names"])) or describe({"adverts": r["adverts"], "name": None})
            label = (name + " " + r["address"][-5:])[:width]
            print("  %-*s | %s" % (width, label, strip.rstrip()))
        print("  (# heard, . not heard; scans without a mark do not exist: night pause)")

    # same name at several addresses
    by_name = defaultdict(lambda: {"addresses": set(), "kinds": Counter()})
    for r in by_address.values():
        for name in r["names"]:
            entry = by_name[name]
            entry["addresses"].add(r["address"])
            entry["kinds"][r["kind"]] += 1
    print("\nNamed devices: %d names" % len(by_name))
    for name, entry in sorted(by_name.items(), key=lambda kv: (-len(kv[1]["addresses"]), kv[0]))[:30]:
        k = ", ".join("%s x%d" % pair for pair in entry["kinds"].most_common())
        mark = "  <-- same name at %d addresses" % len(entry["addresses"]) if len(entry["addresses"]) > 1 else ""
        print("  %-32s addresses %-3d  %s%s" % (name[:32], len(entry["addresses"]), k, mark))
    if len(by_name) > 30:
        print("  … and %d more" % (len(by_name) - 30))

    # finders
    finders = [r for r in by_address.values() if r["finder"]]
    states = Counter()
    for r in finders:
        for state in r["finder"]:
            states[state] += 1
    print("\nFinders: %d addresses (AirTag away: %d, other away: %d, owner near: %d)" % (
        len(finders), states["AirTag away"], states["other away"], states["owner near"]))
    away = sorted([r for r in finders if any(one != "owner near" for one in r["finder"])], key=lambda r: -len(r["scans"]))
    if away:
        print("  away from owner: %d addresses, seen in >=2 scans: %d" % (
            len(away), sum(len(r["scans"]) >= 2 for r in away)))
        for r in away:
            found = ", ".join("%s x%d" % pair for pair in r["finder"].most_common())
            print("  scans %-3d %-13s %-10s %-5d %-17s %-24s (%s)" % (
                len(r["scans"]), hm(r["scans"][0]), r["kind"], r["max"], r["address"],
                describe({"adverts": r["adverts"], "name": None})[:24], found))
    repeated = sorted([r for r in finders if len(r["scans"]) >= 2], key=lambda r: -len(r["scans"]))
    if repeated:
        print("  seen in >=2 scans: %d" % len(repeated))
        for r in repeated[:25]:
            found = ", ".join("%s x%d" % pair for pair in r["finder"].most_common())
            print("  scans %-3d %-13s %-10s %-5d %-17s %-24s (%s)" % (
                len(r["scans"]), hm(r["scans"][0]), r["kind"], r["max"], r["address"],
                " ".join(sorted(r["names"])) or describe({"adverts": r["adverts"], "name": None})[:24], found))
        if len(repeated) > 25:
            print("  … and %d more" % (len(repeated) - 25))
    one = sum(len(r["scans"]) == 1 for r in finders)
    if one:
        print("  seen in one scan only: %d" % one)

    # places, from Wi-Fi when Android gives it
    labels, kept, sets, wifi_scans = wifi_places(short)
    print("\nPlaces from Wi-Fi: %d of %d short scans have networks; %d place(s) found." % (wifi_scans, total_scans, len(kept)))
    for i, (group, union_aps) in enumerate(kept):
        name = chr(65 + i) if i < 26 else str(i + 1)
        counts = Counter()
        scanning = 0
        for at in group:
            scan = next(s for s in short if s["at"] == at)
            seen_ssid = {p.get("ssid", "") for p in scan["points"] if p.get("bssid")}
            counts.update(seen_ssid)
            scanning += 1
        always = [ssid for ssid, n in counts.most_common() if n >= 0.8 * len(group)]
        shown = ", ".join('"(hidden)"' if not s else s for s in always[:6])
        print("  %s: %d scans, %s – %s, %d networks%s" % (
            name, len(group), hm(group[0]), hm(group[-1]), len(union_aps),
            "; always: " + shown + (" …" if len(always) > 6 else "") if always else ""))
    multi = []
    for r in fixed:
        found = {labels[at] for at in r["scans"] if at in labels}
        if len(found) >= 2:
            multi.append((len(found), len(r["scans"]), r, found))
    multi.sort(key=lambda x: (-x[0], -x[1]))
    if multi:
        print("  Fixed devices heard in more than one place (strong senders are heard far; Wi-Fi is sparse): %d" % len(multi))
        for count, scans_count, r, found in multi[:20]:
            print("    %-5s scans %-3d %-5d %-17s %s" % (
                "+".join(sorted(found)), scans_count, r["max"], r["address"],
                " ".join(sorted(r["names"])) or describe({"adverts": r["adverts"], "name": None})))
        if len(multi) > 20:
            print("    … and %d more" % (len(multi) - 20))
    else:
        print("  No fixed device was heard in more than one place.")

    # the long scans, their walks and who went along
    print("\nLong scans: %d" % len(long))
    went = Counter()
    for scan in long:
        fixes = [f for f in scan["fixes"] if f.get("accuracy", 999) <= GOOD_METRES]
        fixes.sort(key=lambda f: f["t"])
        notes = []
        if len(fixes) >= 2:
            lat0, lon0 = fixes[0]["lat"], fixes[0]["lon"]
            points, walked, anchor = [], 0.0, None
            for f in fixes:
                north = (f["lat"] - lat0) * 111_320
                east = (f["lon"] - lon0) * 111_320 * cos(radians(lat0))
                if anchor is None:
                    anchor = (east, north)
                moved = hypot(east - anchor[0], north - anchor[1])
                if moved >= max(STILL_METRES, f["accuracy"]):
                    walked += moved
                    anchor = (east, north)
                points.append((f["t"], east, north))
            along = []
            for device in scan["devices"]:
                levels = device.get("levels") or []
                spots = set()
                for step, level in enumerate(levels):
                    if level == 0 or level < STRONG:
                        continue
                    t = step * STEP_MS + STEP_MS // 2
                    near = min(points, key=lambda p: abs(p[0] - t))
                    if abs(near[0] - t) <= GAP_MS:
                        spots.add((round(near[1], 1), round(near[2], 1)))
                most = 0.0
                if len(spots) >= 2:
                    spots = list(spots)
                    for i, a in enumerate(spots):
                        for b in spots[i + 1:]:
                            most = max(most, hypot(a[0] - b[0], a[1] - b[1]))
                if most >= ALONG_METRES:
                    along.append((device, most))
                    went[device["address"]] += 1
            along.sort(key=lambda pair: -pair[0]["level"])
            print("  %s, %.1f min, %.0f m walked: %d went along" % (
                hm(scan["at"]), scan["length"] / 60_000, walked, len(along)))
            for device, span in along[:12]:
                print("    %-17s %-5d %4.0f m  %s" % (device["address"], device["level"], span, describe(device)))
            if len(along) > 12:
                print("    … and %d more" % (len(along) - 12))
        else:
            print("  %s, %.1f min: no route" % (hm(scan["at"]), scan["length"] / 60_000))
    if went:
        many = [(address, n) for address, n in went.items() if n >= 2]
        many.sort(key=lambda pair: -pair[1])
        if many:
            print("  Went along on more than one walk: %d" % len(many))
            for address, n in many[:20]:
                known = next((r for r in by_address.values() if r["address"] == address), None)
                what = (" ".join(sorted(known["names"])) or describe({"adverts": known["adverts"], "name": None})) if known else "?"
                print("    %-17s %d walks  %s" % (address, n, what))
        else:
            print("  No device went along on more than one walk.")


# ---------- rhythm ----------

def section_rhythm(raw):
    print("\n== rhythm ==")
    if not raw or not raw.logs:
        print("No raw logs.")
        return
    print("From %d raw logs: device addresses, messages and timing (not the way the phone was used)." % raw.logs)

    for dataset, title in (("long", "Long recordings"), ("short", "Short scans")):
        kinds = raw.rot.get(dataset)
        if not kinds:
            continue
        print("\n%s: how long an address lasts inside one scan" % title)
        print("  %-10s %9s %12s %9s %10s %10s" % ("kind", "per scan", "addresses", ">=2 msgs", "median", "longest"))
        for kind in ("PUBLIC", "STATIC", "CHANGING", "THROWAWAY", "UNKNOWN"):
            entry = kinds.get(kind)
            if not entry or not entry["addresses"]:
                continue
            per_scan = median(count for count, _ in entry["per_log"]) if entry["per_log"] else 0
            lifetimes = entry["lifetimes"]
            med = gap_text(median(lifetimes)) if lifetimes else "-"
            long = gap_text(max(lifetimes)) if lifetimes else "-"
            print("  %-10s %9.1f %12d %9d %10s %10s" % (kind, per_scan, entry["addresses"], entry["repeated"], med, long))

    print("\nAdvertising intervals (same device, consecutive messages):")
    print("  %-28s %10s %10s %10s %9s %10s" % ("label", "messages", "median", "p90", "<1 s", "same advert"))
    for label, count in raw.label_msgs.most_common(15):
        gaps = raw.gaps_any.get(label) or []
        same = raw.gaps_same.get(label) or []
        if not gaps:
            continue
        quick = 100.0 * sum(1 for g in gaps if g < 1000) / len(gaps)
        print("  %-28s %10d %10s %10s %8.0f%% %10s" % (
            label[:28], count, gap_text(median(gaps)), gap_text(p90(gaps)), quick,
            gap_text(median(same)) if same else "-"))

    if raw.long_rates:
        print("\nMessages and new addresses per minute in the long scans:")
        for at in sorted(raw.long_rates):
            r = raw.long_rates[at]
            minutes = r["minutes"]
            fresh = r["new"]
            avg_new = sum(fresh) / max(len(fresh), 1)
            print("  %s %5.1f min |%s| %d msgs/min (%d–%d), %.0f new addresses/min" % (
                hm(at), r["span"], bars(minutes), round(r["messages"] / max(r["span"], 0.01)),
                min(minutes), max(minutes), avg_new))


# ---------- signals ----------

def section_signals(raw, short, long):
    print("\n== signals ==")
    print("Makers, services and blocks of every advert heard, with what the app explains and what it does not.")
    addr_adverts = defaultdict(set)
    for scan in short + long:
        for device in scan["devices"]:
            for one in device["adverts"]:
                addr_adverts[device["address"]].add(one)
    if raw:
        for address, advs in raw.addr_adverts.items():
            addr_adverts[address].update(advs)
    sig_addr_advs = defaultdict(lambda: defaultdict(set))
    all_adverts = set(raw.advert_msgs) if raw else set()
    for address, advs in addr_adverts.items():
        for one in advs:
            all_adverts.add(one)
            sig_addr_advs[advert_info(one)["shape"]][address].add(one)

    def weight(one):
        return (raw.advert_msgs.get(one, 0) if raw else 0) or 1

    signatures = {}
    for one in all_adverts:
        info = advert_info(one)
        entry = signatures.setdefault(info["shape"], {"info": info, "adverts": set(), "msgs": 0})
        entry["adverts"].add(one)
        entry["msgs"] += weight(one)
    for shape, entry in signatures.items():
        entry["addresses"] = sig_addr_advs.get(shape, {})
    if not signatures:
        print("No adverts found.")
        return
    counts = Counter()
    for entry in signatures.values():
        counts[entry["info"]["status"]] += 1
    by_status = Counter()
    for entry in signatures.values():
        by_status[entry["info"]["status"]] += entry["msgs"]
    total_msgs = sum(by_status.values()) or 1
    print("Signatures (same blocks and first bytes): %d — typed %d, maker only %d, unknown %d; messages: %.0f%% typed, %.0f%% maker only, %.0f%% unknown." % (
        len(signatures), counts["typed"], counts["maker only"], counts["unknown"],
        100 * by_status["typed"] / total_msgs, 100 * by_status["maker only"] / total_msgs, 100 * by_status["unknown"] / total_msgs))

    # blocks
    block_msgs, block_adverts, block_addrs = Counter(), defaultdict(set), defaultdict(set)
    for shape, entry in signatures.items():
        for kind, _ in entry["info"]["blocks"]:
            block_msgs[kind] += entry["msgs"]
            block_adverts[kind].update(entry["adverts"])
            block_addrs[kind].update(entry["addresses"].keys())
    print("\nBlocks (types of what an advert says):")
    print("  %-6s %-22s %10s %10s %8s" % ("type", "what", "messages", "adverts", "addresses"))
    for kind, count in block_msgs.most_common():
        flag = "  <-- not an assigned type" if kind not in ASSIGNED_BLOCKS else ""
        print("  %02X     %-22s %10d %10d %8d%s" % (kind, BLOCK_NAMES.get(kind, "?"), count, len(block_adverts[kind]), len(block_addrs[kind]), flag))

    # companies and services
    comp_msgs, comp_addrs, comp_sigs, comp_adverts = Counter(), defaultdict(set), defaultdict(set), defaultdict(set)
    serv_msgs, serv_addrs, serv_sigs, serv_adverts = Counter(), defaultdict(set), defaultdict(set), defaultdict(set)
    for shape, entry in signatures.items():
        for cid in set(entry["info"]["companies"]):
            comp_msgs[cid] += entry["msgs"]
            comp_addrs[cid].update(entry["addresses"].keys())
            comp_sigs[cid].add(shape)
            comp_adverts[cid].update(entry["adverts"])
        for sid in entry["info"]["services"]:
            serv_msgs[sid] += entry["msgs"]
            serv_addrs[sid].update(entry["addresses"].keys())
            serv_sigs[sid].add(shape)
            serv_adverts[sid].update(entry["adverts"])
    if comp_msgs:
        print("\nCompanies (block FF):")
        print("  %-6s %-30s %10s %10s %8s" % ("id", "name", "messages", "addresses", "adverts"))
        for cid, count in comp_msgs.most_common(20):
            name = company_name(cid) or "(not in the list)"
            print("  %04X   %-30s %10d %10d %8d" % (cid, name[:30], count, len(comp_addrs[cid]), len(comp_adverts[cid])))
    if serv_msgs:
        print("\nServices (block 16, 02, 03):")
        print("  %-6s %-30s %10s %10s %8s" % ("id", "name", "messages", "addresses", "adverts"))
        for sid, count in serv_msgs.most_common(20):
            name = service_name(sid) or "(not in the list)"
            print("  %04X   %-30s %10d %10d %8d" % (sid, name[:30], count, len(serv_addrs[sid]), len(serv_adverts[sid])))

    # payloads that change within one address: where and how much
    def variability(shape):
        per_address = sig_addr_advs.get(shape, {})
        multiple = varying = length_varies = max_distinct = 0
        positions = Counter()
        for advs in per_address.values():
            if len(advs) < 2:
                continue
            multiple += 1
            max_distinct = max(max_distinct, len(advs))
            blobs = [bytes.fromhex(a) for a in advs]
            if len({len(b) for b in blobs}) > 1:
                length_varies += 1
                continue
            varying += 1
            for i in range(len(blobs[0])):
                if len({b[i] for b in blobs}) > 1:
                    positions[i] += 1
        return len(per_address), multiple, varying, length_varies, max_distinct, positions

    def show(shape, entry):
        addrs, multiple, varying, length_varies, max_distinct, positions = variability(shape)
        info = entry["info"]
        print("  [%s] %-28s msgs %-7d addresses %-5d adverts %-3d" % (
            info["status"], info["label"][:28], entry["msgs"], addrs, len(entry["adverts"])))
        print("      shape %s" % shape)
        if multiple:
            pos = ", ".join("%d(%d)" % pair for pair in positions.most_common(8))
            print("      payload differs in %d of %d addresses; up to %d values; changing bytes%s%s" % (
                multiple, addrs, max_distinct, (": " + pos) if pos else "",
                "; length differs in %d" % length_varies if length_varies else ""))

    unexplained = [entry for entry in signatures.values() if entry["info"]["status"] != "typed"]
    unexplained.sort(key=lambda e: -e["msgs"])
    print("\nSignatures the app does not give a type to (top 25 by messages):")
    for entry in unexplained[:25]:
        show(entry["info"]["shape"], entry)
    if len(unexplained) > 25:
        print("  … and %d more, each with fewer messages" % (len(unexplained) - 25))
    typed = [entry for entry in signatures.values() if entry["info"]["status"] == "typed"]
    typed.sort(key=lambda e: -e["msgs"])
    if typed:
        print("\nSignatures the app knows (top 10 by messages):")
        for entry in typed[:10]:
            show(entry["info"]["shape"], entry)

    # Wi-Fi data elements, briefly
    ids, prefixes = defaultdict(set), defaultdict(set)
    for scan in short + long:
        for point in scan["points"]:
            bssid = (point.get("bssid") or "").upper()
            if not bssid:
                continue
            for element in point.get("elements") or []:
                eid = element.get("first")
                data = element.get("second") or ""
                ids[eid].add(bssid)
                if eid == 221 and len(data) >= 8:
                    prefixes[data[:8].lower()].add(bssid)
    if ids:
        print("\nWi-Fi beacon elements (one count per access point):")
        line = ", ".join("%s %d" % (WI_FI_ELEMENTS.get(eid, "%02X" % eid), len(aps)) for eid, aps in
                         sorted(ids.items(), key=lambda kv: -len(kv[1]))[:12] if eid is not None)
        print("  " + line)
        if prefixes:
            top = sorted(prefixes.items(), key=lambda kv: -len(kv[1]))[:10]
            parts = []
            for prefix, aps in top:
                who = CARDS.get(prefix[:6].upper())
                parts.append("%s %s x%d" % (prefix, who or "?", len(aps)))
            print("  vendor data 221: " + "; ".join(parts))


# ---------- unexplained ----------

def section_unexplained(raw, short, long):
    print("\n== unexplained ==")
    if not raw:
        print("No raw logs.")
        return
    print("Deeper look at the signatures the app does not type: kinds of addresses, names, sizes, siblings, payloads.")
    kinds = dict(raw.addr_kind)
    names, addr_advs, scans_of = defaultdict(set), defaultdict(set), defaultdict(int)
    for scan in short + long:
        for device in scan["devices"]:
            address = device["address"]
            addr_advs[address].update(device["adverts"])
            kinds.setdefault(address, device["kind"])
            scans_of[address] += 1
            if device.get("name"):
                names[address].add(device["name"])
    for address, advs in raw.addr_adverts.items():
        addr_advs[address].update(advs)
    for address, advs in addr_advs.items():
        for one in advs:
            if advert_info(one)["name"]:
                names[address].add(advert_info(one)["name"])
    sig = defaultdict(lambda: {"advs": set(), "addrs": set()})

    def touch(adv):
        entry = sig[advert_info(adv)["shape"]]
        entry["advs"].add(adv)
        return entry

    for adv in raw.advert_msgs:
        touch(adv)
    for address, advs in addr_advs.items():
        for adv in advs:
            touch(adv)["addrs"].add(address)
    for entry in sig.values():
        entry["msgs"] = sum(raw.advert_msgs.get(a, 0) or 1 for a in entry["advs"])
    label_of = {shape: advert_info(max(entry["advs"], key=lambda a: raw.advert_msgs.get(a, 0)))
                for shape, entry in sig.items()}
    untyped = sorted([sh for sh in sig if label_of[sh]["status"] != "typed"], key=lambda sh: -sig[sh]["msgs"])
    for shape in untyped[:15]:
        entry, info = sig[shape], label_of[shape]
        addrs = entry["addrs"]
        print("\n[%s] %s  —  %d msgs, %d addresses, %d adverts" % (
            info["status"], info["label"], entry["msgs"], len(addrs), len(entry["advs"])))
        print("  kinds: %s" % ", ".join("%s %d" % pair for pair in Counter(kinds.get(a, "?") for a in addrs).most_common()))
        seen = [scans_of.get(a, 0) for a in addrs]
        print("  scans per address: once %d, 2-4 %d, 5+ %d" % (
            sum(1 for n in seen if n <= 1), sum(1 for n in seen if 2 <= n <= 4), sum(1 for n in seen if n >= 5)))
        allnames = Counter()
        for a in addrs:
            for one in names[a]:
                allnames[one] += 1
        if allnames:
            print("  names: %s" % ", ".join("%s (%d)" % pair for pair in allnames.most_common(10)))
        print("  advert sizes (bytes): %s" % ", ".join(
            "%d x%d" % pair for pair in sorted(Counter(len(a) // 2 for a in entry["advs"]).items())))
        sib = Counter()
        for a in addrs:
            for adv in addr_advs[a]:
                other = advert_info(adv)["shape"]
                if other != shape:
                    sib[other] += 1
        if sib:
            print("  sibling adverts of the same addresses: %s" % "; ".join(
                "%s [%s] x%d" % (other, label_of[other]["label"] if other in label_of else "?", n)
                for other, n in sib.most_common(5)))
        else:
            print("  sibling adverts of the same addresses: none")
        total = own = 0
        for a in addrs:
            try:
                mac = bytes.fromhex(a.replace(":", ""))
            except ValueError:
                continue
            for adv in addr_advs[a]:
                if advert_info(adv)["shape"] == shape:
                    total += 1
                    if mac in bytes.fromhex(adv):
                        own += 1
        if total and own:
            print("  own address inside the advert: %d of %d address-advert pairs" % (own, total))
        for one in sorted(entry["advs"], key=lambda a: -raw.advert_msgs.get(a, 0))[:2]:
            print("  sample (%d msgs): %s" % (raw.advert_msgs.get(one, 0), one if len(one) <= 120 else one[:120] + "…"))
    if len(untyped) > 15:
        print("\n… and %d more signatures without a type." % (len(untyped) - 15))


# ---------- main ----------

def main():
    if len(sys.argv) < 2 or not Path(sys.argv[1]).is_dir():
        sys.exit(__doc__)
    folder = Path(sys.argv[1])
    wanted = sys.argv[2:] or ["devices", "rhythm", "signals"]
    all_sections = ("devices", "rhythm", "signals", "unexplained")
    unknown = [w for w in wanted if w not in all_sections]
    if unknown:
        sys.exit("Unknown section(s): %s\n%s" % (", ".join(unknown), __doc__))
    load_assets()
    short, long = load_snapshots(folder)
    raw = None
    if any(w in wanted for w in ("rhythm", "signals", "unexplained")):
        raw = Raw()
        summarise_logs(folder, raw)
    if "devices" in wanted:
        section_devices(short, long)
    if "rhythm" in wanted:
        section_rhythm(raw)
    if "signals" in wanted:
        section_signals(raw, short, long)
    if "unexplained" in wanted:
        section_unexplained(raw, short, long)


if __name__ == "__main__":
    main()
