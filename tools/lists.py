#!/usr/bin/env python3
"""Makes the lists of makers and satellites in the app's assets from the public ones. Run it to update them; do not edit them by hand.
With the name of a list (satellites) only that one.

companies.txt, services.txt: Bluetooth SIG, assigned numbers. oui.txt: IEEE, who made a network card (MA-L only).
satellites.txt: IGS, the navigation satellites in service (number, name, launch, model, sending power); CelesTrak, the helper ones.
"""
import csv
import io
import re
import sys
import urllib.request
from pathlib import Path

ASSETS = Path(__file__).parent.parent / "android/app/src/main/assets"
SIG = "https://bitbucket.org/bluetooth-SIG/public/raw/main/assigned_numbers/"
IEEE = "https://standards-oui.ieee.org/oui/oui.csv"
# What companies add to their names. Only at the end, and again while something goes away.
ENDINGS = re.compile(
    r"[\s,.]*\b(incorporated|inc|llc|l\.l\.c|ltd|limited|gmbh( & co\.? kg)?|co|corp|corporation|company|s\.?p\.?a|s\.?a\.?s?|"
    r"s\.?r\.?l|b\.?v|n\.?v|a/?s|ag|ab|oy|plc|pty|kg|international|technologies|electronics)\b[\s.,]*$", re.I)


def get(url):
    ask = urllib.request.Request(url, headers={"User-Agent": "curl/8"})
    return urllib.request.urlopen(ask, timeout=120).read().decode("utf-8-sig")


def short(name):
    name = re.sub(r"\s*\((formerly|fka).*?\)", "", " ".join(name.split()), flags=re.I)
    while True:
        cut = ENDINGS.sub("", name).strip(" ,")
        if cut == name or len(cut) < 2:
            break
        name = cut
    # Some lists shout.
    return name.title() if name.isupper() and len(name) > 5 else name


def yaml(text, key):
    """Enough for these files: a number, then its name on the next line."""
    for number, name in re.findall(rf"- {key}: 0x([0-9A-Fa-f]+)\s*\n\s+name: (.+)", text):
        yield number.upper().zfill(4), name.strip().strip("'\"").replace("''", "'")


def write(name, rows):
    rows = sorted(set(rows))
    assert len(rows) > 50, name
    (ASSETS / name).write_text("".join(f"{a}\t{b}\n" for a, b in rows))
    print(name, len(rows))


IGS = "https://files.igs.org/pub/station/general/igs_satellite_metadata.snx"
SBAS = "https://celestrak.org/NORAD/elements/gp.php?GROUP=sbas&FORMAT=csv"
SYSTEMS = {"G": "GPS", "R": "GLONASS", "E": "Galileo", "C": "BeiDou", "J": "QZSS", "I": "NavIC"}


def called(system, number, text):
    """ "BEIDOU 3M17" -> "BeiDou-3 M17". Without what is in brackets, which is the number on its body."""
    name = re.sub(r"\s*\(.*?\)", "", text).strip()
    if "?" in name:
        return f"{system} {number[1:]}"
    name = re.sub(r"^BEIDOU[ -]?3 ?", "BeiDou-3 ", name)
    for shout, normal in (("BEIDOU", "BeiDou"), ("GALILEO", "Galileo"), ("NAVSTAR", "Navstar"), ("COSMOS", "Cosmos"), ("MICHIBIKI", "Michibiki")):
        name = name.replace(shout, normal)
    return name


def satellites():
    part, ids, now, power = None, {}, {}, {}
    for line in get(IGS).splitlines():
        if line[:1] in "+-":
            part = line[1:].split()[0] if line[0] == "+" else None
        elif line[:1] == " " and part == "SATELLITE/IDENTIFIER":
            ids[line.split()[0]] = (line.split()[3], line.split(None, 4)[4])
        elif line[:1] == " " and part == "SATELLITE/PRN":
            body, _, until, number = line.split()[:4]
            if until.startswith("0000"):
                now[number] = body
        elif line[:1] == " " and part == "SATELLITE/TX_POWER":
            power[line.split()[0]] = line.split()[3]
    for number, body in now.items():
        model, about = ids[body]
        system = SYSTEMS[number[0]]
        # Android counts the Japanese ones from 193.
        n = int(number[1:]) + (192 if number[0] == "J" else 0)
        launched, name = re.match(r"Launched (\S+); ([^;]*)", about).groups()
        yield f"{system} {n}", "\t".join((called(system, body, name), launched, model, power.get(body, "")))
    for row in csv.DictReader(io.StringIO(get(SBAS))):
        if m := re.match(r"(.+?) \((?:(\w+)/)?PRN (\d+)\)", row["OBJECT_NAME"]):
            if m[2] != "QZSS":
                yield f"SBAS {m[3]}", "\t".join((called("SBAS", m[3], m[1]), row["OBJECT_ID"][:4], m[2] or "", ""))


if sys.argv[1:] != ["satellites"]:
    write("companies.txt", ((n, short(x)) for n, x in yaml(get(SIG + "company_identifiers/company_identifiers.yaml"), "value")))
    write("services.txt", ((n, short(x)) for n, x in yaml(get(SIG + "uuids/member_uuids.yaml"), "uuid")))
    write("oui.txt", {r["Assignment"]: short(r["Organization Name"]) for r in csv.DictReader(io.StringIO(get(IEEE)))}.items())
write("satellites.txt", satellites())
