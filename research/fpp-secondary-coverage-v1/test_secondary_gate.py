"""Offline synthetic regression of exact two original EB likelihood functions.
Forward models are deterministic synthetic doubles, not astronomical inputs.
"""
import ast
import copy
import hashlib
import pathlib
import sys
import types
import unittest

import numpy as np
from secondary_gate import Coverage, NAMES, ORIGINAL_LIKELIHOODS_SHA256, extracted_likelihoods, make_gate

PRIMARY = "a"*64
SECONDARY = "b"*64
sigma = .001
time = np.array([-.05,0,.05])
flux = np.array([1.,.99,1.])
model = np.array([1.,.992,1.])
depths = np.array([[.001],[.002],[.0015],[np.nan]])
model_batch = np.vstack([model]*len(depths))

def original_functions(raw, namespace):
    if hashlib.sha256(raw).hexdigest() != ORIGINAL_LIKELIHOODS_SHA256:
        raise ValueError("ORIGINAL_SOURCE")
    s=raw.decode("utf-8")
    env=dict(namespace)
    for n in ast.parse(s).body:
        if isinstance(n,ast.FunctionDef) and n.name in NAMES:
            exec(compile(ast.parse(ast.get_source_segment(s,n)),
                         "<exact_upstream_synthetic_test>","exec"),env)
    return tuple(env[n] for n in NAMES)

def fixture(raw, depth=float(.002)):
    calls={"serial":0,"parallel":0}
    def sim(*args,**kwargs):
        calls["serial"]+=1
        return model.copy(),depth
    def simp(*args,**kwargs):
        calls["parallel"]+=1
        return model_batch.copy(),depths.copy()
    ns={"np":np,"simulate_EB_transit":sim,"simulate_EB_transit_p":simp}
    a=(time,flux,sigma,1.,.1,2.,89.,3.,1.,.1,.2,0.,0.)
    ar=np.ones(len(depths))
    b=(time,flux,sigma,ar,ar,2.,ar,ar,ar,ar,ar,ar,ar,ar)
    return ns,calls,a,b

class Test(unittest.TestCase):
    def setUp(self):
        self.raw=RAW
    def test_reference_exact_serial_and_vector(self):
        ns,calls,a,b=fixture(self.raw)
        original=original_functions(self.raw,ns)
        new=extracted_likelihoods(self.raw,ns,Coverage("LEGACY_REFERENCE",PRIMARY))
        self.assertEqual(original[0](*a),new[0](*a))
        np.testing.assert_array_equal(original[1](*b),new[1](*b))
    def test_unobserved_neutral_only_for_finite_model(self):
        ns,calls,a,b=fixture(self.raw)
        original=original_functions(self.raw,ns)
        new=extracted_likelihoods(self.raw,ns,Coverage("UNOBSERVED_SECONDARY_INPUT",PRIMARY))
        self.assertTrue(np.isinf(original[0](*a)))
        reference=0.5*np.sum((flux-model)**2/sigma**2)
        self.assertEqual(new[0](*a),reference)
        self.assertEqual(calls["serial"],2)  # one primary model per likelihood
        old=original[1](*b); result=new[1](*b)
        np.testing.assert_array_equal(np.isfinite(old),[True,False,False,False])
        np.testing.assert_array_equal(np.isfinite(result),[True,True,True,False])
        np.testing.assert_array_equal(result[:3],np.full(3,reference))
        self.assertEqual(calls["parallel"],2)
    def test_measured_qualified_gate_never_relaxed(self):
        scope=Coverage("MEASURED_NONDETECTION",PRIMARY,SECONDARY,True,True,.0015)
        ns,_,a,b=fixture(self.raw)
        original=original_functions(self.raw,ns)
        new=extracted_likelihoods(self.raw,ns,scope)
        self.assertEqual(original[0](*a),new[0](*a))
        np.testing.assert_array_equal(original[1](*b),new[1](*b))
        weaker=Coverage("MEASURED_NONDETECTION",PRIMARY,SECONDARY,True,True,.0016)
        with self.assertRaisesRegex(ValueError,"MEASURED_LIMIT"):
            make_gate(weaker,np)(.0016,sigma)
    def test_mixed_unknown_and_coverage_incomplete_fail_closed(self):
        bad=[Coverage("UNKNOWN",PRIMARY),
             Coverage("PARTIAL",PRIMARY),
             Coverage("UNOBSERVED_SECONDARY_INPUT",PRIMARY,SECONDARY),
             Coverage("MEASURED_NONDETECTION",PRIMARY,PRIMARY,True,True,.001),
             Coverage("MEASURED_NONDETECTION",PRIMARY,SECONDARY,False,True,.001),
             Coverage("MEASURED_NONDETECTION",PRIMARY,SECONDARY,True,False,.001),
             Coverage("MEASURED_NONDETECTION",PRIMARY,SECONDARY,True,True,float("nan"))]
        for s in bad:
            with self.subTest(state=s.state):
                with self.assertRaises(ValueError):
                    make_gate(s,np)
    def test_source_hash_guard(self):
        ns,_,_,_=fixture(self.raw)
        with self.assertRaisesRegex(ValueError,"ORIGINAL_LIKELIHOODS_SHA"):
            extracted_likelihoods(self.raw+b"\n",ns,Coverage("UNOBSERVED_SECONDARY_INPUT",PRIMARY))
    def test_secondary_absence_not_zero_depth(self):
        gate=make_gate(Coverage("UNOBSERVED_SECONDARY_INPUT",PRIMARY),np)
        np.testing.assert_array_equal(gate(np.array([.0,.003,1,np.nan,np.inf]),sigma),
                                      [True,True,True,False,False])
        with self.assertRaisesRegex(ValueError,"PRIMARY_SIGMA"):
            gate(.003,0)

if __name__=="__main__":
    RAW=pathlib.Path(sys.argv.pop(1)).read_bytes()
    unittest.main()
