#!/usr/bin/env python3
"""
Fetches the world's best-known mosques with their coordinates from Wikidata (CC0) and writes
tools/data/mosques.tsv. "Best known" means linked from many Wikipedia languages, or very large.

  python3 tools/fetch_mosques.py [--min-links 8] [--min-capacity 5000]
"""
import argparse
import csv
import json
import os
import sys
import time
import urllib.parse
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, "tools", "data", "mosques.tsv")
ENDPOINT = "https://query.wikidata.org/sparql"
UA = "samt-qibla-build/1.0 (https://github.com/zaidsuhail82/samt-qibla)"

QUERY = """
SELECT ?m ?en ?ar ?coord ?links ?cap ?countryLabel ?placeLabel WHERE {
  ?m wdt:P31/wdt:P279? wd:Q32815 ;
     wdt:P625 ?coord ;
     wikibase:sitelinks ?links .
  OPTIONAL { ?m wdt:P1083 ?cap . }
  FILTER(?links >= %(links)d || ?cap >= %(cap)d)
  OPTIONAL { ?m rdfs:label ?en FILTER(LANG(?en) = "en") }
  OPTIONAL { ?m rdfs:label ?ar FILTER(LANG(?ar) = "ar") }
  OPTIONAL { ?m wdt:P17 ?country . ?country rdfs:label ?countryLabel FILTER(LANG(?countryLabel) = "en") }
  OPTIONAL { ?m wdt:P131 ?place . ?place rdfs:label ?placeLabel FILTER(LANG(?placeLabel) = "en") }
}
"""


def run(query):
    url = ENDPOINT + "?" + urllib.parse.urlencode({"query": query, "format": "json"})
    for attempt in range(5):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "application/sparql-results+json"})
            with urllib.request.urlopen(req, timeout=120) as r:
                return json.load(r)["results"]["bindings"]
        except Exception as e:  # noqa: BLE001
            print(f"attempt {attempt + 1} failed: {e}", file=sys.stderr)
            time.sleep(10 * (attempt + 1))
    raise SystemExit("Wikidata did not answer")


def parse_point(wkt):
    # "Point(lon lat)"
    inside = wkt[wkt.index("(") + 1:wkt.index(")")].split()
    return float(inside[1]), float(inside[0])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--min-links", type=int, default=8)
    ap.add_argument("--min-capacity", type=int, default=5000)
    a = ap.parse_args()
    rows = run(QUERY % {"links": a.min_links, "cap": a.min_capacity})
    items = {}
    for b in rows:
        qid = b["m"]["value"].rsplit("/", 1)[-1]
        it = items.setdefault(qid, {"qid": qid, "places": set(), "coords": []})
        it["en"] = b.get("en", {}).get("value", it.get("en", ""))
        it["ar"] = b.get("ar", {}).get("value", it.get("ar", ""))
        it["links"] = int(b["links"]["value"])
        if "cap" in b:
            try:
                it["cap"] = max(it.get("cap", 0), int(float(b["cap"]["value"])))
            except ValueError:
                pass
        it["country"] = b.get("countryLabel", {}).get("value", it.get("country", ""))
        if "placeLabel" in b:
            it["places"].add(b["placeLabel"]["value"])
        try:
            p = parse_point(b["coord"]["value"])
            if p not in it["coords"]:
                it["coords"].append(p)
        except ValueError:
            pass
    out = []
    for it in items.values():
        if not it["en"] or not it["coords"]:
            continue
        lat, lon = it["coords"][0]
        out.append([it["qid"], it["en"], it["ar"], f"{lat:.6f}", f"{lon:.6f}", it["country"],
                    "; ".join(sorted(it["places"])), it["links"], it.get("cap", ""), len(it["coords"])])
    out.sort(key=lambda r: (-int(r[7]), r[1]))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n")
        w.writerow(["qid", "name", "name_ar", "lat", "lon", "country", "places", "sitelinks", "capacity", "coord_count"])
        w.writerows(out)
    print(f"wrote {OUT}: {len(out)} mosques")


if __name__ == "__main__":
    main()
