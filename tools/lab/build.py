"""Build the offline lab and the seven-way frozen comparison from the project root."""
import base64
import csv
import hashlib
import io
import json
import resource
import sys
from html import escape
from itertools import combinations
from pathlib import Path
from time import perf_counter

import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageOps

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / 'rank'))
from prepare import iou, records, run

RANK = 'app/src/main/assets/rank8.json'
VISION = 'app/src/vision/assets/vision.json'
METHODS = dict(A='Asli', B='Tengah 80%', C='Legacy', D='Konteks 1.1',
               E='Rank8', F='Vision V2', G='Vision V2 + semantik')
ARGS = dict(C=[], D=['--improved'], E=['--network', RANK],
            F=['--vision', VISION], G=['--vision', VISION, '--protect'])
FULL = [0., 0., 1., 1.]


def digest(data):
    return hashlib.sha256(json.dumps(data, sort_keys=True).encode()).hexdigest()


def snapshot():
    frozen = json.loads((HERE / 'frozen.json').read_text())
    train, test = [], []
    for row in records(True):
        if row['split'] == 'train':
            train.append(row)
        if row['split'] in ('test', 'extra'):
            meta = frozen.pop(str(row['id']))
            if digest(row) != meta['annotation_hash']:
                raise ValueError(f"Frozen annotation changed for {row['id']}")
            test.append({**row, **meta})
    if frozen or len(test) != 24:
        raise ValueError('Frozen set mismatch')
    return train, test


def photo(row):
    return Image.open(f"models/cc0/{row['id']}.jpg").convert('RGB')


def crop(img, rect):
    return img.crop(tuple(np.rint(np.array(rect) * (img.size * 2)).astype(int)))


class Lab:
    def __init__(self, mode):
        self.mode = mode
        self.photos = {}
        self.pairs = []
        self.key = {}

    def pair(self, row, img, methods, rects):
        scene = row['id']
        trial = digest([scene, methods, rects])[:20]
        ids = []
        for rect in rects:
            uid = digest([scene, rect])[:20]
            ids.append(uid)
            if uid not in self.photos:
                buf = io.BytesIO()
                # Equal display dimensions even for near-identical crop ratios.
                shape = tuple(round(n * 560 / max(img.size)) for n in img.size)
                crop(img, rect).resize(shape, Image.Resampling.LANCZOS).save(buf, 'JPEG', quality=90)
                url = 'data:image/jpeg;base64,' + base64.b64encode(buf.getvalue()).decode()
                self.photos[uid] = dict(url=url, rect=rect)
        pair = dict(scene_id=scene, trial=trial, split=row['split'])
        self.key[trial] = dict(**pair, methods=methods, rects=rects)
        self.pairs.append(dict(**pair, photos=ids))

    def save(self, folder):
        folder.mkdir(parents=True, exist_ok=True)
        version = digest([self.mode, self.photos, self.key])[:20]
        data = dict(mode=self.mode, version=version, pairs=self.pairs, photos=self.photos)
        page = (HERE / 'lab.html').read_text().replace('__DATA__', json.dumps(data))
        (folder / 'index.html').write_text(page)
        print(self.mode, len(self.pairs), version)
        if self.mode == 'benchmark':
            (folder.parent / 'private-key.json').write_text(json.dumps(dict(version=version, trials=self.key)))


def training(train, out):
    lab = Lab('training')
    for row in train:
        img = photo(row)
        candidates = run(row, '--vision', VISION, '--candidates')['candidates']
        ranked = sorted(candidates, key=lambda p: -p['score'])
        # Choose a visually different competitor nearest the leading score.
        first = ranked[0]['rect']
        second = next(p['rect'] for p in ranked if iou(np.array(first), np.array(p['rect'])) < .80)
        lab.pair(row, img, ['lead', 'alternative'], [first, second])
    lab.save(out / 'training')


def retained(box, roi):
    roi = np.asarray(roi)
    span = np.minimum(box[2:], roi[2:]) - np.maximum(box[:2], roi[:2])
    return np.maximum(span, 0).prod() / np.prod(roi[2:] - roi[:2])


