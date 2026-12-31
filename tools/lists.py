#!/usr/bin/env python3
"""Makes the lists of makers in the app's assets from the public ones. Run it to update them; do not edit them by hand.

companies.txt, services.txt: Bluetooth SIG, assigned numbers. oui.txt: IEEE, who made a network card (MA-L only).
"""
import csv
import io
import re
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


write("companies.txt", ((n, short(x)) for n, x in yaml(get(SIG + "company_identifiers/company_identifiers.yaml"), "value")))
write("services.txt", ((n, short(x)) for n, x in yaml(get(SIG + "uuids/member_uuids.yaml"), "uuid")))
write("oui.txt", {r["Assignment"]: short(r["Organization Name"]) for r in csv.DictReader(io.StringIO(get(IEEE)))}.items())
