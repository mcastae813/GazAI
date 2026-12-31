"""Polite access to Wikidata and Wikimedia Commons, with everything kept in a work folder so a run can be repeated."""
import csv
import io
import json
import pathlib
import time
import urllib.error
import urllib.parse
import urllib.request
from concurrent.futures import ThreadPoolExecutor

# Wikimedia asks automated clients to say who they are. The project's address is enough: no personal data.
AGENT = "GazAI-catalog/1.0 (https://github.com/mcastae813/GazAI)"


def get(url, data=None, accept="application/json", tries=6):
    for attempt in range(tries):
        try:
            body = urllib.parse.urlencode(data).encode() if data else None
            req = urllib.request.Request(url, body, {"User-Agent": AGENT, "Accept": accept})
            with urllib.request.urlopen(req, timeout=70) as r:
                return r.read()
        except urllib.error.HTTPError as e:
            if e.code not in (429, 500, 502, 503, 504) or attempt == tries - 1:
                raise
            wait = e.headers.get("Retry-After", "")
            time.sleep(int(wait) if wait.isdigit() else 5 * 2 ** attempt)
        except (urllib.error.URLError, TimeoutError):
            if attempt == tries - 1:
                raise
            time.sleep(5 * 2 ** attempt)


def sparql(work: pathlib.Path, name: str, query: str):
    """Rows of a Wikidata query as dicts. Item addresses are shortened to Q-numbers."""
    file = work / f"{name}.csv"
    if not file.exists():
        text = get("https://query.wikidata.org/sparql", {"query": query}, "text/csv").decode()
        if "TimeoutException" in text:
            raise RuntimeError(f"Wikidata ran out of time on {name}")
        file.write_text(text.replace("http://www.wikidata.org/entity/", ""))
    return list(csv.DictReader(io.StringIO(file.read_text())))


def commons_info(work: pathlib.Path, files):
    """Size, author and licence of Commons files, asked for 50 at a time. Returns {name: info or None}."""
    store = work / "commons.json"
    known = json.loads(store.read_text()) if store.exists() else {}
    todo = [f for f in dict.fromkeys(files) if f not in known]

    def ask(batch):
        reply = json.loads(get("https://commons.wikimedia.org/w/api.php", {
            "action": "query", "format": "json", "formatversion": "2", "prop": "imageinfo", "redirects": "1",
            "iiprop": "size|extmetadata|mime|url", "iiurlwidth": "330",
            "iiextmetadatafilter": "License|LicenseShortName|LicenseUrl|Artist|Attribution|NonFree|Restrictions|DeletionReason",
            "titles": "|".join("File:" + f for f in batch),
        }))
        if "query" not in reply:
            raise RuntimeError(f"Commons said: {reply}")
        q = reply["query"]
        moved = {m["from"]: m["to"] for m in q.get("normalized", [])}
        redirected = {m["from"]: m["to"] for m in q.get("redirects", [])}
        pages = {p["title"]: p for p in q["pages"]}
        out = {}
        for f in batch:
            title = moved.get("File:" + f, "File:" + f)
            title = redirected.get(title, title)
            info = (pages.get(title, {}).get("imageinfo") or [None])[0]
            if info:
                info = {
                    "file": title.removeprefix("File:"), "width": info["width"], "height": info["height"],
                    "mime": info["mime"], "thumb": info.get("thumburl"),
                    **{k: v["value"] for k, v in info.get("extmetadata", {}).items()},
                }
            out[f] = info
        return out

    with ThreadPoolExecutor(3) as pool:
        for n, out in enumerate(pool.map(ask, [todo[i:i + 50] for i in range(0, len(todo), 50)])):
            known.update(out)
            if n % 10 == 9:
                store.write_text(json.dumps(known, ensure_ascii=False))
    store.write_text(json.dumps(known, ensure_ascii=False))
    return {f: known[f] for f in files}


def categories(work: pathlib.Path, titles, lang="en"):
    """Categories of Wikipedia articles. They know when a model was sold; Wikidata mostly doesn't."""
    store = work / f"categories-{lang}.json"
    known = json.loads(store.read_text()) if store.exists() else {}
    todo = [t for t in dict.fromkeys(titles) if t not in known]
    batches = [todo[i:i + 50] for i in range(0, len(todo), 50)]

    def ask(batch):
        found = {t: [] for t in batch}
        more = {}
        while True:
            reply = json.loads(get(f"https://{lang}.wikipedia.org/w/api.php", {
                "action": "query", "format": "json", "formatversion": "2", "prop": "categories", "clshow": "!hidden",
                "cllimit": "max", "titles": "|".join(batch), **more,
            }))
            for page in reply["query"]["pages"]:
                found.setdefault(page["title"], []).extend(
                    c["title"].split(":", 1)[1] for c in page.get("categories", []))
            more = reply.get("continue")
            if not more:
                return found

    with ThreadPoolExecutor(3) as pool:
        for found in pool.map(ask, batches):
            known.update(found)
            store.write_text(json.dumps(known, ensure_ascii=False))
    return known
