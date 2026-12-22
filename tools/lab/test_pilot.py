import unittest
import test_lab
from pilot_score import aggregate


class PilotTests(unittest.TestCase):
    def test_identical_ties_and_coverage(self):
        fixture = test_lab.LabTests()
        fixture.setUp()
        fixture.rects[1] = fixture.rects[0]
        votes = [dict(fixture.vote(i,'tie'),rater=str(j)) for i in range(6) for j in range(3)]
        categories = dict.fromkeys(range(6),'test')
        rows = list(aggregate(fixture.key,votes,categories))
        self.assertEqual(rows[0]['score'],.5)
        self.assertEqual(rows[0]['lower'],.5)
        self.assertEqual(rows[0]['coverage'],'complete')
        self.assertEqual(next(aggregate(fixture.key,votes[:-1],categories))['coverage'],'pending')
