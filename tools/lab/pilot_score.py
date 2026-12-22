"""2.0 preference pilot. Retain KEEP comparisons including identical renderings."""
from collections import defaultdict, Counter
from pathlib import Path
import sys
import json
import csv
import numpy as np
from score import score


def aggregate(key, votes, categories):
    # Use existing Lab validation for duplicate raters, geometry and side order.
    list(score(key, votes))
    groups = defaultdict(lambda: defaultdict(Counter))
    for trial in key['trials'].values():
        scene = trial['scene_id']
        for group in ['all',categories[scene]]:
            groups[trial['methods'][0],group][scene]
    for row in votes:
        spec = key['trials'][row['trial']]
        baseline = spec['methods'][0]
        scene = spec['scene_id']
        pref = row['preference']
        if pref in ('i','j'):
            pref = 'win' if (pref == 'i') == row['swapped'] else 'loss'
        for group in ['all',categories[scene]]:
            groups[baseline,group][scene][pref] += 1
    for (baseline, group), bucket in sorted(groups.items()):
        counts = sum(bucket.values(),Counter())
        completed = [c['win']+c['loss']+c['tie'] for c in bucket.values()]
        vals = [(c['win']+.5*c['tie'])/n for n,c in zip(completed,bucket.values()) if n]
        lo = hi = None
        if len(vals)>=2:
            bootstrap = np.random.default_rng(200).choice(vals,size=(10000,len(vals)))
            lo,hi = np.percentile(bootstrap.mean(axis=1),[2.5,97.5])
        yield dict(baseline=baseline,group=group,scenes=len(bucket),min_ratings=min(completed),
                   **{k:counts[k] for k in ('win','tie','loss','skip','bad')},
                   score=np.mean(vals) if vals else None,lower=lo,upper=hi,
                   coverage='complete' if min(completed)>=3 else 'pending')


if __name__=='__main__':
    folder=Path(sys.argv[1])
    key=json.loads((folder/'private-key.json').read_text())
    votes=[json.loads(line) for p in sys.argv[2:] for line in Path(p).read_text().splitlines() if line]
    with (folder/'pilot.csv').open() as stream:
        categories={int(r['scene']):r['category'] for r in csv.DictReader(stream)}
    rows=list(aggregate(key,votes,categories))
    writer=csv.DictWriter(sys.stdout,fieldnames=list(rows[0]))
    writer.writeheader()
    writer.writerows(rows)
