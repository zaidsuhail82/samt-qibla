#!/usr/bin/env python3
"""
Builds the offline place file (places.bin) from GeoNames.

GeoNames data: https://www.geonames.org, licensed under Creative Commons Attribution 4.0.
Files used: cities500.zip (about 238,000 places with 500+ people), admin1CodesASCII.txt, countryInfo.txt.

Usage:
  python3 tools/build_atlas.py --download --cache .geonames --out app/src/main/assets/atlas/places.bin
  python3 tools/build_atlas.py --fixture --out app/src/test/resources/atlas_fixture.bin

File layout (little-endian), read by AtlasFile.kt:
  header 64 bytes: magic "SAMTPL02", u32 count, u32 countries, u32 admin1, u32 offRecords, u32 offCells,
                   u32 offNames, u32 offSearch, u32 offKeys, u32 offCountries, u32 offAdmin1,
                   u32 cellsLat (180), u32 cellsLon (360), u32 dataDate (yyyymmdd), u32 searchEntries
  records: 24 bytes each, sorted by 1x1 degree cell, then by population (largest first):
           i32 lat*1e6, i32 lon*1e6, u32 population, u32 nameOffset, u32 keyOffset, u16 country, u16 admin1
  cells:   (180*360 + 1) x u32, first record index of each cell
  names:   u16 length + UTF-8 bytes per place
  keys:    u8 length + ASCII search key
  search:  u32 record index (top bit set for an alternate name) + u32 key offset per entry, sorted by key then
           population. Each place has entries
           for its name and its ASCII name, and big places also for a few Latin-script alternate names
           (so "Mecca" finds Makkah and "Zurich" finds Zürich).
  countries: 2 ASCII bytes code + u16 length + UTF-8 name
  admin1:  u16 length + UTF-8 name
"""
import argparse
import datetime
import io
import os
import re
import struct
import sys
import time
import unicodedata
import urllib.request
import zipfile

BASE = "https://download.geonames.org/export/dump/"
FILES = ["cities500.zip", "admin1CodesASCII.txt", "countryInfo.txt"]
NO_ADMIN = 0xFFFF


def download(cache):
    os.makedirs(cache, exist_ok=True)
    for name in FILES:
        path = os.path.join(cache, name)
        if os.path.exists(path) and os.path.getsize(path) > 1000:
            print(f"cached {name}")
            continue
        for attempt in range(1, 6):
            try:
                print(f"downloading {name} (try {attempt})")
                req = urllib.request.Request(BASE + name, headers={"User-Agent": "samt-qibla-build"})
                with urllib.request.urlopen(req, timeout=120) as r:
                    data = r.read()
                if len(data) < 1000:
                    raise IOError("file too small")
                with open(path, "wb") as f:
                    f.write(data)
                break
            except Exception as e:  # noqa: BLE001
                print(f"  failed: {e}")
                if attempt == 5:
                    raise
                time.sleep(10 * attempt)


# Letters that do not split into a base letter and an accent. Must match AtlasFile.normalize in the app.
SPECIAL = {"ß": "ss", "æ": "ae", "œ": "oe", "ø": "o", "ł": "l", "đ": "d", "ð": "d", "þ": "th", "ı": "i",
           "ħ": "h", "ŧ": "t", "ŀ": "l", "ĸ": "k", "ŋ": "n"}
APOSTROPHES = "'’ʼ`´‘ʻ"


def alternate_cap(pop):
    """How many Latin-script alternate names a place gets in the search: more for bigger places."""
    if pop >= 1_000_000:
        return 80
    if pop >= 100_000:
        return 20
    if pop >= 50_000:
        return 8
    return 0


def search_key(name):
    s = unicodedata.normalize("NFKD", name)
    s = "".join(c for c in s if not unicodedata.combining(c)).lower()
    s = "".join(SPECIAL.get(c, c) for c in s if c not in APOSTROPHES)
    s = re.sub(r"[^a-z0-9]+", " ", s).strip()
    return s.encode("ascii", "ignore")[:255]


def is_latin(text):
    for ch in text:
        if ch.isalpha():
            try:
                if "LATIN" not in unicodedata.name(ch):
                    return False
            except ValueError:
                return False
    return True


