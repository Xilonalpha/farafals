"""Controlled checks on the exact coordinate adapter; no astronomy."""
import math
import pathlib
import sys
import types
import unittest
import numpy as np
from scipy.stats import powerlaw
import deb_transform as d

class UnitMap(unittest.TestCase):
    def test_domain_and_companion_discrete_support(self):
        u=(np.arange(352,dtype=float)+0.5)/352
        np.testing.assert_array_equal(d.companion_index_from_uniform(u,353),np.arange(352))
        self.assertEqual(d.companion_index_from_uniform([0.,np.nextafter(1.,0.)],353).tolist(),[0,351])
        for bad in (np.ones((2,5)),np.zeros((2,4)),np.full((2,5),np.nan)):
            with self.assertRaisesRegex(ValueError,"^INVALID_UNIT_DOMAIN$"):d.validate_unit(bad)
        with self.assertRaisesRegex(ValueError,"^COMPANION_SUPPORT$"):d.companion_index_from_uniform([0.5],1)

    def test_fixed_binary_eccentricity_original_inverse_law(self):
        u=np.linspace(0,0.999,1000)
        np.testing.assert_array_equal(d.eccentricity_from_uniform(u,3.44),u**5)
        np.testing.assert_array_equal(d.eccentricity_from_uniform(u,12.0),u**(1.0/0.6))

    def test_replay_hidden_uniform_and_discrete_rng(self):
        state=np.random.get_state()
        try:
            np.random.seed(70413);initial=np.random.get_state()
            n=4096
            inc=np.random.rand(n);q=np.random.rand(n);dummy=np.random.rand(n)
            e=powerlaw.rvs(0.2,size=n);w=np.random.rand(n)
            j=np.random.randint(0,352,n);end=np.random.get_state()
            u,j2,end2,dummy_n=d.replay_actual_draws(initial,n,353)
            np.testing.assert_array_equal(u[:,0],inc)
            np.testing.assert_array_equal(u[:,1],q)
            np.testing.assert_array_equal(d.eccentricity_from_uniform(u[:,2],3.44),e)
            np.testing.assert_array_equal(u[:,3],w)
            np.testing.assert_array_equal(j2,j)
            self.assertEqual(dummy_n,len(dummy))
            self.assertTrue(d.state_equal(end,end2))
            self.assertTrue(d.state_equal(end,np.random.get_state()))
        finally:np.random.set_state(state)

    def test_singleton_padding_preserves_point_does_not_create_weight(self):
        count=[]
        def likelihood(*a,**kw):
            count.append(len(a[3]))
            self.assertEqual(len(a[3]),2)
            self.assertTrue(all(v[0]==v[1] for v in a[3:]))
            self.assertEqual(kw["companion_fluxratio"][0],kw["companion_fluxratio"][1])
            return np.array([3.2,3.2])
        args=(np.zeros(2),np.ones(2),0.01,*[np.ones(1) for _ in range(10)])
        f=d.singleton_safe_likelihood(likelihood)
        np.testing.assert_array_equal(f(*args,companion_fluxratio=np.ones(1)),[3.2])
        self.assertEqual(count,[2])
        bad=d.singleton_safe_likelihood(lambda *a,**kw:np.array([3.,4.]))
        with self.assertRaisesRegex(ValueError,"^SINGLETON_MODEL_PARITY$"):
            bad(*args,companion_fluxratio=np.ones(1))

    def test_exact_pinned_source_extraction(self):
        import importlib.metadata
        package=pathlib.Path(importlib.metadata.distribution("triceratops").locate_file("triceratops"))
        code=d.extracted_code(package/"marginal_likelihoods.py")
        self.assertIsInstance(code,types.CodeType)

if __name__=="__main__":
    unittest.main()
