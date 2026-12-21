#!/usr/bin/env python3
"""
Builds the offline place file (places.bin) from GeoNames.

GeoNames data: https://www.geonames.org, licensed under Creative Commons Attribution 4.0.
Files used: cities500.zip (about 238,000 places with 500+ people), admin1CodesASCII.txt, countryInfo.txt.

Usage:
  python3 tools/build_atlas.py --download --cache .geonames --out app/src/main/assets/atlas/places.bin
  python3 tools/build_atlas.py --fixture --out app/src/test/resources/atlas_fixture.bin

File layout (little-endian), read by AtlasFile.kt:
  header 72 bytes: magic "SAMTPL03", u32 count, u32 countries, u32 admin1, u32 offRecords, u32 offCells,
                   u32 offNames, u32 offSearch, u32 offKeys, u32 offCountries, u32 offAdmin1,
                   u32 cellsLat (180), u32 cellsLon (360), u32 dataDate (yyyymmdd), u32 searchEntries,
                   u32 offTimeZones, u32 timeZones
  records: 28 bytes each, sorted by 1x1 degree cell, then by population (largest first):
           i32 lat*1e6, i32 lon*1e6, u32 population, u32 nameOffset, u32 keyOffset, u16 country, u16 admin1,
           u16 timeZone, u16 reserved
  cells:   (180*360 + 1) x u32, first record index of each cell
  names:   u16 length + UTF-8 bytes per place
  keys:    u8 length + ASCII search key
  search:  u32 record index (top bit set for an alternate name) + u32 key offset per entry, sorted by key then
           population. Each place has entries
           for its name and its ASCII name, and big places also for a few Latin-script alternate names
           (so "Mecca" finds Makkah and "Zurich" finds Zürich).
  countries: 2 ASCII bytes code + u16 length + UTF-8 name
  admin1:  u16 length + UTF-8 name
  time zones: u16 length + ASCII IANA name (e.g. Europe/London)

With --mosques, also writes the mosque list (tools/data/mosques.tsv, from Wikidata) with each mosque's time
zone taken from the nearest place.
"""
import argparse
import datetime
import io
import math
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
                tz = p[17] if len(p) > 17 else ""
                places.append((name, ascii_name, lat, lon, cc, f"{cc}.{a1}" if a1 else "", pop, alternates, tz))
    return places, countries, admin1