def keys_for(name, ascii_name, alternates, pop):
    """Search keys for a place as (key, is_alternate) pairs; the place's own names come first."""
    keys = []
    seen = set()
    for k in (search_key(name), search_key(ascii_name)):
        if k and k not in seen:
            seen.add(k)
            keys.append((k, False))
    cap = alternate_cap(pop)
    if cap and alternates:
        extra = 0
        for alt in alternates.split(","):
            alt = alt.strip()
            if len(alt) < 4 or alt.isupper() or not is_latin(alt):
                continue
            k = search_key(alt)
            if len(k) >= 3 and k not in seen:
                seen.add(k)
                keys.append((k, True))
                extra += 1
                if extra >= cap:
                    break
    return keys


def read_geonames(cache):
    countries = {}
    with open(os.path.join(cache, "countryInfo.txt"), encoding="utf-8") as f:
        for line in f:
            if line.startswith("#") or not line.strip():
                continue
            p = line.rstrip("\n").split("\t")
            countries[p[0]] = p[4]
    admin1 = {}
    with open(os.path.join(cache, "admin1CodesASCII.txt"), encoding="utf-8") as f:
        for line in f:
            p = line.rstrip("\n").split("\t")
            if len(p) >= 2:
                admin1[p[0]] = p[1]
    places = []
    with zipfile.ZipFile(os.path.join(cache, "cities500.zip")) as z:
        with z.open("cities500.txt") as raw:
            for line in io.TextIOWrapper(raw, encoding="utf-8"):
                p = line.rstrip("\n").split("\t")
                if len(p) < 15:
                    continue
                name, ascii_name, alternates = p[1], p[2] or p[1], p[3]
                lat, lon = float(p[4]), float(p[5])
                cc, a1 = p[8], p[10]
                pop = int(p[14] or 0)
                places.append((name, ascii_name, lat, lon, cc, f"{cc}.{a1}" if a1 else "", pop, alternates))
    return places, countries, admin1


FIXTURE = [
    # name, ascii, lat, lon, country, admin1 code, population, alternate names
    ("Slough", "Slough", 51.50949, -0.59541, "GB", "GB.ENG", 164455, ""),
    ("Windsor", "Windsor", 51.48333, -0.60000, "GB", "GB.ENG", 32184, ""),
    ("Maidenhead", "Maidenhead", 51.52279, -0.71986, "GB", "GB.ENG", 63580, ""),
    ("London", "London", 51.50853, -0.12574, "GB", "GB.ENG", 8961989, "Londres,Londra,LON"),
    ("Sloane Square", "Sloane Square", 51.49230, -0.15640, "GB", "GB.ENG", 1000, ""),
    ("Makkah", "Makkah", 21.42664, 39.82563, "SA", "SA.14", 1578722, "Mecca,Mekka,La Mecque,مكة"),
    ("Medina", "Medina", 24.46861, 39.61417, "SA", "SA.05", 1300000, "Al Madinah,Madinah,المدينة"),
    ("Lahore", "Lahore", 31.55800, 74.35071, "PK", "PK.04", 6310888, ""),
    ("São Paulo", "Sao Paulo", -23.54750, -46.63611, "BR", "BR.27", 10021295, ""),
    ("Suva", "Suva", -18.14161, 178.44149, "FJ", "FJ.C", 77366, ""),
    ("Apia", "Apia", -13.83333, -171.76666, "WS", "WS.11", 40407, ""),
    ("Longyearbyen", "Longyearbyen", 78.22334, 15.64689, "SJ", "", 2060, ""),
    ("Zürich", "Zuerich", 47.36667, 8.55000, "CH", "CH.ZH", 341730, "Zurich,Zurigo"),
    ("Łódź", "Lodz", 51.75000, 19.46667, "PL", "", 768755, ""),
    ("N'Djamena", "N'Djamena", 12.10672, 15.04440, "TD", "", 721081, "Fort-Lamy"),
    ("Islamabad", "Islamabad", 33.72148, 73.04329, "PK", "", 1014825, ""),
    ("Chattogram", "Chattogram", 22.33840, 91.83168, "BD", "", 2581643, "Chittagong,Islamabad"),
]
FIXTURE_COUNTRIES = {"GB": "United Kingdom", "SA": "Saudi Arabia", "PK": "Pakistan", "BR": "Brazil",
                     "FJ": "Fiji", "WS": "Samoa", "SJ": "Svalbard and Jan Mayen", "CH": "Switzerland",
                     "PL": "Poland", "TD": "Chad", "BD": "Bangladesh"}
