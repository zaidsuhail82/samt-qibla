#!/usr/bin/env python3
"""
Fetches every named mosque in OpenStreetMap (ODbL) through the Overpass API and writes
tools/data/mosques-osm.tsv.gz. The world is fetched in tiles so no single request is too big.

  python3 tools/fetch_osm_mosques.py [--tile 30]
"""
import argparse
import csv
import gzip
import io
import os
import sys
import time
import urllib.parse
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "tools", "data", "mosques-osm.tsv.gz")
ENDPOINTS = ["https://overpass-api.de/api/interpreter", "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
             "https://overpass.kumi.systems/api/interpreter", "https://overpass.private.coffee/api/interpreter"]
UA = "samt-qibla-build/1.0 (https://github.com/zaidsuhail82/samt-qibla)"
FIELDS = ["name", "name:en", "name:ar", "denomination", "operator", "place_of_worship", "building", "wikidata"]
MISSING = os.path.join(ROOT, "tools", "data", "mosques-osm-missing.txt")

HEAD = '[out:csv(::type,::id,::lat,::lon,{fields}; true; "\\t")][timeout:{timeout}][maxsize:2147483648];'
BODY = 'nwr["amenity"="place_of_worship"]["religion"="muslim"]["name"]{bbox};\nout center;'


def query(bbox, timeout):
    head = HEAD.format(fields=",".join(f'"{f}"' for f in FIELDS), timeout=timeout)
    return head + "\n" + BODY.format(bbox=f"({bbox[0]},{bbox[1]},{bbox[2]},{bbox[3]})" if bbox else "")


def fetch(q, attempts, timeout):
    data = urllib.parse.urlencode({"data": q}).encode()
    for attempt in range(attempts):
        endpoint = ENDPOINTS[attempt % len(ENDPOINTS)]
        try:
            req = urllib.request.Request(endpoint, data=data, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=timeout + 120) as r:
                text = r.read().decode("utf-8")
            if not text.startswith("@type") or "runtime error" in text[:2000]:
                raise RuntimeError(text[:200].replace("\n", " "))
            return text
        except Exception as ex:  # noqa: BLE001
            print(f"  {endpoint} attempt {attempt + 1} failed: {str(ex)[:160]}", file=sys.stderr)
            time.sleep(min(30 * (attempt + 1), 180))
    return None


def take(text, rows):
    reader = csv.reader(io.StringIO(text), delimiter="\t")
    next(reader, None)
    n = 0
    for r in reader:
        if len(r) < 4 or not r[2]:
            continue
        rows[(r[0], r[1])] = r
        n += 1
    return n


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tile", type=int, default=10)
    ap.add_argument("--no-global", action="store_true")
    ap.add_argument("--bbox", help="south,west,north,east: only this area, in boxes of --step degrees")
    ap.add_argument("--step", type=float, default=2.0, help="box size in degrees for --bbox")
    ap.add_argument("--timeout", type=int, default=600, help="seconds each server may take for one box")
    ap.add_argument("--attempts", type=int, default=3, help="tries per box before splitting it")
    ap.add_argument("--out", default=OUT)
    a = ap.parse_args()
    out = a.out
    rows = {}
    missing = []

    def save():
        # Written after every box, so whatever has arrived survives a server that never answers.
        os.makedirs(os.path.dirname(out), exist_ok=True)
        with gzip.open(out, "wt", encoding="utf-8", newline="") as f:
            w = csv.writer(f, delimiter="\t", lineterminator="\n", quoting=csv.QUOTE_NONE, escapechar="\\")
            w.writerow(["type", "id", "lat", "lon"] + FIELDS)
            for r in rows.values():
                w.writerow([c.replace("\t", " ").replace("\n", " ") for c in r])

    if a.bbox:
        s0, w0, n0, e0 = (float(x) for x in a.bbox.split(","))
        tiles = []
        lat = s0
        while lat < n0 - 1e-9:
            lon = w0
            while lon < e0 - 1e-9:
                tiles.append((round(lat, 4), round(lon, 4), round(min(lat + a.step, n0), 4), round(min(lon + a.step, e0), 4)))
                lon += a.step
            lat += a.step
        text = None
    else:
        tiles = None
        # One request for the whole world uses the tag index and is often quicker than many boxes.
        text = None if a.no_global else fetch(query(None, 1800), 4, 1800)
    if text:
        print(f"whole world in one request: {take(text, rows)} mosques", file=sys.stderr)
    else:
        t = a.tile
        tiles = tiles or [(s, w, min(s + t, 90), w + t) for s in range(-60, 90, t) for w in range(-180, 180, t)]
        for b in tiles:
            text = fetch(query(b, a.timeout), a.attempts, a.timeout)
            if text is None:
                missing.append(b)
                print(f"tile {b}: no answer, will try smaller pieces", file=sys.stderr)
                continue
            n = take(text, rows)
            if n:
                print(f"tile {b}: {n} mosques ({len(rows)} so far)", file=sys.stderr)
                save()
            time.sleep(2)
        still = []
        for (s, w, n_, e) in missing:
            h = (n_ - s) / 2
            for sub in [(s, w, s + h, w + h), (s, w + h, s + h, e), (s + h, w, n_, w + h), (s + h, w + h, n_, e)]:
                text = fetch(query(sub, a.timeout), a.attempts * 2, a.timeout)
                if text is None:
                    still.append(sub)
                else:
                    print(f"piece {sub}: {take(text, rows)} mosques ({len(rows)} so far)", file=sys.stderr)
                    save()
                time.sleep(2)
        missing = still
    save()
    with open(MISSING, "w") as f:
        f.write("".join(f"{b}\n" for b in missing))
    print(f"wrote {out}: {len(rows)} mosques, {os.path.getsize(out)} bytes; {len(missing)} areas missing")
    if not rows:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
