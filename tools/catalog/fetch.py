"""Everything the catalogue needs from Wikidata, one small query per property so none runs out of time."""
import hashlib
from concurrent.futures import ThreadPoolExecutor

from wikimedia import categories, sparql

CLASSES = {
    # car model, car model series, light commercial vehicle
    "car": "Q3231690 Q59773381 Q2666883",
    # motorcycle model, motorcycle model series, scooter model, motorcycle, motor scooter, sport motorcycle
    "motorcycle": "Q23866334 Q71310524 Q23867828 Q34493 Q193234 Q1339146",
}
PROPERTIES = {
    "maker": "P176", "brand": "P1716", "image": "P18", "class": "P31", "body": "P279", "inception": "P571",
    "start": "P580", "released": "P577", "end": "P582", "discontinued": "P2669", "dissolved": "P576",
    "partof": "P361", "series": "P179",
}

WIKIS = {"en": "wiki", "fr": "wiki-fr", "es": "wiki-es"}


def fetch(work, by_hand):
    """Rows per (kind, property), the names of makers and body types, and the Wikipedia categories of every model."""
    jobs = {}
    groups = [
        (kind, "", "VALUES ?c { " + " ".join("wd:" + c for c in classes.split()) + " } ?m wdt:P31 ?c .")
        for kind, classes in CLASSES.items()
    ]
    # Models picked by hand may be filed under another class ("product model"), so those are asked for by number.
    groups += [
        (kind, "+" + hashlib.sha1(" ".join(ids).encode()).hexdigest()[:8], "VALUES ?m { " + " ".join("wd:" + i for i in ids) + " }")
        for kind, ids in by_hand.items()
    ]
    for kind, extra, values in groups:
        for name, p in PROPERTIES.items():
            jobs[kind, name + extra] = f"SELECT DISTINCT ?m ?v WHERE {{ {values} ?m wdt:{p} ?v }}"
        jobs[kind, "links" + extra] = f"SELECT DISTINCT ?m ?v WHERE {{ {values} ?m wikibase:sitelinks ?v }}"
        jobs[kind, "label" + extra] = (
            f"SELECT DISTINCT ?m ?v (LANG(?v) AS ?lang) WHERE {{ {values} ?m rdfs:label ?v "
            "FILTER(LANG(?v) IN ('en','mul','es','de','fr','pt','it','id')) }"
        )
        for lang, prop in WIKIS.items():
            jobs[kind, prop + extra] = (
                f"SELECT DISTINCT ?m ?v WHERE {{ {values} ?a schema:about ?m ; "
                f"schema:isPartOf <https://{lang}.wikipedia.org/> ; schema:name ?v }}"
            )
        jobs[kind, "about" + extra] = (
            f"SELECT DISTINCT ?m ?v WHERE {{ {values} ?m schema:description ?v FILTER(LANG(?v) = 'en') }}"
        )
        jobs[kind, "alias" + extra] = (
            f"SELECT DISTINCT ?m ?v WHERE {{ {values} ?m skos:altLabel ?v FILTER(LANG(?v) IN ('en','es','mul')) }}"
        )
    with ThreadPoolExecutor(4) as pool:
        rows = {}
        for (kind, prop), found in zip(jobs, pool.map(lambda j: sparql(work, "-".join(j[0]), j[1]), jobs.items())):
            rows.setdefault((kind, prop.split("+")[0]), []).extend(found)
        ids = sorted({
            r["v"] for (_, prop), found in rows.items() if prop in ("maker", "brand", "body", "class", "partof", "series")
            for r in found if r["v"].startswith("Q")
        })
        parts = [ids[i:i + 400] for i in range(0, len(ids), 400)]
        found = pool.map(lambda p: sparql(
            work, "names-" + hashlib.sha1(" ".join(p).encode()).hexdigest()[:10],
            "SELECT ?m ?v (LANG(?v) AS ?lang) WHERE { VALUES ?m { " + " ".join("wd:" + i for i in p) + " } "
            "?m rdfs:label ?v FILTER(LANG(?v) IN ('en','mul')) }",
        ), parts)
        names = {}
        for r in (r for part in found for r in part):
            if r["lang"] == "en" or r["m"] not in names:
                names[r["m"]] = r["v"]
    cats = {}
    for lang, prop in WIKIS.items():
        known = categories(work, [r["v"] for kind in CLASSES for r in rows[kind, prop]], lang)
        for kind in CLASSES:
            for r in rows[kind, prop]:
                cats.setdefault(r["m"], []).extend(known.get(r["v"], []))
    return rows, names, cats