FIXTURE_ADMIN1 = {"GB.ENG": "England", "SA.14": "Makkah Region", "SA.05": "Madinah Region",
                  "PK.04": "Punjab", "BR.27": "São Paulo", "FJ.C": "Central", "WS.11": "Tuamasaga",
                  "CH.ZH": "Zurich"}


def cell_of(lat, lon):
    li = min(179, max(0, int((lat + 90.0) // 1)))
    lo = int((lon + 180.0) // 1) % 360
    return li * 360 + lo


def write(places, countries, admin1, out):
    country_codes = sorted({p[4] for p in places})
    country_index = {c: i for i, c in enumerate(country_codes)}
    admin_codes = sorted({p[5] for p in places if p[5] and p[5] in admin1})
    admin_index = {c: i for i, c in enumerate(admin_codes)}
    if len(admin_codes) >= NO_ADMIN or len(country_codes) >= 0xFFFF:
        raise SystemExit("too many regions for u16")

    order = sorted(range(len(places)), key=lambda i: (cell_of(places[i][2], places[i][3]), -places[i][6]))
    names = bytearray()
    keys = bytearray()
    recs = bytearray()
    entries = []
    cells = [0] * (180 * 360 + 1)
    for ri, pi in enumerate(order):
        name, ascii_name, lat, lon, cc, a1, pop, alternates = places[pi]
        nb = name.encode("utf-8")[:65535]
        name_off = len(names)
        names += struct.pack("<H", len(nb)) + nb
        first_key_off = None
        for k, alt in keys_for(name, ascii_name, alternates, pop) or [(b"", False)]:
            key_off = len(keys)
            keys += struct.pack("<B", len(k)) + k
            if first_key_off is None:
                first_key_off = key_off
            if k:
                # The top bit marks an alternate name, which ranks lower in the results.
                entries.append((k, -pop, ri | (0x80000000 if alt else 0), key_off))
        recs += struct.pack("<iiIIIHH", round(lat * 1e6), round(lon * 1e6), min(pop, 0xFFFFFFFF), name_off,
                            first_key_off, country_index[cc], admin_index.get(a1, NO_ADMIN))
        cells[cell_of(lat, lon) + 1] += 1
    for i in range(1, len(cells)):
        cells[i] += cells[i - 1]
    search = bytearray()
    entries.sort()
    for _k, _p, ri, key_off in entries:
        search += struct.pack("<II", ri, key_off)
    ctab = bytearray()
    for c in country_codes:
        n = countries.get(c, c).encode("utf-8")
        ctab += c.encode("ascii")[:2].ljust(2, b"?") + struct.pack("<H", len(n)) + n
    atab = bytearray()
    for a in admin_codes:
        n = admin1[a].encode("utf-8")
        atab += struct.pack("<H", len(n)) + n
    cell_bytes = struct.pack(f"<{len(cells)}I", *cells)

    off = 64
    off_rec = off; off += len(recs)
    off_cells = off; off += len(cell_bytes)
    off_names = off; off += len(names)
    off_search = off; off += len(search)
    off_keys = off; off += len(keys)
    off_c = off; off += len(ctab)
    off_a = off; off += len(atab)
    date = int(datetime.date.today().strftime("%Y%m%d"))
    header = b"SAMTPL02" + struct.pack("<14I", len(places), len(country_codes), len(admin_codes), off_rec, off_cells,
                                       off_names, off_search, off_keys, off_c, off_a, 180, 360, date, len(entries))
    assert len(header) == 64
    os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
    with open(out, "wb") as f:
        f.write(header + recs + cell_bytes + names + search + keys + ctab + atab)
    print(f"wrote {out}: {len(places)} places, {len(entries)} search names, {len(country_codes)} countries, "
          f"{len(admin_codes)} regions, {off / 1e6:.1f} MB")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--download", action="store_true")
    ap.add_argument("--cache", default=".geonames")
    ap.add_argument("--fixture", action="store_true")
    ap.add_argument("--out", required=True)
    a = ap.parse_args()
    if a.fixture:
        write(FIXTURE, FIXTURE_COUNTRIES, FIXTURE_ADMIN1, a.out)
        return
    if a.download:
        download(a.cache)
    places, countries, admin1 = read_geonames(a.cache)
    if len(places) < 100000:
        raise SystemExit(f"only {len(places)} places read, refusing to build a thin atlas")
    write(places, countries, admin1, a.out)


if __name__ == "__main__":
    sys.exit(main())
