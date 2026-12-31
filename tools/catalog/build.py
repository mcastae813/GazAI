#!/usr/bin/env python3
"""Makes the vehicle list that comes with the app. See README.md in this folder.

    python3 tools/catalog/build.py --work /tmp/gazai-catalog

Writes app/src/main/assets/catalog/models.tsv, credits.tsv and pictures/*.webp. Needs Python 3.11+ and ImageMagick.
"""
import argparse
import collections
import datetime
import hashlib
import html
import pathlib
import re
import subprocess
import urllib.parse
from concurrent.futures import ThreadPoolExecutor

import fetch
import models
from wikimedia import commons_info, get

HERE = pathlib.Path(__file__).parent
OUT = HERE.parents[1] / "app/src/main/assets/catalog"
SIZE, QUALITY = "440x330>", "58"  # of the pictures in the app
GENERIC = {"pickup", "truck", "compacttruck", "car", "suv", "van", "scooter", "motorcycle", "minivan", "motorbike"}
RECENT = 2000  # a model sold since then comes before older ones

# Licences that allow use, changes and passing on, with credit. Anything else is left out: GFDL, "fair use", NC, ND, unclear.
LICENCES = [
    (re.compile(r"^cc0"), "CC0"),
    (re.compile(r"^(pd|public domain)"), "Public domain"),
    # The country after the version, as in "CC BY-SA 3.0 de", is part of the licence.
    (re.compile(r"^cc[- ]by[- ]sa[- ](\d\.\d)(?:[- ]([a-z]{2}))?$"), "CC BY-SA {} {}"),
    (re.compile(r"^cc[- ]by[- ](\d\.\d)(?:[- ]([a-z]{2}))?$"), "CC BY {} {}"),
]


def licence(info):
    """The licence of a Commons file in the words of the app, or None when it isn't one we can use."""
    if info.get("NonFree", "").lower() in ("true", "1") or info.get("DeletionReason"):
        return None
    for text in (info.get("License", ""), info.get("LicenseShortName", "")):
        for pattern, name in LICENCES:
            if m := pattern.match(text.strip().lower()):
                return name.format(*(g or "" for g in m.groups())).strip()
    return None


def author(info):
    """The author in plain text. Attribution is what the author asks to be called, when they say so."""
    for key in ("Attribution", "Artist"):
        text = re.sub(r"<(style|script).*?</\1>|<span[^>]*display: ?none.*?</span>", "", info.get(key, ""), flags=re.S)
        text = html.unescape(re.sub(r"<[^>]+>", " ", text))
        text = re.sub(r"\s+", " ", text).strip(" .,;")
        text = re.sub(r"^(photo(graph)?|picture|image)? ?(by|:) ", "", text, flags=re.I)
        text = re.sub(r"\s*\(\s*talk[^)]*\)|This file was.*$|\s*Original uploader.*$", "", text, flags=re.I).strip()
        text = re.sub(r"^User: ?", "", text)
        if text and text.lower() not in ("the", "own work", "me", "pd"):
            return text if len(text) <= 90 else text[:87].rstrip() + "..."
    return ""


def usable(info):
    """Why a picture can't be used, or None when it can."""
    if not info:
        return "missing"
    if info["mime"] not in ("image/jpeg", "image/png"):
        return "not a photo"
    if info["width"] < 500 or info["height"] < 280:
        return "too small"
    if not 0.9 <= info["width"] / info["height"] <= 2.6:
        return "shape"
    if not licence(info):
        return "licence"
    if licence(info).startswith("CC BY") and (not author(info) or re.search(r"unknown|not provided", author(info), re.I)):
        return "author"
    return None


def file_name(url):
    return urllib.parse.unquote(url.rsplit("/", 1)[-1]).replace("_", " ")


def aliases(m, more):
    """Other names people may look for: short, in Latin letters and really different from the name."""
    own = models.plain(m["name"])
    seen, out = {own, models.plain(m["brand"] + m["name"])}, []
    for text in more + m["aliases"]:
        text = re.sub(rf"^({re.escape(m['brand'])}|Maruti Suzuki|Hero Honda) ", "", text.strip(), flags=re.I)
        key = models.plain(text)
        if text not in more and (re.search(rf"wiki|{re.escape(m['brand'])}", text, re.I) or key in GENERIC):
            continue
        if len(key) < 2 or key in seen or len(text) > 28 or re.search(r"[(\[{;:/|]|gener", text) or key.isdigit() and text not in more:
            continue
        # What the name itself already finds needs no second name.
        if text not in more and (key in own or re.search(r"[^\x00-\u024f]", text)):
            continue
        seen.add(key)
        out.append(text)
    return out[:max(6, len(more))]


