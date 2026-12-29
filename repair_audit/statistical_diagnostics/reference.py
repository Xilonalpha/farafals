"""Generate independent controls: arbitrary-precision erfc and rational normal equations."""
from fractions import Fraction as F
import mpmath as mp
import sys

mp.mp.dps = 100
print("z\ttrials\tlog_single_tail\tunion_probability")
for z in [mp.mpf(i) / 8 for i in range(0, 313)] + [mp.mpf(i) for i in ("1.999999", "2.000001", "7.5", "39", "40")]:
    p = mp.erfc(z / mp.sqrt(2)) / 2
    for n in (1, 5000, 2147483647):
        total = -mp.expm1(n * mp.log1p(-p))
        print(f"{str(z)}\t{n}\t{mp.nstr(mp.log(p), 36)}\t{mp.nstr(total, 36)}")

x = (-2, 1, 6, 9)
y = (F(113,64), F(506,64), F(1123,64), F(1512,64))
s = (F(1,32), F(1,16), F(1,64), F(1,8))
w = [1 / a**2 for a in s]
w0, w1, w2 = (sum(wi * xi**k for wi,xi in zip(w,x)) for k in (0,1,2))
r0, r1 = (sum(wi * xi**k * yi for wi,xi,yi in zip(w,x,y)) for k in (0,1))
det = w0*w2 - w1*w1
t0, p = (w2*r0-w1*r1)/det, (w0*r1-w1*r0)/det
cov, v0, vp = -w1/det, w2/det, w0/det
chi = sum(((yi-t0-xi*p)/si)**2 for xi,yi,si in zip(x,y,s))
epoch = 19
print(dict(t0=float(t0+2459000), p=float(p), sigma0=float(v0)**.5, sigmaP=float(vp)**.5,
    cov=float(cov), chi=float(chi), uncertainty19=float(v0+epoch*epoch*vp+2*epoch*cov)**.5),file=sys.stderr)
