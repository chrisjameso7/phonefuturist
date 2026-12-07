#!/usr/bin/env python3
"""Downloads the PF Bench Full photo set from Wikimedia Commons into the benchassets pack.

Only openly licensed Featured Pictures are used (CC0, CC BY, CC BY-SA, public domain).
Every photo is centre-cropped to 4:3, resized to 4000x3000 (12 MP, like a phone camera),
saved as a JPEG at quality 92 with metadata removed, and credited in credits.json, which
the app shows on the PF Bench Full screen.

The set is pinned in tools/bench_photos.txt (one "File:..." title per line) so every phone
runs the same photos. If that file is empty, the script picks photos by searching Commons
and prints the titles so they can be pinned.

Usage: fetch_bench_assets.py <output dir>   (needs Pillow)
"""
import hashlib
import html
import io
import json
import re
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

from PIL import Image, ImageOps

API = "https://commons.wikimedia.org/w/api.php"
UA = "PhoneFuturistLabsBuild/1.0 (https://phonefuturist.com; PF Bench Full test data)"
COUNT = 20
SIZE = (4000, 3000)
PIN_FILE = Path(__file__).with_name("bench_photos.txt")
SEARCHES = [
    "Toronto", "city night", "street", "food", "market", "macro insect", "flower", "bird",
    "mountain landscape", "lake", "sunset", "church interior", "architecture", "train", "beach",
]
ALLOWED = re.compile(r"^(CC0|CC[ -]BY(-SA)?( \d\.\d)?|Public domain|PD)", re.I)
BLOCKED = re.compile(r"NC|ND|GFDL only", re.I)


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


def fetch(url):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=120) as r:
                return r.read()
        except Exception:
            if attempt == 3:
                raise
            time.sleep(3 * (attempt + 1))


def plain(text):
    return html.unescape(re.sub(r"<[^>]+>", "", text or "")).strip()


def info(titles):
    data = get({
        "action": "query", "titles": "|".join(titles), "prop": "imageinfo",
        "iiprop": "url|size|mime|sha1|extmetadata", "iiurlwidth": "4800",
        "iiextmetadatafilter": "LicenseShortName|LicenseUrl|Artist|Credit",
    })
    out = []
    for page in data["query"]["pages"]:
        if "imageinfo" not in page:
            continue
        ii = page["imageinfo"][0]
        meta = ii.get("extmetadata", {})
        out.append({
            "title": page["title"],
            "width": ii["width"], "height": ii["height"], "mime": ii["mime"], "sha1": ii["sha1"],
            "download": ii.get("thumburl") or ii["url"], "page": ii["descriptionurl"],
            "licence": plain(meta.get("LicenseShortName", {}).get("value")),
            "licenceUrl": plain(meta.get("LicenseUrl", {}).get("value")),
            "author": plain(meta.get("Artist", {}).get("value"))[:120] or "Unknown",
        })
    return out


def usable(p):
    return (p["mime"] == "image/jpeg" and p["width"] >= 4000 and p["width"] >= p["height"] * 1.2
            and ALLOWED.match(p["licence"]) and not BLOCKED.search(p["licence"]))


def discover():
    chosen, seen = [], set()
    per_search = max(1, COUNT // len(SEARCHES) + 1)
    for term in SEARCHES:
        res = get({"action": "query", "list": "search", "srnamespace": "6", "srlimit": "30",
                   "srsearch": f'incategory:"Featured_pictures_on_Wikimedia_Commons" filetype:bitmap {term}'})
        titles = [r["title"] for r in res["query"]["search"] if r["title"] not in seen]
        picked = 0
        for i in range(0, len(titles), 20):
            for p in info(titles[i:i + 20]):
                if picked < per_search and len(chosen) < COUNT and usable(p):
                    chosen.append(p); seen.add(p["title"]); picked += 1
        if len(chosen) >= COUNT:
            break
    return chosen


def main():
    out = Path(sys.argv[1])
    photos_dir = out / "photos"
    photos_dir.mkdir(parents=True, exist_ok=True)
    pinned = [l.strip() for l in PIN_FILE.read_text().splitlines() if l.strip().startswith("File:")] \
        if PIN_FILE.exists() else []
    if pinned:
        photos = []
        for i in range(0, len(pinned), 20):
            photos += info(pinned[i:i + 20])
        order = {t: i for i, t in enumerate(pinned)}
        photos.sort(key=lambda p: order.get(p["title"], 999))
        bad = [p["title"] for p in photos if not usable(p)]
        if bad or len(photos) != len(pinned):
            sys.exit(f"Pinned photos missing or no longer usable: {bad or 'some titles not found'}")
    else:
        photos = discover()
        print("No pinned set; picked these (copy into tools/bench_photos.txt to pin):")
        for p in photos:
            print(p["title"])
    if len(photos) < COUNT:
        sys.exit(f"Only found {len(photos)} usable photos, need {COUNT}")

    credits, set_hash, total = [], hashlib.sha256(), 0
    for n, p in enumerate(photos[:COUNT], 1):
        img = Image.open(io.BytesIO(fetch(p["download"])))
        img = ImageOps.exif_transpose(img).convert("RGB")
        img = ImageOps.fit(img, SIZE, Image.LANCZOS)
        name = f"photo-{n:02d}.jpg"
        img.save(photos_dir / name, "JPEG", quality=92, optimize=True)
        total += (photos_dir / name).stat().st_size
        set_hash.update(p["sha1"].encode())
        credits.append({"file": name, "title": p["title"].removeprefix("File:"), "author": p["author"],
                        "licence": p["licence"], "licenceUrl": p["licenceUrl"], "source": p["page"],
                        "changes": "Cropped to 4:3 and resized to 4000x3000"})
        print(f"{name}  {p['licence']:<14} {p['title']}")
        time.sleep(0.5)  # be gentle with Commons
    manifest = {"setId": set_hash.hexdigest()[:12], "size": list(SIZE), "photos": credits}
    (out / "credits.json").write_text(json.dumps(manifest, indent=1, ensure_ascii=False))
    print(f"Photo set {manifest['setId']}: {len(credits)} photos, {total / 1e6:.1f} MB")


if __name__ == "__main__":
    main()