def common(found, raw):
    """The hand-kept list, matched with what came from Wikidata: [(entry, extra names)]."""
    by_item = {m["item"]: m for m in raw.values()}
    by_item.update({m["item"]: m for m in found.values()})
    out, missing = [], []
    for row in models.table("common.tsv"):
        kind, brand, name, source, body, other, page = (x.strip() for x in (row + [""] * 7)[:7])
        if source == "-":
            assert page, f"{brand} {name} needs a source"
            m = {"item": "x-" + re.sub(r"[^a-z0-9]+", "-", f"{brand} {name}".lower()), "last": models.THIS_YEAR, "links": 0,
                 "images": [], "aliases": [], "body": None}
        elif re.fullmatch(r"Q\d+", source):
            m = by_item.get(source)
        else:
            m = found.get((kind, brand, models.plain(source or name)))
        if m is None:
            missing.append(f"{brand} {name} ({source})")
            continue
        for key in [k for k, v in found.items() if v["item"] == m["item"] or k == (kind, brand, models.plain(name))]:
            other_entry = found.pop(key)
            if other_entry["item"] != m["item"]:
                m["images"] = m["images"] + other_entry["images"]
        out.append(({**m, "kind": kind, "brand": brand, "name": name, "body": body or m["body"]}, [x for x in other.split("|") if x]))
    if missing:
        raise SystemExit("common.tsv has models that were not found on Wikidata: " + ", ".join(missing))
    return out


# Wikipedia's article ends, but the name was used again later, or it was sold for longer in Latin America.
STILL_SOLD = {"Ford Territory", "Chevrolet Tracker", "Chevrolet N300", "Land Rover Defender", "Jeep Commander", "Chrysler Pacifica", "Volkswagen Beetle"}


def sold(m, generations, is_common):
    """"1994–2012", "1994–", or nothing when Wikipedia doesn't say in which year it was introduced.

    The last year is only used for the common models, where it was checked, and not when it is recent: names come back,
    and a model often goes on in some countries.
    """
    start, end = m.get("sold") or (None, None)
    if not start:
        return ""
    starts = [int(g[:4]) for g in generations]
    ends = [int(g[5:] or 9999) for g in generations]
    start = min([start, *starts])
    if end and (not is_common or end >= 2020 or f"{m['brand']} {m['name']}" in STILL_SOLD or max(ends, default=0) > end or end < start):
        end = None
    return f"{start}–{end or ''}"


def rank(m):
    """Models sold in recent decades first, then those of unknown age, then the old ones; well-known ones first."""
    last = m["last"]
    group = 1 if last and last >= RECENT else 2 if not last else 3 if last >= 1985 else 4
    return group, -m["links"], m["name"].lower()


def path(info):
    """Where Wikimedia keeps the file: "7/71/Name.jpg". The addresses of all its sizes follow from it."""
    m = re.match(r"https://(?:upload|thumb)\.wikimedia\.org/wikipedia/commons/(?:thumb/)?(./../[^/?]+)", info["thumb"])
    return m[1]


