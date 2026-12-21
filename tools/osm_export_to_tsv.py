#!/usr/bin/env python3
"""
Turns `osmium export -f geojsonseq --add-unique-id=type_id` output into the same mosque file that
fetch_osm_mosques.py writes: every named Muslim place of worship, with the centre of its outline.

  python3 tools/osm_export_to_tsv.py muslim.geojsonseq tools/data/mosques-osm-uk.tsv.gz
"""
import csv
import gzip
import json
import sys

FIELDS = ["name", "name:en", "name:ar", "denomination", "operator", "place_of_worship", "building", "wikidata"]
TYPES = {"n": "node", "w": "way", "r": "relation"}


def points(geom):
    t, c = geom["type"], geom["coordinates"]
    if t == "Point":
        yield c
    elif t in ("LineString", "MultiPoint"):
        yield from c
    elif t == "MultiLineString":
        for line in c:
            yield from line
    elif t == "Polygon":
        for ring in c[:1]:
            yield from ring[:-1] if len(ring) > 1 and ring[0] == ring[-1] else ring
    elif t == "MultiPolygon":
        for poly in c:
            for ring in poly[:1]:
                yield from ring[:-1] if len(ring) > 1 and ring[0] == ring[-1] else ring


def main(src, out):
    rows = {}
    with open(src, encoding="utf-8") as f:
        for line in f:
            line = line.strip().lstrip("\x1e")
            if not line:
                continue
            feat = json.loads(line)
            p = feat.get("properties") or {}
            if p.get("amenity") != "place_of_worship" or p.get("religion") != "muslim" or not p.get("name"):
                continue
            uid = str(feat.get("id") or p.get("@id") or "")
            kind = TYPES.get(uid[:1])
            if not kind:
                continue
            pts = list(points(feat["geometry"]))
            if not pts:
                continue
            lon = sum(q[0] for q in pts) / len(pts)
            lat = sum(q[1] for q in pts) / len(pts)
            rows[(kind, uid[1:])] = [kind, uid[1:], f"{lat:.7f}", f"{lon:.7f}"] + [str(p.get(k, "")) for k in FIELDS]
    with gzip.open(out, "wt", encoding="utf-8", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n", quoting=csv.QUOTE_NONE, escapechar="\\")
        w.writerow(["type", "id", "lat", "lon"] + FIELDS)
        for r in rows.values():
            w.writerow([c.replace("\t", " ").replace("\n", " ") for c in r])
    print(f"wrote {out}: {len(rows)} named mosques")
    if not rows:
        raise SystemExit(1)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])
