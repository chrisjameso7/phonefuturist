#!/usr/bin/env python3
"""Builds the PF Bench Full Toronto road graph into the benchassets pack.

Source: the BBBike extract of Toronto from OpenStreetMap (© OpenStreetMap contributors,
ODbL 1.0). Drivable roads become a directed graph like a navigation app's: nodes are
junctions, edges carry travel time from the speed limit (or a default for the road type),
one-way rules are kept, and only the largest strongly connected part is kept so every
route the test asks for exists. Lengths and times are rounded to integers here, so the
engine works only in integers and every phone gets the same answer.

Output: map/toronto.graph (binary, little-endian) and map/credits.json.
  "PFMAP001", u32 nodes, u32 edges, i32 lat[n] (microdegrees), i32 lon[n],
  u32 offsets[n+1], u32 targets[e], u32 time_ds[e] (deciseconds)

Usage: fetch_map.py <output dir>   (needs osmium: pip install osmium)
"""
import json
import math
import struct
import sys
import time
import urllib.request
from array import array
from pathlib import Path

import osmium

URL = "https://download.bbbike.org/osm/bbbike/Toronto/Toronto.osm.pbf"
UA = "PhoneFuturistLabsBuild/1.0 (https://phonefuturist.com; PF Bench Full test data)"
SPEED = {  # km/h when there's no usable maxspeed
    "motorway": 100, "trunk": 80, "primary": 60, "secondary": 50, "tertiary": 40,
    "unclassified": 40, "residential": 40, "living_street": 10, "service": 20,
    "motorway_link": 60, "trunk_link": 50, "primary_link": 40, "secondary_link": 40, "tertiary_link": 30,
}


def download(dest):
    req = urllib.request.Request(URL, headers={"User-Agent": UA})
    for attempt in range(4):
        try:
            with urllib.request.urlopen(req, timeout=300) as r, open(dest, "wb") as f:
                while chunk := r.read(1 << 20):
                    f.write(chunk)
            return
        except Exception:
            if attempt == 3:
                raise
            time.sleep(5 * (attempt + 1))


class Roads(osmium.SimpleHandler):
    def __init__(self):
        super().__init__()
        self.ways = []  # (node ids, speed km/h, oneway: 0 both, 1 forward, -1 backward)
        self.coords = {}

    def way(self, w):
        hw = w.tags.get("highway")
        if hw not in SPEED:
            return
        if w.tags.get("access") in ("no", "private") or w.tags.get("motor_vehicle") == "no":
            return
        speed = SPEED[hw]
        ms = w.tags.get("maxspeed", "")
        if ms.split(" ")[0].isdigit():
            v = int(ms.split(" ")[0])
            speed = round(v * 1.609) if "mph" in ms else v
        speed = max(5, min(speed, 130))
        ow = w.tags.get("oneway", "")
        oneway = 1 if ow in ("yes", "1", "true") else -1 if ow == "-1" else 0
        if oneway == 0 and (hw == "motorway" or w.tags.get("junction") in ("roundabout", "circular")):
            oneway = 1
        nodes = []
        for n in w.nodes:
            if not n.location.valid():
                return
            nodes.append(n.ref)
            self.coords[n.ref] = (n.location.lat, n.location.lon)
        if len(nodes) >= 2:
            self.ways.append((nodes, speed, oneway))


def metres(a, b):
    la1, lo1 = map(math.radians, a)
    la2, lo2 = map(math.radians, b)
    h = math.sin((la2 - la1) / 2) ** 2 + math.cos(la1) * math.cos(la2) * math.sin((lo2 - lo1) / 2) ** 2
    return 2 * 6371008.8 * math.asin(math.sqrt(h))


