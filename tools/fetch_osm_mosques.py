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
ENDPOINTS = ["https://overpass-api.de/api/interpreter", "https://overpass.kumi.systems/api/interpreter",
             "https://overpass.private.coffee/api/interpreter"]
UA = "samt-qibla-build/1.0 (https://github.com/zaidsuhail82/samt-qibla)"
FIELDS = ["name", "name:en", "name:ar", "denomination", "operator", "place_of_worship", "building", "wikidata"]

QUERY = """[out:csv(::type,::id,::lat,::lon,{fields}; true; "\\t")][timeout:900][maxsize:1073741824];
nwr["amenity"="place_of_worship"]["religion"="muslim"]["name"]({s},{w},{n},{e});
out center;"""


def fetch(s, w, n, e):
    q = QUERY.format(fields=",".join(f'"{f}"' for f in FIELDS), s=s, w=w, n=n, e=e)
    data = urllib.parse.urlencode({"data": q}).encode()
    for attempt in range(8):
        endpoint = ENDPOINTS[attempt % len(ENDPOINTS)]
        try:
            req = urllib.request.Request(endpoint, data=data, headers={"User-Agent": UA})
            with urllib.request.urlopen(req, timeout=960) as r:
                text = r.read().decode("utf-8")
            if "runtime error" in text[:2000] or "Too Many Requests" in text[:2000]:
                raise RuntimeError(text[:300])
            return text
        except Exception as ex:  # noqa: BLE001
            print(f"  {endpoint} attempt {attempt + 1} failed: {ex}", file=sys.stderr)
            time.sleep(20 * (attempt + 1))
    raise SystemExit(f"Overpass did not answer for tile {s},{w},{n},{e}")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tile", type=int, default=30)
    a = ap.parse_args()
    rows = {}
    t = a.tile
    for s in range(-60, 90, t):
        for w in range(-180, 180, t):
            text = fetch(s, w, min(s + t, 90), w + t)
            reader = csv.reader(io.StringIO(text), delimiter="\t")
            header = next(reader, None)
            n = 0
            for r in reader:
                if len(r) < 4 or not r[2]:
                    continue
                rows[(r[0], r[1])] = r
                n += 1
            print(f"tile {s},{w}: {n} mosques ({len(rows)} so far)", file=sys.stderr)
            time.sleep(3)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with gzip.open(OUT, "wt", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n", quoting=csv.QUOTE_NONE, escapechar="\\")
        w.writerow(["type", "id", "lat", "lon"] + FIELDS)
        for r in rows.values():
            w.writerow([c.replace("\t", " ").replace("\n", " ") for c in r])
    print(f"wrote {OUT}: {len(rows)} mosques, {os.path.getsize(OUT)} bytes")


if __name__ == "__main__":
    main()