def thumb(info, width):
    """A thumbnail in one of the widths Wikimedia keeps ready (250, 330, 500, 960, ...). It refuses any other."""
    p = path(info)
    return f"https://thumb.wikimedia.org/wikipedia/commons/thumb/{p}/{width}px-{p.rsplit('/', 1)[1]}"


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--work", required=True, type=pathlib.Path, help="folder for downloads; delete it to fetch everything again")
    p.add_argument("--no-pictures", action="store_true", help="only the list, leave the pictures in the app as they are")
    args = p.parse_args()
    args.work.mkdir(parents=True, exist_ok=True)

    by_hand = [r for r in models.table("common.tsv") if len(r) > 3 and re.fullmatch(r"Q\d+", r[3])]
    rows, names, categories = fetch.fetch(args.work, {k: [r[3] for r in by_hand if r[0] == k] for k in fetch.CLASSES})
    report = collections.defaultdict(list)
    raw = models.collect(rows, names, categories, report, keep={r[3] for r in by_hand})
    found = models.merge(raw, report)
    first = common(found, raw)
    found = models.tidy(found, report, {(m["kind"], m["brand"], models.plain(m["name"])) for m, _ in first})

    chosen = {r[0]: r[1] for r in models.table("pictures.tsv")}  # item -> file, or "-" for none
    entries = [(m, other, True) for m, other in first] + [
        (m, [], False) for m in sorted(found.values(), key=lambda m: (m["kind"], m["brand"], rank(m)))]
    # The generations of a few common models come right after the model: same name, their own years and picture.
    generations = collections.defaultdict(list)
    for item, years, file, *_ in models.table("generations.tsv"):
        generations[item].append((years, file))
        chosen[f"{item}-{years[:4]}"] = file
    spans = {item: [y for y, _ in g] for item, g in generations.items()}
    entries = [e for m, other, is_common in entries for e in [(m, other, is_common)] + [
        ({**m, "item": f"{m['item']}-{years[:4]}", "years": years}, other, is_common) for years, _ in reversed(generations.pop(m["item"], []))]]
    assert not generations, f"generations.tsv has models that are not in the list: {list(generations)}"
    candidates = {}
    for m, _, _ in entries:
        pick = chosen.get(m["item"])
        candidates[m["item"]] = [] if pick == "-" else [pick] if pick else [file_name(u) for u in m["images"]]
    info = commons_info(args.work, [f for fs in candidates.values() for f in fs])

    refused = collections.Counter()
    pictures = {}
    for item, files in candidates.items():
        for f in files:
            why = usable(info[f])
            if not why:
                pictures[item] = info[f]
                break
            refused[why] += 1
            if chosen.get(item):
                raise SystemExit(f"pictures.tsv: {f} can't be used ({why})")

    # Brands in the order people meet them here, then by name.
    order = list(dict.fromkeys((m["kind"], m["brand"]) for m, _, is_common in entries if is_common))
    brands = {b: i for i, b in enumerate(order)}
    entries.sort(key=lambda e: (e[0]["kind"], brands.get((e[0]["kind"], e[0]["brand"]), 999), e[0]["brand"].lower()))

    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "pictures").mkdir(exist_ok=True)
    lines, credits, used, bundled = [], [], {}, set()
    for m, other, is_common in entries:
        item = m["item"]
        assert item not in used, f"{m['brand']} {m['name']} is in the list twice ({used[item]})"
        used[item] = m["name"]
        pic = pictures.get(item)
        if pic and is_common:
            bundled.add(item)
        if pic:
            credits.append([item, licence(pic), author(pic)])
        lines.append([
            item, "c" if m["kind"] == "car" else "m", m["brand"], m["name"], m["body"] or "", "|".join(aliases(m, other)),
            ("*" if is_common else "") + ("+" if item in bundled else ""),
            path(pic) if pic else "", str(pic["width"]) if pic else "", str(pic["height"]) if pic else "", m.get("years", ""),
            "" if m.get("years") else sold(m, spans.get(item, []), is_common),
        ])
    today = datetime.date.today().isoformat()
    for name, table in (("models.tsv", lines), ("credits.tsv", credits)):
        clean = ["\t".join(re.sub(r"[\t\n\r]+", " ", x) for x in line) for line in table]
        (OUT / name).write_text(f"# Made by tools/catalog/build.py on {today}. Don't edit by hand.\n" + "\n".join(clean) + "\n")

    if not args.no_pictures:
        bundle(args.work, {i: pictures[i] for i in bundled})

    for kind in ("car", "motorcycle"):
        some = [m for m, _, _ in entries if m["kind"] == kind and not m.get("years")]
        print(f"{kind}: {len({m['brand'] for m in some})} brands, {len(some)} models, "
              f"{sum(m['item'] in pictures for m in some)} with a picture, {sum(m['item'] in bundled for m in some)} of them in the app")
    print("pictures by years:", sum("years" in m for m, _, _ in entries))
    print("common models without a picture:", ", ".join(f"{m['brand']} {m['name']}" for m, _, c in entries if c and m["item"] not in pictures))
    print("pictures refused:", dict(refused))
    print("left out:", {k: len(v) for k, v in report.items()})
    size = sum(f.stat().st_size for f in OUT.rglob("*") if f.is_file())
    print(f"{size / 1e6:.1f} MB in {OUT}")


def bundle(work, pictures):
    """Downloads the pictures that come with the app and makes them small. Three at a time: Wikimedia limits bursts."""
    raw = work / "pictures"
    raw.mkdir(exist_ok=True)

    def one(pair):
        item, info = pair
        source = raw / f"{item}-{hashlib.sha1(info['file'].encode()).hexdigest()[:10]}"
        target = OUT / "pictures" / f"{item}.webp"
        if not source.exists():
            source.write_bytes(get(thumb(info, 960 if info["width"] > 960 else 500), accept="image/*"))
            target.unlink(missing_ok=True)  # another picture than last time
        if not target.exists() or target.stat().st_mtime < source.stat().st_mtime:
            subprocess.run(["magick", str(source), "-auto-orient", "-resize", SIZE, "-strip", "-quality", QUALITY,
                            "-define", "webp:method=6", str(target)], check=True)
        return target

    with ThreadPoolExecutor(3) as pool:
        keep = set(pool.map(one, sorted(pictures.items())))
    for old in set((OUT / "pictures").glob("*")) - keep:
        old.unlink()


if __name__ == "__main__":
    main()
