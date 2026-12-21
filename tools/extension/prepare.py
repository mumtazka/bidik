"""Opt-in, isolated candidate collection. Run from the Bidik repository root."""
import concurrent.futures as cf
import hashlib
import io
import json
from pathlib import Path
import threading
import time

import requests
from urllib3.exceptions import HTTPError
from PIL import Image, ImageOps

ROOT = Path("artefak-lokal/1.2.0/extension")
POOL = ROOT / "candidates"
POOL.mkdir(parents=True, exist_ok=True)
API = "https://api.inaturalist.org/v2/observations"
LICENSE = "https://creativecommons.org/publicdomain/zero/1.0/"
S3 = "https://inaturalist-open-data.s3.amazonaws.com/photos/"
LIMIT = 88_000_000
lock = threading.Lock()
local = threading.local()
counter = ROOT / "byte-budget.txt"
spent = int(counter.read_text()) if counter.exists() else 0
stop = threading.Event()
next_get = 0.


def sha(data):
    return hashlib.sha256(data).hexdigest()


def collect(supplement=False):
    path = ROOT / ("supplement.json" if supplement else "pool.json")
    if path.exists():
        return json.loads(path.read_text())
    rows = []
    windows = [("Aves", 350000000), ("Plantae", 300000000),
                         ("Aves", 250000000), ("Plantae", 230000000),
                         ("Insecta", 370000000), ("Aves", 400000000)]
    if supplement:
        windows = [("Plantae", 360000000), ("Aves", 380000000)]
    for taxon, upper in windows:
        params = dict(iconic_taxa=taxon, photo_license="cc0", quality_grade="research",
                      per_page=200, id_below=upper, order="desc", order_by="id",
                      fields="id,user.id,photos.id,photos.license_code,photos.url,taxon.id")
        res = requests.get(API, params=params, timeout=25)
        res.raise_for_status()
        for obs in res.json()["results"]:
            if not obs.get("user", {}).get("id") or not obs.get("taxon"):
                continue
            group = sha(("bidik:inat:" + str(obs["user"]["id"])).encode())[:20]
            for p in obs["photos"]:
                n = int(p["id"])
                if p["license_code"] != "cc0" or p["url"] != f"{S3}{n}/square.jpg":
                    continue
                rows.append(dict(id=n, observation=int(obs["id"]), taxon=taxon,
                                 taxon_id=obs["taxon"]["id"], creator_group=group,
                                 source=f"https://www.inaturalist.org/photos/{n}",
                                 url=f"{S3}{n}/medium.jpg", license="cc0",
                                 license_url=LICENSE, query=res.url, checked=res.headers["Date"]))
                break
        print(taxon, upper, len(rows), flush=True)
        time.sleep(1.2)
    rows.sort(key=lambda r: sha(str(r["id"]).encode()))
    counts = {}
    ids = set()
    if supplement:
        for row in collect():
            group = row["creator_group"]
            counts[group] = counts.get(group, 0) + 1
            ids.add(row["id"])
    unique = []
    for r in rows:
        group = r["creator_group"]
        if r["id"] not in ids and counts.get(group, 0) < 10:
            ids.add(r["id"])
            counts[group] = counts.get(group, 0) + 1
            unique.append(r)
    path.write_text(json.dumps(unique, indent=2))
    return unique


