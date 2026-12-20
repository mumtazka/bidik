"""Score benchmark exports with the matching offline key, never consume training labels."""
import csv
import json
from collections import Counter, defaultdict
from pathlib import Path
import sys

import numpy as np


def score(key, votes):
    seen = set()
    methods = defaultdict(lambda: defaultdict(Counter))
    for row in votes:
        trial = row['trial']
        spec = key['trials'][trial]
        ident = (trial, row['rater'])
        pref = row['preference']
        if (not row['rater'] or ident in seen or row['mode'] != 'benchmark'
                or row['split'] not in ('test', 'extra') or spec['split'] != row['split']
                or spec['scene_id'] != row['scene_id'] or row['version'] != key['version']
                or row['source'] != 'Bidik Preference Lab' or type(row['swapped']) is not bool
                or pref not in ('i','j','bad','skip','tie')):
            raise ValueError(f'Duplicate or invalid vote for trial {trial}')
        seen.add(ident)
        rects = [row['crop_i'], row['crop_j']]
        if row['swapped']:
            rects.reverse()
        if rects != spec['rects']:
            raise ValueError('Unexpected crop geometry')
        method, challenger = spec['methods']
        if challenger != 'G':
            raise ValueError('Unexpected comparison')
        if rects[0] == rects[1]:
            # Identical renderings test side bias, not actual preference.
            controls = methods[method][row['scene_id']]
            controls['controls'] += 1
            controls['control_side_picks'] += int(pref in ('i', 'j'))
            continue
        if pref in ('i', 'j'):
            pref = 'win' if (pref == 'i') == row['swapped'] else 'loss'
        methods[method][row['scene_id']][pref] += 1
    if not seen:
        raise ValueError('Empty export')
    for method, scenes in sorted(methods.items()):
        total = sum(scenes.values(), Counter())
        n = total['win'] + total['loss']
        valid = n + total['tie'] + total['bad']
        rates = dict(decisive_win=None, decisive_loss=None, tie_rate=None, bad_rate=None,
                     ci95_lo=None, ci95_hi=None)
        if valid:
            rates.update(tie_rate=total['tie']/valid, bad_rate=total['bad']/valid)
        if n:
            rates.update(decisive_win=total['win']/n, decisive_loss=total['loss']/n)
            counts = np.array([[c['win'], c['win']+c['loss']] for c in scenes.values()])
            if (counts[:, 1] > 0).sum() >= 2:
                idx = np.random.default_rng(120).integers(len(counts), size=(10000, len(counts)))
                wins, decisions = counts[idx].sum(axis=1).T
                mask = decisions > 0
                lo, hi = np.percentile(wins[mask]/decisions[mask], [2.5,97.5])
                rates.update(ci95_lo=lo, ci95_hi=hi)
        yield dict(challenger='G', baseline=method, scenes=len(scenes), decisive=n,
                   **{k: total[k] for k in ('win','loss','tie','bad','skip','controls','control_side_picks')}, **rates)


if __name__ == '__main__':
    key = json.loads(Path(sys.argv[1]).read_text())
    votes = (json.loads(line) for path in sys.argv[2:] for line in Path(path).read_text().splitlines() if line)
    rows = list(score(key, votes))
    writer = csv.DictWriter(sys.stdout, fieldnames=list(rows[0]))
    writer.writeheader()
    writer.writerows(rows)
