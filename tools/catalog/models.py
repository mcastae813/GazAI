"""Turns raw Wikidata rows into a clean list: one entry per model, under the brand name people use."""
import datetime
import pathlib
import re
import unicodedata
from collections import defaultdict

HERE = pathlib.Path(__file__).parent
THIS_YEAR = datetime.date.today().year

# Never bought at a dealer: concept cars, racing cars, fictional ones, military vehicles, single model years.
NOT_FOR_SALE = {
    "Q850270", "Q90834785", "Q673687", "Q15707563", "Q55407666", "Q4167410", "Q13406463",
}
NOT_FOR_SALE_WORDS = re.compile(
    r"\b(concept (car|vehicle|motorcycle|suv)|prototype|formula (one|1|two|2|three|3|e)|race car|racing (car|automobile|motorcycle|bike)"
    r"|rally car|race bike|show car|land speed|grand prix|motogp|superbike world|fictional|one-off|truck model|heavy truck|bus model"
    r"|sidecar|atv|quad bike|all-terrain|outboard|snowmobile|personal water|racing version|custom (car|motorcycle)|custom-built"
    r"|coachbuilt|presidential|popemobile|hearse|ambulance|art car|replica|military (vehicle|truck|motorcycle)|armou?red"
    r"|(car|automobile|motorcycle|piston|petrol|diesel) engine)\b", re.I)
NOT_FOR_SALE_LABEL = re.compile(
    r"\b(concept|prototype|gt[12]|rally\d?|wrc|race car|racing|military|presidential|engine|platform|sidecar|list of|paramedic)\b"
    r"|\d+/\d+ ?(ps|hp|cv)\b|\d ?(ps|hp|cv)$|\btype [a-z]{1,3}\d?$|\bs(eries|érie) [a-z]{1,2}$", re.I)
NOT_FOR_SALE_CATEGORY = re.compile(
    r"formula (one|two|three|e|3000)|grand prix motorcycles|land speed|streamliner|le mans prototypes|can-am|indycar", re.I)
# These also name cars that did reach the dealers, so they only count when no year of introduction is known.
MAYBE_NOT_FOR_SALE = re.compile(
    r"concept|prototype|military (vehicles|trucks)|buses|manufacturers|racing|group c\b|dtm|nascar|presidential|one-off|heavy trucks"
    r"|tractors|all-terrain|lists of|superbike world", re.I)
# Names like "Type 35" or "Model K" without any year are from before the war.
OLD_NAME = re.compile(r"^(type|model|series|tipo|typ) \S+$|^\d+/\d+$", re.I)
# "(E210)", "first generation", "Mk4", "III": a generation of a model that is in the list itself.
GENERATION = re.compile(
    r"""^(\(.*\)|(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth|eleventh|twelfth)[ -]gen.*
        |\d+(st|nd|rd|th)[ -]gen.*|gen(eration)?\ ?\d.*|m(ar)?k\.?\ ?\w{1,4}|[IVX]+(\ facelift)?|typ(e)?\ \w+|series\ \d+
        |[A-Z]{1,3}\d{1,3}[A-Z]?|\d[A-Z]|[A-Z]\d{1,2}[A-Z]|\((19|20)\d\d.*|(19|20)\d\d.*|facelift|phase\ \w+)$""", re.I | re.X)
CHASSIS = {
    "BMW": re.compile(r"^[EFGU]\d{2,3}( .*)?$"),
    "Mercedes-Benz": re.compile(r"^([WSCRXVAN]|BR ?|W/S)[ -]?\d{3}([/ ].*)?$"),
}

BODIES = [  # first match wins; looked for in Wikipedia's categories, then in Wikidata's kind and description
    ("car", "Pickup", r"pickup|coup. utilit|\bute\b"),
    ("car", "SUV", r"sport utilit|\bsuvs?\b|crossover|off-road vehicles?"),
    ("car", "Minivan", r"minivan|\bmpvs?\b|multi-purpose|people carrier|leisure activity"),
    ("car", "Van", r"\bvans?\b|microvan|minibus|light commercial"),
    ("car", "Sports car", r"sports cars?|supercar|grand tourer|roadster|muscle car|mid-engine|hypercar"),
    ("car", "Hatchback", r"hatchback|city cars?|supermini|subcompact|\bb-segment|\ba-segment|kei cars?"),
    ("car", "Sedan", r"sedan|saloon|executive car|full-size car|mid-size car|limousine"),
    ("car", "Wagon", r"station wagon|estate"),
    ("car", "Coupe", r"\bcoup.s?\b"),
    ("car", "Convertible", r"convertible|cabriolet"),
    ("motorcycle", "Scooter", r"scooter"),
    ("motorcycle", "Underbone", r"underbone|moped"),
    ("motorcycle", "Dual-sport", r"dual-sport|enduro|adventure|trail|supermoto"),
    ("motorcycle", "Motocross", r"motocross|off-road motorcycles?|trials"),
    ("motorcycle", "Cruiser", r"cruiser|chopper"),
    ("motorcycle", "Touring", r"touring|sport tourer"),
    ("motorcycle", "Sport", r"sport ?bikes?|sport motorcycle|sports? bike|superbike"),
    ("motorcycle", "Naked", r"naked|streetfighter"),
    ("motorcycle", "Standard", r"standard motorcycle"),
]
BODIES = [(kind, body, re.compile(pattern, re.I)) for kind, body, pattern in BODIES]


