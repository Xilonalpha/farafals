#!/usr/bin/env python3
"""Check physical finite-disk occultations against independent analytic controls."""
import numpy as np
from scipy.integrate import quad
from kepler47_import import load

m=load('kepler47-frozen-occultation')
p=.3
assert m.blocked(0,p,u=0)==p*p
assert m.blocked(1+p,p)==0.
for z in [.72,.85,.98,1.05,1.25]:
    # Closed circle intersection, normalized by area of the stellar disk.
    a,b=(z*z+1-p*p)/(2*z),(z*z+p*p-1)/(2*z*p)
    radical=np.sqrt((1+p-z)*(z+1-p)*(z-1+p)*(z+1+p))
    expected=(np.arccos(a)+p*p*np.arccos(b)-radical/2)/np.pi
    assert abs(m.blocked(z,p,u=0,order=128)-expected)<1e-7
# Edge-on constant speed test trajectory crosses a stellar limb in half an exposure.
def geom(t):
    return np.array([m.orbit.R_PRIMARY*(1+p+t/0.01),0.,1.]), None
dt=.01
reference=quad(lambda t:m.at(t,geom,p),-dt/2,dt/2,points=[0.],epsabs=1e-12)[0]/dt
assert abs(m.exposure(0.,dt,geom,p,128)-reference)<1e-7
assert m.at(0.,geom,p)==0. and reference>0.
rear=lambda t:(np.array([0.,0.,-1.]),None)
assert m.exposure(0.,dt,rear,p,32)==0.
print('CBP_OCCULTATION_CONTROLS_PASS uniform circle overlap, finite-exposure contact, foreground')