def fetch(r):
    global next_get, spent
    n = int(r["id"])
    if (r["license"] != "cc0" or r["license_url"] != LICENSE or
            r["url"] != f"{S3}{n}/medium.jpg"):
        raise ValueError("Invalid photo source")
    path = POOL / f"{r['id']}.jpg"
    side = path.with_suffix(".json")
    if side.exists() and path.exists():
        return True
    if not hasattr(local, "session"):
        local.session = requests.Session()
    with lock:
        if spent >= LIMIT or stop.is_set():
            return False
        start = max(next_get, time.monotonic())
        next_get = start + .31
    time.sleep(max(0., start - time.monotonic()))
    try:
        with local.session.get(r["url"], timeout=8, stream=True, allow_redirects=False) as reply:
            if reply.status_code in (429, 503):
                stop.set()
                return False
            size = int(reply.headers.get("Content-Length", 0))
            if reply.status_code != 200 or size > 210000:
                return False
            raw = reply.raw.read(210001)
            with lock:
                spent += len(raw)
                counter.write_text(str(spent))
            if len(raw) > 210000 or (size and len(raw) != size):
                return False
            if r.get("source_sha256") and sha(raw) != r["source_sha256"]:
                raise ValueError("Source photo changed")
            with Image.open(io.BytesIO(raw)) as im:
                if im.format != "JPEG" or min(im.size) < 240 or max(im.size) > 500:
                    return False
                image = ImageOps.exif_transpose(im).convert("RGB")
                image.info.clear()
                image.save(path, quality=94, optimize=True)
            side.write_text(json.dumps(dict(r, source_sha256=sha(raw), sha256=sha(path.read_bytes()),
                                             width=image.width, height=image.height,
                                             downloaded=reply.headers.get("Date")), indent=2))
            return True
    except (OSError, requests.RequestException, HTTPError) as error:
        print(r["id"], type(error).__name__, flush=True)
        return False


def download(supplement=False):
    rows = collect(supplement)
    print("Pool", len(rows), flush=True)
    with cf.ThreadPoolExecutor(8) as worker:
        count = sum(1 for r in collect() if (POOL / f"{r['id']}.json").exists()) if supplement else 0
        for i, ok in enumerate(worker.map(fetch, rows, buffersize=16), 1):
            count += ok
            if i % 20 == 0:
                print("Downloaded", i, count, spent, flush=True)
            if count >= 601 or spent >= LIMIT or stop.is_set():
                stop.set()
                break
        print("Finished", count, spent, flush=True)


def digest(path):
    return sha(path.read_bytes())


def dhash(image):
    small = image.convert("L").resize((9, 8), Image.Resampling.LANCZOS)
    return sum(int(small.getpixel((x, y)) < small.getpixel((x+1, y))) << (8*y+x)
               for x in range(8) for y in range(8))


def audit():
    known = set()
    seen = []
    urls = set()
    for file in ("photos", "extra"):
        for entry in json.loads(Path(f"models/{file}.json").read_text()):
            path = Path(f"models/cc0/{entry['id']}.jpg")
            if digest(path) != entry["sha256"]:
                raise ValueError("Changed baseline")
            known.add(entry["sha256"])
            urls.add(entry["foreign_landing_url"])
            with Image.open(path) as im:
                seen.append(dhash(ImageOps.exif_transpose(im)))
    if len(known) != 76:
        raise ValueError("Expected 76 original images")
    rows = []
    groups = {}
    rejects = {}
    index = ROOT / "review.json"
    # Preserve stable numbering through repeated inspections of growing batches.
    previous = json.loads(index.read_text()) if index.exists() else []
    order = {r["id"]: i for i, r in enumerate(previous)}
    sides = sorted(POOL.glob("*.json"), key=lambda p:(order.get(int(p.stem),99999), p.stem))
    for side in sides:
        r = json.loads(side.read_text())
        path = side.with_suffix(".jpg")
        n = r["id"]
        if (digest(path) != r["sha256"] or r["license_url"] != LICENSE or
                r["license"] != "cc0" or r["url"] != f"{S3}{n}/medium.jpg" or
                r["source"] != f"https://www.inaturalist.org/photos/{n}"):
            raise ValueError("Invalid record")
        with Image.open(path) as im:
            if im.getexif() or im.size != (r["width"], r["height"]):
                raise ValueError("Unexpected EXIF or shape")
            bits, mirror = dhash(im), dhash(ImageOps.mirror(im))
        if r["source"] in urls or known.intersection([r["sha256"], r["source_sha256"]]):
            rejects[n] = "exact"
            continue
        if any(min((a ^ bits).bit_count(), (a ^ mirror).bit_count()) <= 6 for a in seen):
            rejects[n] = "near"
            continue
        key = r["creator_group"]
        groups[key] = groups.get(key, 0) + 1
        if groups[key] > 10:
            raise ValueError("Contributor limit")
        seen.append(bits)
        known.update([r["sha256"], r["source_sha256"]])
        urls.add(r["source"])
        rows.append(dict(r, dhash=f"{bits:016x}"))
    index.write_text(json.dumps(rows, indent=2))
    (ROOT / "duplicates.json").write_text(json.dumps(rejects, indent=2))
    print("Unique", len(rows), "duplicates", len(rejects), "groups", len(groups))
    return rows