def table(name):
    """A hand-kept file: tab separated, # starts a comment line."""
    for line in (HERE / name).read_text().splitlines():
        if line.strip() and not line.startswith("#"):
            yield line.split("\t")


def plain(text):
    """For comparing names: no accents, capitals, spaces or punctuation."""
    text = unicodedata.normalize("NFKD", text)
    return re.sub(r"[^a-z0-9+]", "", text.encode("ascii", "ignore").decode().lower())


def brands():
    """{kind: [(prefix, brand, words to keep)]}, longest prefix first."""
    out = defaultdict(list)
    for kind, name, *other in table("brands.tsv"):
        for p in [name, *filter(None, "".join(other).split("|"))]:
            prefix, _, keep = p.partition("=")
            out[kind].append((prefix, name, keep))
    return {k: sorted(v, key=lambda x: -len(x[0])) for k, v in out.items()}


def split_brand(label, prefixes):
    low = label.lower()
    for prefix, brand, keep in prefixes:
        if low.startswith(prefix.lower() + " ") or (keep and low == prefix.lower()):
            name = f"{keep} {label[len(prefix) + 1:]}".strip()
            if name:
                return brand, name
    return None, label


def years(rows, categories):
    """(first year, last year, known to be over)."""
    first, last, over = [], [], False
    for c in categories:
        if m := re.search(r"introduced in (?:the )?((?:19|20)\d\d)", c):
            first.append(int(m[1]))
        elif m := re.search(r"discontinued in (?:the )?((?:19|20)\d\d)", c):
            last.append(int(m[1]))
            over = True
        elif m := re.search(r"((?:19|20)\d0)s (?:cars|vehicles|motorcycles|trucks)|ann.es ((?:19|20)\d0)|a.os ((?:19|20)\d0)"
                            r"|d.cada de ((?:19|20)\d0)", c):
            decade = int(next(filter(None, m.groups())))
            first.append(decade)
            last.append(min(decade + 9, THIS_YEAR))
    # Cars back on sale have several of these: from the first to the last.
    for prop, target in (("inception", first), ("start", first), ("released", first), ("end", last),
                         ("discontinued", last), ("dissolved", last)):
        for v in rows.get(prop, []):
            if m := re.match(r"(\d{4})", v):
                target.append(int(m[1]))
                over = over or target is last
    if not over and last:
        last = [max(last)]
    return min(first, default=None), max(last + first, default=None), over


def sold(categories):
    """(year introduced, year discontinued) when Wikipedia names the exact years; a decade is not enough."""
    text = " ; ".join(categories)
    start = [int(y) for y in re.findall(r"introduced in (?:the )?((?:19|20)\d\d)(?!s)", text)]
    end = [int(y) for y in re.findall(r"discontinued in (?:the )?((?:19|20)\d\d)(?!s)", text)]
    return min(start, default=None), max(end, default=None)


def collect(rows, names, categories, report, keep=()):
    data = defaultdict(lambda: defaultdict(list))
    for (kind, prop), found in rows.items():
        for r in found:
            data[kind, r["m"]][prop].append((r["lang"], r["v"]) if "lang" in r else r["v"])
    prefixes = brands()
    models = {}
    for (kind, item), d in data.items():
        labels = dict(d["label"])
        label = labels.get("en") or labels.get("mul") or next(
            (labels[x] for x in ("es", "de", "fr", "pt", "it", "id") if x in labels), None)
        if not label or not re.search(r"[A-Za-z0-9]", label):
            continue
        cats = categories.get(item, [])
        about = " ".join(d["about"])
        brand, name = split_brand(label, prefixes[kind])
        if item in keep and not brand:
            brand = "?"  # common.tsv says which
        if not brand:
            for v in d["brand"] + d["maker"]:
                maker = names.get(v, "")
                brand = next((b for p, b, _ in prefixes[kind] if maker.lower() == p.lower()), None)
                brand = brand or split_brand(maker, prefixes[kind])[0]
                if brand:
                    break
        first, last, over = years(d, cats)
        why = None
        if not brand:
            why = "brand"
        elif NOT_FOR_SALE & set(d["class"]):
            why = "not for sale (kind)"
        elif NOT_FOR_SALE_WORDS.search(label + " " + about):
            why = "not for sale (words)"
        elif NOT_FOR_SALE_LABEL.search(label):
            why = "not for sale (label)"
        elif any(NOT_FOR_SALE_CATEGORY.search(c) for c in cats) or (
            not first and any(MAYBE_NOT_FOR_SALE.search(c) for c in cats)
        ):
            why = "not for sale (category)"
        elif last and last < 1970:
            why = "before 1970"
        elif not last and OLD_NAME.match(name):
            why = "old name"
        elif CHASSIS.get(brand) and CHASSIS[brand].match(name):
            why = "generation"
        if why and not (brand and item in keep):
            report[why].append((kind, item, label, [names.get(v) for v in d["maker"]], last))
            continue
        body = None
        kinds = " ; ".join(names.get(v, "") for v in d["body"])
        for source in (" ; ".join(cats), kinds, about):
            body = next((b for k, b, rx in BODIES if k == kind and rx.search(source)), None)
            if body:
                break
        models[kind, item] = {
            "kind": kind, "item": item, "brand": brand, "name": name, "label": label, "body": body, "first": first, "last": last,
            "over": over, "sold": sold(cats), "links": max(map(int, d["links"]), default=0), "images": list(dict.fromkeys(d["image"])), "wiki": d["wiki"],
            "about": about, "aliases": list(d["alias"]) + [v for _, v in d["label"]],
            "parents": set(d["partof"] + d["series"] + d["body"]),
        }
    return models


