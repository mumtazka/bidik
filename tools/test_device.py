import unittest
from device import summary,percentiles
from overlay_error import errors
class Device(unittest.TestCase):
    def test_perf(self):
        row=summary('track_us=2500 time=100 valid=false\ntrack_us=5130 time=150 valid=true recovering=true\nscan_us=300 weights=128 jpeg=4000x3000',[100000000,133333333,200000000])
        self.assertEqual(row['estimated_missed_30hz'],1)
        self.assertEqual(row['recovered'],1)
        self.assertEqual(row['tracking_hz'],20)
        self.assertEqual(row['track_ms']['p95'],5.13)
        self.assertEqual(row['jpeg'],['4000x3000'])
        self.assertIsNone(summary('',[])['preview_fps'])
        self.assertEqual(summary('preview_ns=10 preview_ns=40000010',[])['preview_fps'],25)
    def test_signed_camera_clock(self):
        log = " 10.000 1 2 I BidikPerf: preview_ns=-190000\n 10.050 1 2 I BidikPerf: preview_ns=-140000"
        self.assertEqual(summary(log,[])['preview_fps'],20)
        self.assertEqual(summary(log.replace("preview_ns","analysis_ns"),[])['analysis_period_ms']['p50'],50)
    def test_overlay(self):
        a=[[0,0],[1,0],[1,1],[0,1]]
        self.assertEqual(errors([dict(chart=a,overlay=[[x+3,y+4] for x,y in a])])['median_px'],5)
if __name__=='__main__':unittest.main()
