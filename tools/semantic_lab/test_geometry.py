import unittest
import numpy as np
from fcdb_eval import fit
from train_rgb_ranker import candidates,geometry,regions
class ResearchGeometry(unittest.TestCase):
    def test_proposals(self):
        for k in (.3,.5,1,1.5,3):
            b=candidates(k)
            self.assertTrue(np.all(b>=0) and np.all(b<=1))
            self.assertTrue(np.allclose((b[:,2]-b[:,0])/(b[:,3]-b[:,1]),k))
            self.assertEqual(geometry(b).shape[1],17)
    def test_fitting(self):
        for k in (.3,.5,1,1.5,3):
            for b in ([0,0,1,1],[.5,.7,.9,.96],[.03,.04,.23,.3]):
                x,y,r,s=fit(np.array(b),k)
                self.assertTrue(0<=x<r<=1 and 0<=y<s<=1)
                self.assertAlmostEqual((r-x)/(s-y),k)
    def test_pooling_constant(self):
        b=candidates(1)
        f=np.ones((28,28,3),float)*2
        v=regions(f,b)
        self.assertTrue(np.isfinite(v).all())
        self.assertEqual(v.shape,(len(b),18))
if __name__=='__main__':unittest.main()