def merge(models, report):
    """Drops generations of a model that is in the list and joins entries that are the same model."""
    by_name = {}
    for m in sorted(models.values(), key=lambda m: -m["links"]):
        key = m["kind"], m["brand"], plain(m["name"])
        if key not in by_name:
            by_name[key] = m
            continue
        kept = by_name[key]
        report["duplicate"].append((m["kind"], m["item"], m["label"], kept["item"], m["last"]))
        kept["images"] += [i for i in m["images"] if i not in kept["images"]]
        kept["aliases"] += m["aliases"]
        kept["body"] = kept["body"] or m["body"]
        kept["first"] = min(filter(None, (kept["first"], m["first"])), default=None)
        kept["last"] = max(filter(None, (kept["last"], m["last"])), default=None)
    out = {}
    for key, m in list(by_name.items()):
        words = m["name"].split(" ")
        parent = None
        for n in range(len(words) - 1, 0, -1):
            rest = " ".join(words[n:])
            base = by_name.get((m["kind"], m["brand"], plain(" ".join(words[:n]))))
            if base and GENERATION.match(rest) and (rest.startswith("(") or m["kind"] == "car"):
                parent = base
                break
            # "Fiesta Active MK7": a version hardly anyone wrote about, next to the model itself.
            if base and not m["last"] and m["links"] < 4:
                parent = base
                break
        if parent:
            report["generation"].append((m["kind"], m["item"], m["label"], parent["label"], m["last"]))
            parent["last"] = max(filter(None, (parent["last"], m["last"])), default=None)
            parent.setdefault("generations", []).append(m)
        else:
            out[key] = m
    for key, m in list(out.items()):
        if not m["last"] and (m["links"] < 2 or not m["images"] and m["links"] < 3):
            report["unknown"].append((m["kind"], m["item"], m["label"], m["links"], None))
            del out[key]
    return out


# Groups of models, and names that only make sense in an encyclopedia.
NOT_A_MODEL = re.compile(r"^Category:|\bgeneration\b|\bmodels\b|\bvehicles$|minivans$|series vans$|^Benz | / | - |\(\w\)$|^AUTECH$", re.I)
# "Jaguar XJ (X358)", "Opel Astra H": generations that came without the model itself, or under another name.
WITH_CODE = re.compile(r"^(.+?) \([^)]*\)$")
WITH_LETTER = re.compile(r"^(.+?) [A-K]( Sedan| Grand Sport)?$")


def tidy(models, report, common):
    """Cleans the names. [common] are the names in common.tsv, which are left as they are."""
    out = {}
    for m in sorted(models.values(), key=lambda m: -m["links"]):
        name = m["name"]
        if NOT_A_MODEL.search(name):
            report["not a model"].append((m["kind"], m["item"], m["label"]))
            continue
        name = re.sub(rf"^{re.escape(m['brand']).replace('\\-', '[- ]')} ", "", name)
        if name.isalpha() and name.isupper() and len(name) > 5:
            name = name.capitalize()
        code = WITH_CODE.match(name) or (WITH_LETTER.match(name) if m["brand"] in ("Opel", "Peugeot") else None)
        if code:
            name = code[1]
            if (m["kind"], m["brand"], plain(name)) in models.keys() | common:
                report["generation"].append((m["kind"], m["item"], m["label"], name, m["last"]))
                continue
        key = m["kind"], m["brand"], plain(name)
        if key in out or key in common:
            report["duplicate"].append((m["kind"], m["item"], m["label"], name, m["last"]))
            continue
        out[key] = {**m, "name": name}
    return out
