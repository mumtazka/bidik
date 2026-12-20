import unittest

from score import score


class LabTests(unittest.TestCase):
    def setUp(self):
        self.rects = [[0,0,1,1],[0,0,.8,.8]]
        self.key = dict(version='test', trials={
            i: dict(scene_id=i, split='extra', rects=self.rects, methods=['E','G']) for i in range(6)})

    def vote(self, i, pref, swap=False):
        a, b = self.rects[::-1] if swap else self.rects
        return dict(scene_id=i, split='extra', trial=i, version='test', mode='benchmark',
                    rater='fixture', swapped=swap, crop_i=a, crop_j=b, preference=pref,
                    source='Bidik Preference Lab')

    def test_swap_and_counts(self):
        rows = [self.vote(i, p, i == 1) for i,p in enumerate(['j','i','i','tie','bad','skip'])]
        summary, = score(self.key, rows)
        self.assertEqual(summary['decisive_win'], 2/3)
        self.assertEqual(summary['tie_rate'], .2)
        self.assertEqual(summary['bad_rate'], .2)
        self.assertIsNotNone(summary['ci95_lo'])

    def test_rejections(self):
        vote = self.vote(0,'tie')
        for votes in [[vote,vote], [], [dict(vote, mode='training')], [dict(vote, version='other')],
                      [dict(vote, swapped=True)], [dict(vote, preference='fake')]]:
            with self.assertRaises(ValueError):
                list(score(self.key, votes))

    def test_identical_control(self):
        self.rects[1] = self.rects[0]
        summary, = score(self.key, [self.vote(1, 'j')])
        self.assertEqual(summary['control_side_picks'], 1)
        self.assertEqual(summary['decisive'], 0)

    def test_no_decision(self):
        summary, = score(self.key, [self.vote(1, 'tie')])
        self.assertIsNone(summary['decisive_win'])
        self.assertIsNone(summary['ci95_lo'])
