#!/usr/bin/env python3
"""
Fetches every named mosque in OpenStreetMap (ODbL) from QLever's SPARQL endpoint over the OpenStreetMap planet
(University of Freiburg), which answers tag questions over the whole world in seconds. Writes the same file as
fetch_osm_mosques.py, so the atlas build takes either.

  python3 tools/fetch_osm_qlever.py --out tools/data/mosques-osm-qlever.tsv.gz
"""
import argparse
import csv
import gzip
import io
import os
import re
import sys
import time
import urllib.parse
import urllib.request

ENDPOINT = "https://qlever.dev/api/osm-planet"
UA = "samt-qibla-build/1.0 (https://github.com/zaidsuhail82/samt-qibla)"
FIELDS = ["name", "name:en", "name:ar", "denomination", "operator", "place_of_worship", "building", "wikidata"]
KEY = "https://www.openstreetmap.org/wiki/Key:"


def query(where_geometry):
    opt = "\n".join(f"  OPTIONAL {{ ?osm <{KEY}{f}> ?v{i} }}" for i, f in enumerate(FIELDS) if f != "name")
    return f"""PREFIX geo: <http://www.opengis.net/ont/geosparql#>
SELECT ?osm ?name {' '.join(f'?v{i}' for i, f in enumerate(FIELDS) if f != 'name')} ?wkt WHERE {{
  ?osm <{KEY}amenity> "place_of_worship" .
  ?osm <{KEY}religion> "muslim" .
  ?osm <{KEY}name> ?name .
{opt}
  {where_geometry}
}}"""


def fetch(q):
    data = urllib.parse.urlencode({"query": q}).encode()
    for attempt in range(5):
        try:
            req = urllib.request.Request(ENDPOINT, data=data, headers={"User-Agent": UA, "Accept": "text/tab-separated-values"})
            with urllib.request.urlopen(req, timeout=900) as r:
                return r.read().decode("utf-8")
        except Exception as ex:  # noqa: BLE001
            print(f"  attempt {attempt + 1} failed: {str(ex)[:200]}", file=sys.stderr)
            time.sleep(30 * (attempt + 1))
    return None


def term(t):
    """A value from QLever's TSV: <iri>, "literal"@lang or "literal"^^type, or plain."""
    t = t.strip()
    if t.startswith("<") and t.endswith(">"):
        return t[1:-1]
    m = re.match(r'^"(.*)"(?:@[\w-]+|\^\^<[^>]*>)?$', t, re.S)
    if m:
        return m.group(1).replace('\\"', '"').replace("\\t", " ").replace("\\n", " ").replace("\\\\", "\\")
    return t


NUM = re.compile(r"(-?\d+(?:\.\d+)?)\s+(-?\d+(?:\.\d+)?)")


def centre(wkt):
    pts = [(float(a), float(b)) for a, b in NUM.findall(wkt)]
    if len(pts) > 2 and pts[0] == pts[-1]:
        pts = pts[:-1]
    if not pts:
        return None
    return sum(p[1] for p in pts) / len(pts), sum(p[0] for p in pts) / len(pts)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", default="tools/data/mosques-osm-qlever.tsv.gz")
    a = ap.parse_args()
    text = None
    # osm2rdf gives each object a geometry with its WKT; ways come as polygons, whose centre is worked out here.
    for geom in ("?osm geo:hasGeometry ?g . ?g geo:asWKT ?wkt .",):
        text = fetch(query(geom))
        if text and text.count("\n") > 1000:
            print(f"answered with: {geom}", file=sys.stderr)
            break
    if not text:
        raise SystemExit("QLever did not answer")
    rows = {}
    reader = csv.reader(io.StringIO(text), delimiter="\t", quoting=csv.QUOTE_NONE)
    next(reader, None)
    for r in reader:
        if len(r) < 2 + len(FIELDS):
            continue
        iri = term(r[0])
        m = re.search(r"openstreetmap\.org/(node|way|relation)/(\d+)", iri)
        if not m:
            continue
        c = centre(term(r[-1]))
        if c is None:
            continue
        vals = [term(x) for x in r[1:-1]]
        rows[(m.group(1), m.group(2))] = [m.group(1), m.group(2), f"{c[0]:.7f}", f"{c[1]:.7f}"] + vals
    os.makedirs(os.path.dirname(os.path.abspath(a.out)), exist_ok=True)
    with gzip.open(a.out, "wt", encoding="utf-8", newline="") as f:
        f.write("\t".join(["type", "id", "lat", "lon"] + FIELDS) + "\n")
        for r in rows.values():
            f.write("\t".join(x.replace("\t", " ").replace("\n", " ") for x in r) + "\n")
    print(f"wrote {a.out}: {len(rows)} mosques, {os.path.getsize(a.out)} bytes")
    if len(rows) < 1000:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
