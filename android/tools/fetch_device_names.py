"""Builds the phone-name table the app ships with: model code -> retail name ("SM-A065F" -> "Samsung Galaxy A06").

Source: Google Play's public list of supported devices. Run in CI before the app is built; if the
download fails the app still builds and falls back to what the phone reports about itself.
"""
import csv, gzip, io, sys, urllib.request

URL = "https://storage.googleapis.com/play_public/supported_devices.csv"
out = sys.argv[1]

raw = urllib.request.urlopen(URL, timeout=60).read()
text = raw.decode("utf-16") if raw[:2] in (b"\xff\xfe", b"\xfe\xff") else raw.decode("utf-8", "replace")
rows = csv.reader(io.StringIO(text))
next(rows)  # Retail Branding, Marketing Name, Device, Model

def brand(b: str) -> str:
    b = b.strip()
    return b[:1].upper() + b[1:] if b.islower() else b

names = {}
for r in rows:
    if len(r) < 4:
        continue
    b, name, device, model = (x.strip() for x in r[:4])
    if not name or not model or name.lower() == model.lower():
        continue
    full = name if name.lower().startswith(b.lower()) or not b else f"{brand(b)} {name}"
    for key in (model.lower(), "device:" + device.lower()):
        names.setdefault(key, full)

with gzip.open(out, "wt", encoding="utf-8") as f:
    for k in sorted(names):
        f.write(f"{k}\t{names[k]}\n")
print(f"{len(names)} names -> {out}")