def sheet(rows, start):
    # Sheets are local, not included in the benchmark or a release.
    from PIL import ImageDraw
    canvas = Image.new("RGB", (1000, 1000), "#101010")
    draw = ImageDraw.Draw(canvas)
    for i, row in enumerate(rows[start:start+100]):
        x, y = i%10*100, i//10*100
        with Image.open(POOL / f"{row['id']}.jpg") as im:
            im.thumbnail((98, 83))
            canvas.paste(im, (x+(100-im.width)//2, y))
        draw.text((x+4, y+83), str(start+i), fill="white")
    canvas.save(ROOT / f"sheet-{start}.jpg", quality=88)


def finalize(rows, clean=False):
    # Require exact hash allowlist after content inspection. No default approvals.
    chosen = set((ROOT / "reviewed.sha256").read_text().splitlines())
    if not chosen or not chosen <= {r["sha256"] for r in rows}:
        raise ValueError("Unknown or empty review selection")
    accepted = [r for r in rows if r["sha256"] in chosen]
    accepted.sort(key=lambda r:r["id"])
    (ROOT / "manifest.json").write_text(json.dumps(accepted, indent=2))
    if clean:
        keep = {str(r["id"]) for r in accepted}
        for file in POOL.iterdir():
            if file.stem.isnumeric() and file.stem not in keep and file.suffix in (".jpg", ".json"):
                file.unlink()
        for file in ROOT.glob("sheet-*.jpg"):
            file.unlink()
    print("Accepted", len(accepted), "groups", len({r["creator_group"] for r in accepted}))


SNAPSHOT = Path(__file__).with_name("reference.json")


def freeze():
    data = json.loads((ROOT / "manifest.json").read_text())
    queries = sorted({r["query"] for r in data})
    columns = ["id", "observation", "creator_group", "taxon", "taxon_id",
               "source_sha256", "sha256", "checked", "query"]
    values = [[r[k] for k in columns[:-1]] + [queries.index(r["query"])] for r in data]
    snapshot = dict(license="cc0", license_url=LICENSE, queries=queries,
                    columns=columns, rows=values)
    SNAPSHOT.write_text(json.dumps(snapshot, separators=(",", ":")) + "\n")


def replay():
    ref = json.loads(SNAPSHOT.read_text())
    if ref["license"] != "cc0" or ref["license_url"] != LICENSE:
        raise ValueError("Unsupported license")
    rows = [dict(zip(ref["columns"], values, strict=True)) for values in ref["rows"]]
    for r in rows:
        n = int(r["id"])
        r.update(license="cc0", license_url=LICENSE, query=ref["queries"][r["query"]],
                 source=f"https://www.inaturalist.org/photos/{n}", url=f"{S3}{n}/medium.jpg")
    with cf.ThreadPoolExecutor(8) as worker:
        for r, ok in zip(rows, worker.map(fetch, rows, buffersize=16), strict=True):
            if not ok:
                raise ValueError(f"Unavailable image {r['id']}. Resume later with replay.")
            path = POOL / f"{r['id']}.jpg"
            saved = json.loads(path.with_suffix(".json").read_text())
            if digest(path) != r["sha256"] or any(saved[k] != r[k] for k in r):
                raise ValueError(f"Changed pixels or metadata for {r['id']}")
    (ROOT / "reviewed.sha256").write_text("".join(r["sha256"]+"\n" for r in rows))
    finalize(audit())


if __name__ == "__main__":
    import argparse
    parser = argparse.ArgumentParser()
    parser.add_argument("command", choices=["download", "supplement", "review", "finalize", "freeze", "replay"])
    parser.add_argument("--start", type=int, default=0)
    parser.add_argument("--clean", action="store_true",
                        help="Remove excluded candidates and preview sheets after finalization.")
    args = parser.parse_args()
    if args.command in ("download", "supplement"):
        download(args.command == "supplement")
    elif args.command == "review":
        entries = audit()
        for position in range(args.start, len(entries), 100):
            sheet(entries, position)
    elif args.command == "freeze":
        freeze()
    elif args.command == "replay":
        replay()
    else:
        finalize(audit(), args.clean)