def largest_scc(n, adj):
    """Iterative Kosaraju. Returns a list of node indices in the biggest component."""
    order, seen = [], bytearray(n)
    for s in range(n):
        if seen[s]:
            continue
        stack = [(s, 0)]
        seen[s] = 1
        while stack:
            v, i = stack[-1]
            if i < len(adj[v]):
                stack[-1] = (v, i + 1)
                u = adj[v][i][0]
                if not seen[u]:
                    seen[u] = 1
                    stack.append((u, 0))
            else:
                stack.pop()
                order.append(v)
    radj = [[] for _ in range(n)]
    for v in range(n):
        for u, _ in adj[v]:
            radj[u].append(v)
    comp = [-1] * n
    best, best_size, c = -1, 0, 0
    for s in reversed(order):
        if comp[s] != -1:
            continue
        stack, size = [s], 0
        comp[s] = c
        while stack:
            v = stack.pop()
            size += 1
            for u in radj[v]:
                if comp[u] == -1:
                    comp[u] = c
                    stack.append(u)
        if size > best_size:
            best, best_size = c, size
        c += 1
    return [v for v in range(n) if comp[v] == best]


def main(out):
    out = Path(out) / "map"
    out.mkdir(parents=True, exist_ok=True)
    pbf = Path("/tmp/toronto.osm.pbf")
    if not pbf.exists():
        download(pbf)
    roads = Roads()
    roads.apply_file(str(pbf), locations=True)

    # Junctions: way ends and nodes shared by two or more ways. Everything between them is folded into the edge.
    use = {}
    for nodes, _, _ in roads.ways:
        for n in nodes:
            use[n] = use.get(n, 0) + 1
    junction = set()
    for nodes, _, _ in roads.ways:
        junction.add(nodes[0]); junction.add(nodes[-1])
        junction.update(n for n in nodes if use[n] > 1)
    ids = sorted(junction)
    index = {n: i for i, n in enumerate(ids)}
    adj = [[] for _ in ids]
    for nodes, speed, oneway in roads.ways:
        start, length = nodes[0], 0.0
        for a, b in zip(nodes, nodes[1:]):
            length += metres(roads.coords[a], roads.coords[b])
            if b in junction:
                ds = max(1, round(length / (speed / 3.6) * 10))
                u, v = index[start], index[b]
                if u != v:
                    if oneway >= 0:
                        adj[u].append((v, ds))
                    if oneway <= 0:
                        adj[v].append((u, ds))
                start, length = b, 0.0

    keep = largest_scc(len(ids), adj)
    remap = {old: new for new, old in enumerate(keep)}
    lat, lon, offsets, targets, times = array("i"), array("i"), array("I", [0]), array("I"), array("I")
    for old in keep:
        la, lo = roads.coords[ids[old]]
        lat.append(round(la * 1e6)); lon.append(round(lo * 1e6))
        best = {}
        for v, ds in adj[old]:
            if v in remap and (remap[v] not in best or ds < best[remap[v]]):
                best[remap[v]] = ds
        for v in sorted(best):
            targets.append(v); times.append(best[v])
        offsets.append(len(targets))
    with open(out / "toronto.graph", "wb") as f:
        f.write(b"PFMAP001")
        f.write(struct.pack("<II", len(keep), len(targets)))
        for a in (lat, lon, offsets, targets, times):
            if sys.byteorder != "little":
                a.byteswap()
            f.write(a.tobytes())
    size = (out / "toronto.graph").stat().st_size
    (out / "credits.json").write_text(json.dumps({
        "source": "OpenStreetMap (BBBike Toronto extract)",
        "attribution": "© OpenStreetMap contributors",
        "licence": "ODbL 1.0",
        "licenceUrl": "https://opendatacommons.org/licenses/odbl/1-0/",
        "copyrightUrl": "https://www.openstreetmap.org/copyright",
        "nodes": len(keep), "edges": len(targets), "checksum": 0,
    }, indent=1))
    print(f"{len(keep)} junctions, {len(targets)} road segments, {size / 1e6:.1f} MB")


if __name__ == "__main__":
    main(sys.argv[1])