def evaluate(row, method):
    data = {}
    if method in ARGS:
        start = perf_counter()
        data = run(row, *ARGS[method], '--candidates')
        elapsed = (perf_counter() - start) * 1000
        if method in 'FG' and data['engine'] != 'vision-v2':
            raise ValueError('Rebuild frame-cli in release mode')
        rects = [p['rect'] for p in data['proposals']]
    else:
        elapsed = None
        rects = [FULL if method == 'A' else [.1, .1, .9, .9]]
    rect = rects[0] if rects else FULL
    box, target = np.array(rect), np.array(row['target'])
    retention = retained(box, row['subject'])
    face = [int(retained(box, r) < .999) for r in row['faces']]
    div = [1 - iou(np.array(a), np.array(b)) for a, b in combinations(rects, 2)]
    ndcg = None
    if method in 'DEFG' and data.get('candidates'):
        ranked = sorted(data['candidates'], key=lambda p: -p['score'])
        relevance = iou(np.array([p['rect'] for p in ranked]), target)
        discount = 1 / np.log2(2 + np.arange(min(5, len(relevance))))
        ndcg = (relevance[:5] @ discount) / (np.sort(relevance)[::-1][:5] @ discount)
    return dict(scene=row['id'], method=method, split=row['split'], cohort=row['cohort'],
                category=row['category'], iou=iou(box, target), retention=retention,
                area=np.prod(box[2:] - box[:2]), displacement=np.mean(np.abs(box-target)),
                cut=int(retention < .999), face_cut=np.mean(face) if face else None,
                unchanged=int(np.allclose(box, FULL)), diversity=np.mean(div) if div else None,
                count=len(rects), ndcg5=ndcg, compute_ms=data.get('compute_us', 0)/1000 if 'compute_us' in data else None,
                pipeline_ms=elapsed, status=data.get('status'), rect=rect,
                detected=json.dumps(data.get('faces')), source=row['foreign_landing_url'])


def csv_save(path, rows):
    with path.open('w', newline='') as stream:
        writer = csv.DictWriter(stream, fieldnames=list(rows[0]))
        writer.writeheader()
        writer.writerows(rows)


def summarize(rows, test):
    groups = {'all': rows}
    for row in rows:
        for name in ('split','cohort','category'):
            groups.setdefault(name + '/' + row[name], []).append(row)
    for scene in test:
        for tag in scene['tags']:
            groups.setdefault('tag/' + tag, []).extend(r for r in rows if r['scene'] == scene['id'])
    for label, group in groups.items():
        for method in METHODS:
            vals = [r for r in group if r['method'] == method]
            out = dict(group=label, method=method, n=len(vals))
            for metric in ('iou','retention','area','displacement','cut','face_cut','unchanged',
                           'diversity','count','ndcg5','compute_ms','pipeline_ms'):
                nums = [r[metric] for r in vals if r[metric] is not None]
                if metric in ('face_cut','diversity'):
                    out[metric+'_n'] = len(nums)
                if metric.endswith('_ms'):
                    out[metric+'_p95'] = np.percentile(nums, 95) if nums else None
                else:
                    out[metric] = np.mean(nums) if nums else None
            # Pair by scene, never by crop candidate.
            baseline = {r['scene']: r['iou'] for r in group if r['method'] == 'E'}
            delta = np.array([r['iou'] - baseline[r['scene']] for r in vals])
            out['iou_minus_rank8'] = delta.mean()
            lo = hi = None
            if len(delta) >= 2:
                sample = np.random.default_rng(120).choice(delta, (10000, len(delta)))
                lo, hi = np.percentile(sample.mean(axis=1), [2.5, 97.5])
            out.update(delta_ci95_lo=lo, delta_ci95_hi=hi)
            yield out


