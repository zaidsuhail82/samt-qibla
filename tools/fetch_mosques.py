#!/usr/bin/env python3
"""
Fetches the world's best-known mosques with their coordinates from Wikidata (CC0) and writes
tools/data/mosques.tsv. "Best known" means linked from many Wikipedia languages, or very large.

Step 1 asks the query service only for the mosque ids, links, coordinates and capacity (a light query that
does not time out). Step 2 reads names, countries and towns from the Wikidata API in batches of 50.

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
ENDPOINTS = ["https://query.wikidata.org/sparql", "https://qlever.cs.uni-freiburg.de/api/wikidata"]
API = "https://www.wikidata.org/w/api.php"
UA = "samt-qibla-build/1.0 (https://github.com/zaidsuhail82/samt-qibla)"

QUERY = """
PREFIX wd: <http://www.wikidata.org/entity/>
PREFIX wdt: <http://www.wikidata.org/prop/direct/>
PREFIX wikibase: <http://wikiba.se/ontology#>
SELECT ?m ?links ?coord ?cap WHERE {
  { SELECT DISTINCT ?type WHERE { ?type wdt:P279* wd:Q32815 . } }
  ?m wdt:P31 ?type ;
     wikibase:sitelinks ?links ;
     wdt:P625 ?coord .
  OPTIONAL { ?m wdt:P1083 ?cap . }
  FILTER(?links >= %(links)d || (BOUND(?cap) && ?cap >= %(cap)d))
}
"""


def get(url, accept="application/json"):
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": accept})
    with urllib.request.urlopen(req, timeout=150) as r:
        return json.load(r)


def sparql(query):
    for attempt in range(6):
        endpoint = ENDPOINTS[attempt % len(ENDPOINTS)]
        try:
            url = endpoint + "?" + urllib.parse.urlencode({"query": query, "format": "json"})
            rows = get(url, "application/sparql-results+json")["results"]["bindings"]
            print(f"{endpoint}: {len(rows)} rows", file=sys.stderr)
            return rows
        except Exception as e:  # noqa: BLE001
            print(f"{endpoint} attempt {attempt + 1} failed: {e}", file=sys.stderr)
            time.sleep(5 * (attempt + 1))
    raise SystemExit("Wikidata did not answer")


def entities(ids, props):
    out = {}
    ids = sorted(ids)
    for i in range(0, len(ids), 50):
        chunk = ids[i:i + 50]
        q = urllib.parse.urlencode({
            "action": "wbgetentities", "ids": "|".join(chunk), "props": props,
            "languages": "en|ar", "languagefallback": "0", "format": "json",
        })
        for attempt in range(5):
            try:
                out.update(get(API + "?" + q).get("entities", {}))
                break
            except Exception as e:  # noqa: BLE001
                print(f"api attempt {attempt + 1} failed: {e}", file=sys.stderr)
                time.sleep(5 * (attempt + 1))
        else:
            raise SystemExit("Wikidata API did not answer")
        time.sleep(0.2)
    return out


def label(e, lang):
    return (e.get("labels", {}).get(lang) or {}).get("value", "")


def claim_ids(e, prop):
    ids = []
    for c in e.get("claims", {}).get(prop, []):
        if c.get("rank") == "deprecated":
            continue
        v = c.get("mainsnak", {}).get("datavalue", {}).get("value")
        if isinstance(v, dict) and "id" in v:
            ids.append((c.get("rank"), v["id"]))
    preferred = [i for r, i in ids if r == "preferred"]
    return preferred or [i for _, i in ids]


# Kept whatever the records say: Hagia Sophia (a mosque again since 2020) and the Ibrahimi Mosque in Hebron.
ALWAYS = {"Q12506", "Q204200"}
# The app leaves out the mosques of the Ahmadiyya movement (Qadiani and Lahori). Most are found through
# their religion, owner or operator on Wikidata; these are listed by hand in case a record lacks those.
# Names count only in the community's own phrases: old Sunni mosques such as al-Ahmadiyya in Baghdad (named after
# Ahmad Agha) or the Ahmadi mosque in Tanta (after Ahmad al-Badawi) carry the word for other reasons.
AHMADI = ("ahmadiyya", "ahmadiyyah", "qadiani", "qadiyani")
AHMADI_QIDS = set()
AHMADI_NAMES = ("baitul futuh", "the london mosque", "fazl mosque", "mubarak mosque, tilford", "ahmadiyya muslim",
                "ahmadiyya anjuman", "ahmadiyya jamaat", "jamaat-e-ahmadiyya", "ahmadiyya mission", "qadiani", "qadiyani")
# Working mosques whose records still carry an old museum or destroyed state (Trabzon since 2013; Baku rebuilt in the 1990s).
ALWAYS_NAMES = ("hagia sophia", "bibi-heybat")
MOSQUE_WORDS = ("mosque", "masjid", "jami", "camii", "cami ", "mezquita", "mescid", "džamija", "xhamia", "hagia sophia", "jama ")
# Not a mosque building, or no longer one.
NEVER = {"Q193163", "Q656765"}
BAD_USE = ("destroy", "demolish", "ruin", "closed", "abandon", "disused", "museum", "not in use", "former")
BAD_TYPES = ("church", "cathedral", "monastery", "museum", "synagogue", "archaeological", "ruin", "temple", "basilica", "chapel", "castle")
BAD_NAMES = ("church", "cathedral", "monastery", "museum", "basilica", "synagogue", "temple", "minaret", "chapel")


def haversine(lat1, lon1, lat2, lon2):
    import math
    p1, p2 = math.radians(lat1), math.radians(lat2)
    h = math.sin((p2 - p1) / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(math.radians(lon2 - lon1) / 2) ** 2
    return 2 * 6371.0 * math.asin(min(1.0, math.sqrt(h)))


def parse_point(wkt):
    # "Point(lon lat)"
    inside = wkt[wkt.index("(") + 1:wkt.index(")")].split()
    return float(inside[1]), float(inside[0])


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--min-links", type=int, default=8)
    ap.add_argument("--min-capacity", type=int, default=5000)
    a = ap.parse_args()
    rows = sparql(QUERY % {"links": a.min_links, "cap": a.min_capacity})
    items = {}
    for b in rows:
        qid = b["m"]["value"].rsplit("/", 1)[-1]
        it = items.setdefault(qid, {"qid": qid, "coords": [], "cap": 0})
        it["links"] = int(float(b["links"]["value"]))
        if "cap" in b:
            try:
                it["cap"] = max(it["cap"], int(float(b["cap"]["value"])))
            except ValueError:
                pass
        try:
            p = parse_point(b["coord"]["value"])
            if p not in it["coords"]:
                it["coords"].append(p)
        except ValueError:
            pass
    print(f"{len(items)} mosques", file=sys.stderr)

    ents = entities(items.keys(), "labels|claims")
    refs = set()
    for qid, it in items.items():
        e = ents.get(qid, {})
        it["en"] = label(e, "en")
        it["ar"] = label(e, "ar")
        it["countries"] = claim_ids(e, "P17")
        it["places"] = claim_ids(e, "P131")
        it["types"] = claim_ids(e, "P31")
        it["use"] = claim_ids(e, "P5817")
        # Religion, owner and operator: used to leave out the mosques of the Ahmadiyya movement.
        it["faith"] = claim_ids(e, "P140") + claim_ids(e, "P127") + claim_ids(e, "P137")
        it["ended"] = bool(e.get("claims", {}).get("P576"))
        refs.update(it["countries"])
        refs.update(it["places"][:1])
        refs.update(it["types"])
        refs.update(it["use"])
        refs.update(it["faith"])
    names = entities(refs, "labels")

    def why_not(qid, it):
        """
        Reason to leave a building out: it is no longer a mosque, or never mainly one. Many working mosques were
        once churches and keep "church building" among their types, so a type only counts against a building
        whose name doesn't say mosque.
        """
        if qid in ALWAYS or any(it["en"].lower().startswith(w) for w in ALWAYS_NAMES):
            return None
        if qid in NEVER:
            return "listed"
        n = it["en"].lower()
        named_mosque = any(w in n for w in MOSQUE_WORDS)
        faith = " ".join(label(names.get(f, {}), "en").lower() for f in it["faith"])
        if any(w in faith for w in AHMADI) or qid in AHMADI_QIDS or any(x in n for x in AHMADI_NAMES):
            return "Ahmadiyya"
        if it["ended"] and not n.startswith("jameh mosque"):
            return "demolished or closed"
        for u in it["use"]:
            if any(w in label(names.get(u, {}), "en").lower() for w in BAD_USE):
                return "state of use"
        for t in it["types"]:
            tl = label(names.get(t, {}), "en").lower()
            if "mosque" in tl or "former" in tl:
                continue
            if "museum" in tl:
                return "now a " + tl
            if any(w in tl for w in BAD_TYPES) and (not named_mosque or "cathedral" in n or "church" in n):
                return "also a " + tl
        if not named_mosque and any(w in n for w in BAD_NAMES):
            return "name"
        return None

    out = []
    skipped = []
    for qid, it in items.items():
        if not it["en"] or not it["coords"]:
            continue
        reason = why_not(qid, it)
        if reason:
            skipped.append(f"{it['en']} ({reason})")
            continue
        lat, lon = it["coords"][0]
        # More than one country on record, or Jerusalem: leave the country out and show the town only.
        country = label(names.get(it["countries"][0], {}), "en") if len(it["countries"]) == 1 else ""
        if haversine(lat, lon, 31.7767, 35.2345) < 8.0:
            country = ""
        place = label(names.get(it["places"][0], {}), "en") if it["places"] else ""
        out.append([it["qid"], it["en"], it["ar"], f"{lat:.6f}", f"{lon:.6f}", country, place,
                    it["links"], it["cap"] or "", len(it["coords"])])
    out.sort(key=lambda r: (-int(r[7]), r[1]))
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", newline="") as f:
        w = csv.writer(f, delimiter="\t", lineterminator="\n", quoting=csv.QUOTE_NONE, escapechar="\\")
        w.writerow(["qid", "name", "name_ar", "lat", "lon", "country", "place", "sitelinks", "capacity", "coord_count"])
        w.writerows([[str(c).replace("\t", " ").replace("\n", " ") for c in r] for r in out])
    print(f"left out {len(skipped)}: " + "; ".join(sorted(skipped)), file=sys.stderr)
    print(f"wrote {OUT}: {len(out)} mosques")


if __name__ == "__main__":
    main()
