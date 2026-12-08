#!/usr/bin/env python3
"""Downloads the PF Bench Full Wikipedia text into the benchassets pack.

Plain text of the articles pinned in tools/bench_wiki.txt, from English Wikipedia
(CC BY-SA 4.0). Each article is pinned to the revision fetched and credited in
wiki/credits.json, which the app lists under Licences. Articles are joined with the byte
0x1E into wiki/corpus.txt. CI then stamps the engine's checksum into credits.json.

Usage: fetch_wiki_text.py <output dir>
"""
import hashlib
import json
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

API = "https://en.wikipedia.org/w/api.php"
UA = "PhoneFuturistLabsBuild/1.0 (https://phonefuturist.com; PF Bench Full test data)"
PIN = Path(__file__).with_name("bench_wiki.txt")


def get(params):
    params = {**params, "format": "json", "formatversion": "2"}
    req = urllib.request.Request(API + "?" + urllib.parse.urlencode(params), headers={"User-Agent": UA})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=60) as r:
                return json.load(r)
        except Exception:
            if attempt == 3:
                raise
            time.sleep(2 * (attempt + 1))


def main(out):
    out = Path(out) / "wiki"
    out.mkdir(parents=True, exist_ok=True)
    titles = [t.strip() for t in PIN.read_text().splitlines() if t.strip()]
    texts, credits = [], []
    for title in titles:
        data = get({"action": "query", "prop": "extracts|revisions", "explaintext": 1, "exsectionformat": "plain",
                    "rvprop": "ids", "redirects": 1, "titles": title})
        page = data["query"]["pages"][0]
        text = (page.get("extract") or "").replace("\x1e", " ").strip()
        if len(text) < 5000:
            print(f"skipped (too short): {title}")
            continue
        texts.append(f"{page['title']}\n\n{text}")
        rev = page["revisions"][0]["revid"]
        credits.append({
            "title": page["title"],
            "revision": rev,
            "url": f"https://en.wikipedia.org/w/index.php?oldid={rev}",
            "author": "Wikipedia contributors",
            "licence": "CC BY-SA 4.0",
            "licenceUrl": "https://creativecommons.org/licenses/by-sa/4.0/",
        })
        time.sleep(0.2)
    corpus = "\x1e".join(texts).encode("utf-8")
    (out / "corpus.txt").write_bytes(corpus)
    set_id = hashlib.sha256(corpus).hexdigest()[:12]
    (out / "credits.json").write_text(json.dumps({"setId": set_id, "checksum": 0, "articles": credits}, ensure_ascii=False, indent=1))
    print(f"{len(credits)} articles, {len(corpus) / 1e6:.1f} MB, set {set_id}")


if __name__ == "__main__":
    main(sys.argv[1])