def report(out, test, rows, stats):
    html = ['''<!doctype html><html lang=id><meta charset=utf-8><meta name=viewport content="width=device-width,initial-scale=1">
<title>Bidik 1.2 · Evaluasi framing</title>
<style>body{background:#101414;color:#f6f7f3;margin:3%;font:16px system-ui}a,h2{color:#cefa86}
section{display:grid;grid-template-columns:repeat(auto-fit,minmax(175px,1fr));gap:8px}
section a{text-decoration:none}img{display:block;width:100%;height:180px;object-fit:contain;background:#080b0b;margin:7px 0}
p,small{color:#c4ceca}table{border-collapse:collapse}td,th{padding:9px;text-align:right;border-bottom:1px solid #37403d}div{overflow:auto}</style>
<h1>Bidik 1.2　 /　 24 foto uji</h1>
<p>Ketuk foto untuk memperbesar. Semua metode menerima foto yang sama tanpa kotak subjek.
IoU mengukur kesesuaian dengan acuan geometris. Penilaian manusia dan energi perangkat belum tersedia.</p>
<a href="summary.csv">Ringkasan per kategori</a> · <a href="scores.csv">Semua hasil</a> ·
<a href="test.jpg">Lembar test</a> · <a href="extra.jpg">Lembar extra</a>
<div><table><tr><th>Metode<th>IoU<th>Subjek<th>Area<th>Tetap<th>Objek terpotong<th>Wajah terpotong<th>Pergeseran<th>Diversitas''']
    for s in stats[:7]:
        html.append('<tr><td>' + METHODS[s['method']] + ''.join(
            '<td>' + ('—' if s[k] is None else f'{s[k]:.1%}') for k in
            ('iou','retention','area','unchanged','cut','face_cut','displacement','diversity')))
    html.append('</table></div><p>Risiko wajah dihitung pada tiga foto beranotasi awal. '
                'Diversitas hanya untuk hasil dengan beberapa usulan. Kelompok foto merupakan hipotesis anotator AI.</p>')
    font = ImageFont.truetype('DejaVuSans.ttf', 21)
    for split in ('test','extra'):
        sheet = Image.new('RGB', (2540, 120+12*292), '#101414')
        draw = ImageDraw.Draw(sheet)
        draw.text((22, 18), f'BIDIK   /   1.2.0      •      {split.upper()}      /      12 FOTO CC0', '#cefa86', font)
        for j, (m, title) in enumerate(METHODS.items()):
            draw.text((22+360*j, 68), m+'   '+title, '#eef5ef', font)
        for k, scene in enumerate(r for r in test if r['split'] == split):
            sid = scene['id']
            title = f"{sid}   /   {scene['category']}   /   {scene['cohort']}   ·   " + ', '.join(scene['tags'])
            html.append(f'<h2>{split} · {escape(title)}</h2><section>')
            y = 120+k*292
            draw.text((22, y), title, '#cefa86', font)
            img = photo(scene)
            for j, r in enumerate(t for t in rows if t['scene'] == sid):
                m = r['method']
                file = f'images/{sid}-{m}.jpg'
                image = crop(img, r['rect'])
                image.save(out / file, quality=95)
                tile = ImageOps.pad(image, (344, 202), color='#080b0b')
                sheet.paste(tile, (22+j*360, y+37))
                caption = f"Area {r['area']:.0%}  ·  Subjek {r['retention']:.0%}"
                draw.text((22+j*360, y+245), caption, '#c4ceca', font)
                html.append(f'<a href="{file}" target="_blank">{m}　{METHODS[m]}'
                            f'<img loading="lazy" src="{file}" alt="{m}"><small>{caption}</small></a>')
            html.append('</section>')
        sheet.save(out / (split+'.jpg'), quality=95)
    (out / 'index.html').write_text('\n'.join(html) + '</html>')


def benchmark(test, out):
    (out / 'images').mkdir(parents=True, exist_ok=True)
    lab = Lab('benchmark')
    rows = []
    for scene in test:
        img = photo(scene)
        sample = {m: evaluate(scene, m) for m in METHODS}
        rows.extend(sample.values())
        for m in 'ABCDEF':
            lab.pair(scene, img, [m, 'G'], [sample[m]['rect'], sample['G']['rect']])
    stats = list(summarize(rows, test))
    csv_save(out / 'scores.csv', rows)
    csv_save(out / 'summary.csv', stats)
    report(out, test, rows, stats)
    lab.save(out / 'blind')
    files = [Path(RANK), Path(VISION), Path(VISION).with_name('face.bin'), Path('target/release/frame-cli'), HERE/'frozen.json']
    meta = dict(cli_peak_rss_kib=resource.getrusage(resource.RUSAGE_CHILDREN).ru_maxrss,
                hashes={p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in files})
    (out / 'manifest.json').write_text(json.dumps(meta, indent=2))


if __name__ == '__main__':
    target = Path(sys.argv[1])
    train, test = snapshot()
    if '--training-only' not in sys.argv:
        benchmark(test, target)
    training(train, target)
