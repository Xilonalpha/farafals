from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

import numpy as np
from fap_inst_models import lookup, correction, fraction, jitter_fit
from fap_inst_replay import template
from fap_inst_inputs import target_meta

class InstrumentChecks(unittest.TestCase):
    def test_exact_cadence_join_no_gap_fill(self):
        j,g=lookup(np.array([1,2,3,7]),np.array([1,3,8]))
        self.assertEqual(list(g),[True,False,True,False])
        self.assertEqual(list(j[g]),[0,1])
        with self.assertRaises(ValueError):lookup(np.array([1]),np.array([1,1,2]))

    def test_target_list_detector_headers(self):
        with TemporaryDirectory() as td:
            p=Path(td)/"test.csv"
            p.write_text("TIC ID,Camera,CCD\n"+"".join(f"{i},2,3\n" for i in range(310)))
            self.assertEqual(target_meta(p)[42],(2,3))
            with p.open("a") as f:f.write("42,2,4\n")
            with self.assertRaises(ValueError):target_meta(p)

    def test_finiteduration_flux_integration(self):
        e=0.;p=2.;h=2.4
        a=fraction(np.array([0.,h/48,h/24,4.]),e,p,h)
        np.testing.assert_allclose(a,[1.,.5,0.,1.],atol=1e-12)

    def test_heldout_and_protection(self):
        t=np.linspace(0,20,6000);m=t<10
        q=fraction(t,0.3,2.1,3.)
        z=np.column_stack([np.sin(2*t), q])
        y=100+1.5*z[:,0]
        inj=y*(1-.02*q)
        a0,_,_=correction(y,z,m)
        a1,_,_=correction(inj,z,m)
        protected=m&(q==0)
        b0,_,_=correction(y,z,protected)
        b1,_,_=correction(inj,z,protected)
        ix=(q>.99)&~m
        rA=np.median((a0-a1)[ix])/np.median((y*.02*q)[ix])
        rB=np.median((b0-b1)[ix])/np.median((y*.02*q)[ix])
        self.assertLess(rA,.95)
        self.assertAlmostEqual(rB,1.,places=3)
        mutated=y.copy();mutated[~m]+=100
        x1,s1,_=correction(y,z,m);x2,s2,_=correction(mutated,z,m)
        np.testing.assert_array_equal(s1,s2)

    def test_orbital_correlation_bound(self):
        t=np.array([0,5.,10.])
        n,v,sd,w=template(t,5.,0.,3.,.03,.04)
        np.testing.assert_allclose(sd,[.04,.07,.10])
        _,_,s2,_=template(t,5.,0.,3.,.03,.04,0.)
        np.testing.assert_allclose(s2,np.sqrt(.04**2+(n*.03)**2))
        with self.assertRaises(ValueError):template(t,5.,0.,3.,.03,.04,1.)
        self.assertTrue(np.all(w))
        self.assertEqual(n.tolist(),[0,1,2])
if __name__=="__main__":unittest.main()
