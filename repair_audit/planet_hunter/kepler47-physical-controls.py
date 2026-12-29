#!/usr/bin/env python3
"""Independent analytic orbit and mutated FITS provenance controls."""
import importlib.util
import sys
import tempfile
from pathlib import Path
import numpy as np


def load(filename):
    spec=importlib.util.spec_from_file_location(filename,Path(__file__).with_name(filename+'.py'))
    module=importlib.util.module_from_spec(spec)
    sys.modules[spec.name]=module
    spec.loader.exec_module(module)
    return module


dynamics=load('kepler47-physical-replay')
fits=load('kepler47-physical-fits-audit')
# Analytic two-body circular planar state and energy; controls the orientation
# and time convention separately from the real-system result (not astronomy data).
test_orbit=dynamics.Orbit(49.,0.,0.,90.,0.,1070.,1070.)
mu=dynamics.GMA
a=(mu*(49/(2*np.pi))**2)**(1/3)
r,v=test_orbit.state(1070.,mu)
assert np.allclose(r,[0,0,a],atol=1e-14)
assert np.allclose(v,[-a*2*np.pi/49,0,0],atol=1e-14)
r,v=test_orbit.state(1070.+49/4,mu)
assert np.allclose(r,[-a,0,0],atol=1e-14)
assert abs(v@v/2-mu/np.linalg.norm(r)+mu/2/a)<1e-14
predictions=[x for x in dynamics.predict('b',test_orbit,mass_ratio=0.) if x['overlaps']]
expected=np.arange(1070.+49,1450.,49.)
assert np.max(np.abs(np.array([x['t'] for x in predictions])-expected))<1e-6
with tempfile.TemporaryDirectory() as d:
    p=Path(d)/'invalid.fits'
    p.write_bytes(b'wrong FITS')
    try:
        fits.read(p,'2012179063303',13)
    except ValueError as e:
        assert 'wrong official FITS pin' in str(e)
    else:
        raise AssertionError('mutated FITS accepted')
print('CBP_CONTROLS_PASS analytic circular state, two-body limit and FITS mismatched pin')