FIXTURE = [
    # name, ascii, lat, lon, country, admin1 code, population, alternate names, time zone
    ("Slough", "Slough", 51.50949, -0.59541, "GB", "GB.ENG", 164455, "", "Europe/London"),
    ("Windsor", "Windsor", 51.48333, -0.60000, "GB", "GB.ENG", 32184, "", "Europe/London"),
    ("Maidenhead", "Maidenhead", 51.52279, -0.71986, "GB", "GB.ENG", 63580, "", "Europe/London"),
    ("London", "London", 51.50853, -0.12574, "GB", "GB.ENG", 8961989, "Londres,Londra,LON", "Europe/London"),
    ("Sloane Square", "Sloane Square", 51.49230, -0.15640, "GB", "GB.ENG", 1000, "", "Europe/London"),
    ("Makkah", "Makkah", 21.42664, 39.82563, "SA", "SA.14", 1578722, "Mecca,Mekka,La Mecque,مكة", "Asia/Riyadh"),
    ("Medina", "Medina", 24.46861, 39.61417, "SA", "SA.05", 1300000, "Al Madinah,Madinah,المدينة", "Asia/Riyadh"),
    ("Lahore", "Lahore", 31.55800, 74.35071, "PK", "PK.04", 6310888, "", "Asia/Karachi"),
    ("São Paulo", "Sao Paulo", -23.54750, -46.63611, "BR", "BR.27", 10021295, "", "America/Sao_Paulo"),
    ("Suva", "Suva", -18.14161, 178.44149, "FJ", "FJ.C", 77366, "", "Pacific/Fiji"),
    ("Apia", "Apia", -13.83333, -171.76666, "WS", "WS.11", 40407, "", "Pacific/Apia"),
    ("Longyearbyen", "Longyearbyen", 78.22334, 15.64689, "SJ", "", 2060, "", "Arctic/Longyearbyen"),
    ("Zürich", "Zuerich", 47.36667, 8.55000, "CH", "CH.ZH", 341730, "Zurich,Zurigo", "Europe/Zurich"),
    ("Łódź", "Lodz", 51.75000, 19.46667, "PL", "", 768755, "", "Europe/Warsaw"),
    ("N'Djamena", "N'Djamena", 12.10672, 15.04440, "TD", "", 721081, "Fort-Lamy", "Africa/Ndjamena"),
    ("Islamabad", "Islamabad", 33.72148, 73.04329, "PK", "", 1014825, "", "Asia/Karachi"),
    ("Chattogram", "Chattogram", 22.33840, 91.83168, "BD", "", 2581643, "Chittagong,Islamabad", "Asia/Dhaka"),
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

    tz_names = sorted({p[8] for p in places if p[8]})
    tz_index = {t: i for i, t in enumerate(tz_names)}
    if len(tz_names) >= 0xFFFF:
        raise SystemExit("too many time zones for u16")
    order = sorted(range(len(places)), key=lambda i: (cell_of(places[i][2], places[i][3]), -places[i][6]))
    names = bytearray()
    keys = bytearray()
    recs = bytearray()
    entries = []
    cells = [0] * (180 * 360 + 1)
    for ri, pi in enumerate(order):
        name, ascii_name, lat, lon, cc, a1, pop, alternates, tz = places[pi]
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
        recs += struct.pack("<iiIIIHHHH", round(lat * 1e6), round(lon * 1e6), min(pop, 0xFFFFFFFF), name_off,
                            first_key_off, country_index[cc], admin_index.get(a1, NO_ADMIN),
                            tz_index.get(tz, 0xFFFF), 0)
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
    ttab = bytearray()
    for t in tz_names:
        n = t.encode("ascii")
        ttab += struct.pack("<H", len(n)) + n
    cell_bytes = struct.pack(f"<{len(cells)}I", *cells)

    off = 72
    off_rec = off; off += len(recs)
    off_cells = off; off += len(cell_bytes)
    off_names = off; off += len(names)
    off_search = off; off += len(search)
    off_keys = off; off += len(keys)
    off_c = off; off += len(ctab)
    off_a = off; off += len(atab)
    off_t = off; off += len(ttab)
    date = int(datetime.date.today().strftime("%Y%m%d"))
    header = b"SAMTPL03" + struct.pack("<16I", len(places), len(country_codes), len(admin_codes), off_rec, off_cells,
                                       off_names, off_search, off_keys, off_c, off_a, 180, 360, date, len(entries),
                                       off_t, len(tz_names))
    assert len(header) == 72
    os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
    with open(out, "wb") as f:
        f.write(header + recs + cell_bytes + names + search + keys + ctab + atab + ttab)
    print(f"wrote {out}: {len(places)} places, {len(entries)} search names, {len(country_codes)} countries, "
          f"{len(admin_codes)} regions, {off / 1e6:.1f} MB")


def write_mosques(places, src, out):
    """
    Copies the mosque list for the app. Each mosque gets the time zone of the nearest place in the atlas, and the
    name of its town: the place that is biggest for how close it is (so a mosque in Istanbul's Fatih district
    says Istanbul, while one in Slough says Slough).
    """
    grid = {}
    for p in places:
        grid.setdefault(cell_of(p[2], p[3]), []).append(p)

    def dist(lat, lon, p):
        dlat = math.radians(p[2] - lat)
        dlon = math.radians(p[3] - lon)
        h = math.sin(dlat / 2) ** 2 + math.cos(math.radians(lat)) * math.cos(math.radians(p[2])) * math.sin(dlon / 2) ** 2
        return 2 * 6371.0 * math.asin(min(1.0, math.sqrt(h)))

    def around(lat, lon, rings):
        li = int((lat + 90) // 1)
        lo = int((lon + 180) // 1)
        for dl in range(-rings, rings + 1):
            i = li + dl
            if not 0 <= i < 180:
                continue
            for dlo in range(-rings, rings + 1):
                yield from grid.get(i * 360 + (lo + dlo) % 360, [])

    def nearest_tz(lat, lon):
        for rings in (1, 2, 3):
            best = min((p for p in around(lat, lon, rings) if p[8]), key=lambda p: dist(lat, lon, p), default=None)
            if best is not None:
                return best[8]
        return ""

    def town(lat, lon):
        best, score = "", 0.0
        for p in around(lat, lon, 1):
            d = dist(lat, lon, p)
            if d <= 25.0:
                sc = max(p[6], 1) * math.exp(-d / 8.0)
                if sc > score:
                    best, score = p[0], sc
        return best

    rows = []
    with open(src, encoding="utf-8") as f:
        header = f.readline().rstrip("\n").split("\t")
        col = {n: i for i, n in enumerate(header)}
        place_col = col.get("place", col.get("places"))
        for line in f:
            r = line.rstrip("\n").split("\t")
            lat, lon = float(r[col["lat"]]), float(r[col["lon"]])
            wiki_place = r[place_col].split("; ")[0] if place_col is not None else ""
            rows.append([r[col["name"]], r[col["name_ar"]], f"{lat:.6f}", f"{lon:.6f}", r[col["country"]],
                         town(lat, lon) or wiki_place, nearest_tz(lat, lon), r[col["capacity"]], r[col["sitelinks"]]])
    os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
    with open(out, "w", encoding="utf-8") as f:
        f.write("name\tname_ar\tlat\tlon\tcountry\tplace\ttz\tcapacity\tsitelinks\n")
        for r in rows:
            f.write("\t".join(x.replace("\t", " ") for x in r) + "\n")
    print(f"wrote {out}: {len(rows)} mosques")


# Ahmadiyya (Qadiani and Lahori) mosques are left out. OpenStreetMap marks most with denomination=ahmadiyya or an
# Ahmadiyya operator. Names count only in the community's own phrases, because old Sunni mosques can carry the word
# for other reasons: al-Ahmadiyya in Baghdad (1796) is named after Ahmad Agha, and the Ahmadi mosque in Tanta after
# Ahmad al-Badawi.
AHMADI_DENOMINATIONS = {"ahmadiyya", "ahmadi", "ahmadiyah", "ahmadiya", "ahmadiyyah", "qadiani", "qadiyani", "lahori"}
AHMADI_PHRASES = ("ahmadiyya muslim", "ahmadiyyah muslim", "ahmadiya muslim", "ahmadiyya anjuman", "ahmadiyya jamaat",
                  "jamaat e ahmadiyya", "jamaat ahmadiyya", "ahmadiyya mission", "ahmadiyya community",
                  "qadiani", "qadiyani", "lahori jamaat", "baitul futuh", "bait ul futuh",
                  "fazl mosque", "masjid fazl", "the london mosque")


def is_ahmadi(name, name_en, denomination, operator):
    den = (denomination or "").strip().lower()
    if den in AHMADI_DENOMINATIONS or "ahmadi" in den or "qadian" in den:
        return True
    if "ahmadiyya" in (operator or "").lower() or "ahmadiyah" in (operator or "").lower():
        return True
    key = " ".join(search_key(x).decode("ascii", "ignore") for x in (name, name_en or "") if x)
    return any(p in key for p in AHMADI_PHRASES)


def write_local_mosques(places, osm_path, wikidata_path, out):
    """
    Writes mosques.bin: every named mosque in OpenStreetMap (© OpenStreetMap contributors, ODbL) plus the
    well-known ones from Wikidata (CC0), for finding the mosques near you and searching by name.

    File layout (little-endian), read by MosqueFile.kt:
      header 64 bytes: magic "SAMTMQ01", u32 count, u32 offCells, u32 offRecords, u32 offStrings, u32 offKeys,
                       u32 keysLength, u32 dataDate, u32 famousCount, u32 offFamous, then zeros
      records: 20 bytes each, sorted by 1x1 degree cell, then best known first:
               i32 lat*1e6, i32 lon*1e6, u32 stringOffset, u32 place (record index of its town in places.bin,
               or 0xFFFFFFFF), u8 flags (1 = well known), u8 rank, u16 capacity / 100
      cells:   (180*360 + 1) x u32, first record of each cell
      strings: per record u8 length + UTF-8 name, u8 length + Arabic name, u8 length + English name
      keys:    one ASCII search line per record, in record order, each ended by \n
      famous:  u32 record indexes of the well-known mosques, best known first
    """
    import gzip
    order = sorted(range(len(places)), key=lambda i: (cell_of(places[i][2], places[i][3]), -places[i][6]))
    record_of = {pi: ri for ri, pi in enumerate(order)}
    grid = {}
    for i, p in enumerate(places):
        grid.setdefault(cell_of(p[2], p[3]), []).append(i)

    def dist(lat, lon, lat2, lon2):
        dlat = math.radians(lat2 - lat)
        dlon = math.radians(lon2 - lon)
        h = math.sin(dlat / 2) ** 2 + math.cos(math.radians(lat)) * math.cos(math.radians(lat2)) * math.sin(dlon / 2) ** 2
        return 2 * 6371.0 * math.asin(min(1.0, math.sqrt(h)))

    def around(lat, lon, rings):
        li = int((lat + 90) // 1)
        lo = int((lon + 180) // 1)
        for dl in range(-rings, rings + 1):
            i = li + dl
            if not 0 <= i < 180:
                continue
            for dlo in range(-rings, rings + 1):
                yield from grid.get(i * 360 + (lo + dlo) % 360, [])

    def town(lat, lon):
        """The place biggest for how close it is within 25 km, else the nearest place within about 3 degrees."""
        best, score = None, 0.0
        for i in around(lat, lon, 1):
            p = places[i]
            d = dist(lat, lon, p[2], p[3])
            if d <= 25.0:
                sc = max(p[6], 1) * math.exp(-d / 8.0)
                if sc > score:
                    best, score = i, sc
        if best is None:
            for rings in (2, 3):
                cand = list(around(lat, lon, rings))
                if cand:
                    best = min(cand, key=lambda i: dist(lat, lon, places[i][2], places[i][3]))
                    break
        return record_of[best] if best is not None else 0xFFFFFFFF

    rows = []   # name, ar, en, lat, lon, famous, rank, capacity
    dropped = 0
    seen = {}
    seen_ids = set()
    # Several files can be given (the world, and fresher areas): each OpenStreetMap object counts once.
    for path in [x for x in (osm_path or "").split(",") if x and os.path.exists(x)]:
        with gzip.open(path, "rt", encoding="utf-8") as f:
            header = f.readline().rstrip("\n").split("\t")
            col = {n: i for i, n in enumerate(header)}

            def at(r, n):
                i = col.get(n)
                return r[i].strip() if i is not None and i < len(r) else ""
            for line in f:
                r = line.rstrip("\n").split("\t")
                oid = (at(r, "type"), at(r, "id"))
                if oid in seen_ids:
                    continue
                seen_ids.add(oid)
                try:
                    lat, lon = float(at(r, "lat")), float(at(r, "lon"))
                except ValueError:
                    continue
                name = at(r, "name")
                if not name:
                    continue
                en, ar = at(r, "name:en"), at(r, "name:ar")
                if is_ahmadi(name, en, at(r, "denomination"), at(r, "operator")):
                    dropped += 1
                    continue
                # The same mosque is often mapped twice (a point and its building): keep one per name within 60 m.
                k = (search_key(name), round(lat * 500), round(lon * 500))
                if k in seen:
                    continue
                seen[k] = True
                rows.append([name, ar if ar != name else "", en if en != name else "", lat, lon, 0, 0, 0])
    print(f"OpenStreetMap: {len(rows)} mosques, {dropped} Ahmadiyya left out")

    # Mosques people asked for that OpenStreetMap lacks or names too plainly: rename the one mapped within 120 m,
    # or add it.
    extra = os.path.join(os.path.dirname(os.path.abspath(__file__)), "data", "mosques-extra.tsv")
    if os.path.exists(extra):
        with open(extra, encoding="utf-8") as f:
            next(f)
            for line in f:
                e = line.rstrip("\n").split("\t")
                if len(e) < 4 or not e[0]:
                    continue
                lat, lon = float(e[2]), float(e[3])
                near = [i for i, r in enumerate(rows) if abs(r[3] - lat) < 0.002 and abs(r[4] - lon) < 0.003 and dist(lat, lon, r[3], r[4]) < 0.12]
                if near:
                    i = min(near, key=lambda i: dist(lat, lon, rows[i][3], rows[i][4]))
                    rows[i][0] = e[0]
                    if e[1]:
                        rows[i][1] = e[1]
                else:
                    rows.append([e[0], e[1], "", lat, lon, 0, 0, 0])
        print("added the curated mosques from mosques-extra.tsv")

    # Well-known mosques from Wikidata: mark the matching OpenStreetMap one, or add it.
    cell_rows = {}
    for i, r in enumerate(rows):
        cell_rows.setdefault(cell_of(r[3], r[4]), []).append(i)
    added = matched = 0
    if wikidata_path and os.path.exists(wikidata_path):
        with open(wikidata_path, encoding="utf-8") as f:
            header = f.readline().rstrip("\n").split("\t")
            col = {n: i for i, n in enumerate(header)}
            for line in f:
                w = line.rstrip("\n").split("\t")
                if is_ahmadi(w[col["name"]], "", "", ""):
                    dropped += 1
                    continue
                lat, lon = float(w[col["lat"]]), float(w[col["lon"]])
                links = int(float(w[col["sitelinks"]] or 0)) if "sitelinks" in col else 0
                cap = int(float(w[col["capacity"]] or 0)) if w[col["capacity"]] else 0
                rank = min(255, 40 + links)
                near = [i for i in cell_rows.get(cell_of(lat, lon), []) if dist(lat, lon, rows[i][3], rows[i][4]) < 0.25]
                if near:
                    i = min(near, key=lambda i: dist(lat, lon, rows[i][3], rows[i][4]))
                    r = rows[i]
                    r[5], r[6], r[7] = 1, max(r[6], rank), max(r[7], cap)
                    if not r[1] and w[col["name_ar"]]:
                        r[1] = w[col["name_ar"]]
                    if not r[2] and not r[0].isascii():
                        r[2] = w[col["name"]]
                    matched += 1
                else:
                    rows.append([w[col["name"]], w[col["name_ar"]], "", lat, lon, 1, rank, cap])
                    added += 1
    print(f"Wikidata: {matched} matched, {added} added; {dropped} Ahmadiyya left out in all")

    def cut(b):
        b = b[:255]
        while b:
            try:
                b.decode("utf-8")
                return b
            except UnicodeDecodeError:
                b = b[:-1]
        return b

    rows.sort(key=lambda r: (cell_of(r[3], r[4]), -r[6]))
    recs, strs, keys = bytearray(), bytearray(), bytearray()
    cells = [0] * (180 * 360 + 1)
    famous = []
    for ri, (name, ar, en, lat, lon, fam, rank, cap) in enumerate(rows):
        off = len(strs)
        for t in (name, ar, en):
            b = cut(t.encode("utf-8"))
            strs += struct.pack("<B", len(b)) + b
        keys += (search_key(name) + (b" " + search_key(en) if en else b"")).replace(b"\n", b" ") + b"\n"
        recs += struct.pack("<iiIIBBH", round(lat * 1e6), round(lon * 1e6), off, town(lat, lon), fam, rank, min((cap + 50) // 100, 0xFFFF))
        cells[cell_of(lat, lon) + 1] += 1
        if fam:
            famous.append((-rank, ri))
    for i in range(1, len(cells)):
        cells[i] += cells[i - 1]
    famous.sort()
    fam_bytes = struct.pack(f"<{len(famous)}I", *[ri for _, ri in famous])
    cell_bytes = struct.pack(f"<{len(cells)}I", *cells)
    off = 64
    off_rec = off; off += len(recs)
    off_cells = off; off += len(cell_bytes)
    off_str = off; off += len(strs)
    off_keys = off; off += len(keys)
    off_fam = off; off += len(fam_bytes)
    date = int(datetime.date.today().strftime("%Y%m%d"))
    header = b"SAMTMQ01" + struct.pack("<9I", len(rows), off_cells, off_rec, off_str, off_keys, len(keys), date, len(famous), off_fam)
    header += b"\0" * (64 - len(header))
    os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
    with open(out, "wb") as f:
        f.write(header + recs + cell_bytes + strs + keys + fam_bytes)
    print(f"wrote {out}: {len(rows)} mosques, {len(famous)} well known, {off / 1e6:.1f} MB")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--download", action="store_true")
    ap.add_argument("--cache", default=".geonames")
    ap.add_argument("--fixture", action="store_true")
    ap.add_argument("--out", required=True)
    ap.add_argument("--mosques", help="tools/data/mosques.tsv")
    ap.add_argument("--mosques-out", help="where to write the mosque list for the app")
    ap.add_argument("--osm-mosques", help="tools/data/mosques-osm.tsv.gz, from tools/fetch_osm_mosques.py")
    ap.add_argument("--local-out", help="where to write mosques.bin, every mosque for searching and nearby")
    a = ap.parse_args()
    if a.fixture:
        write(FIXTURE, FIXTURE_COUNTRIES, FIXTURE_ADMIN1, a.out)
        if a.local_out:
            write_local_mosques(FIXTURE, a.osm_mosques, a.mosques, a.local_out)
        return
    if a.download:
        download(a.cache)
    places, countries, admin1 = read_geonames(a.cache)
    if len(places) < 100000:
        raise SystemExit(f"only {len(places)} places read, refusing to build a thin atlas")
    write(places, countries, admin1, a.out)
    if a.mosques and a.mosques_out:
        write_mosques(places, a.mosques, a.mosques_out)
    if a.local_out:
        write_local_mosques(places, a.osm_mosques, a.mosques, a.local_out)


if __name__ == "__main__":
    sys.exit(main())
