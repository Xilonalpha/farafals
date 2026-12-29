#!/usr/bin/env python3
"""Photometric stress test of frozen TOI-270 templates; not blind recovery."""
import argparse
import hashlib
import math
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import urlopen
from astropy.io import fits
import numpy as np
from mutual_occultation import exposure_average, self_test

# Günther et al. 2019 supplementary Fig. 4 marginal medians.
# epoch BTJD, period days, R_p/R_star, (R_star+R_p)/a, cos inclination.
ORBITS = (
    (1461.01464, 3.360080, .03000, .05880, .0240),
    (1463.08481, 5.660172, .05825, .03919, .0083),
    (1469.33834, 11.38014, .05142, .02530, .0054),
)
EXP = 120/86400
SHIFTS = (0., -.32, .32)

# First two later official native-120 SPOC products, chosen before opening flux.
PRODUCTS = {
    30: ("tess2020266004630-s0030-0000000259377017-0195-s_lc.fits",
         "375c0a8330a7514bdf42bbbaa367820f2c06322e709fe62e7901b92838b04c81"),
    32: ("tess2020324010417-s0032-0000000259377017-0200-s_lc.fits",
         "0ab4d8d4d56821bc3b041a4aead705798846d43e7776fd89297aa441a12cf177"),
}


def get_file(root, name, sha):
    p = root/name
    if not p.exists():
        url = 'https://mast.stsci.edu/api/v0.1/Download/file?'+urlencode({'uri':'mast:TESS/product/'+name})
        body = urlopen(url,timeout=60).read(10*1024*1024+1)
        if hashlib.sha256(body).hexdigest()!=sha:
            raise ValueError('Unverified public product')
        p.write_bytes(body)
    raw = p.read_bytes()
    if hashlib.sha256(raw).hexdigest()!=sha:
        raise ValueError('Unverified FITS')
    return p,raw


def load(root, sector, name, sha):
    p,raw = get_file(root,name,sha)
    with fits.open(p,checksum=False) as ff:
        if ff[0].header['TICID']!=259377017 or ff[0].header['SECTOR']!=sector:
            raise ValueError('Incorrect target or sector')
        h=ff[1].header
        if (h['TIMESYS'],h['BJDREFI'],h['BJDREFF'],h['TIMEUNIT'])!=('TDB',2457000,0.,'d'):
            raise ValueError('Incorrect time reference')
        if not math.isclose(ff[1].header["TIMEDEL"]*86400,120,abs_tol=1):
            raise ValueError('Incorrect cadence')
        for h in ff:
            x=h.fileinfo()
            begin,end=x['hdrLoc'],x['datLoc']+x['datSpan']
            if not (0 <= begin < end <= len(raw) and (end-begin)%2880 == 0 and 'CHECKSUM' in h.header):
                raise ValueError('Missing FITS checksum scope')
            val=int(np.frombuffer(raw,dtype='>u4',offset=begin,count=(end-begin)//4).sum(dtype=np.uint64))
            while val >> 32:
                val=(val & 0xffffffff)+(val >> 32)
            if val!=0xffffffff:
                raise ValueError('Bad FITS checksum')
        t,f,e,q=[np.array(ff[1].data[k],dtype=np.float64) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY')]
    good=(q==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(e)&(f>0)&(e>0)
    return t[good],f[good],e[good]


def wrapped(t, epoch, period):
    return (t-epoch+period/2)%period-period/2


def trajectory(o, shift=0.):
    epoch,p,r,k,c=o
    a=(1+r)/k
    def track(t):
        theta=2*np.pi*wrapped(t,epoch+shift,p)/p
        return (a*np.sin(theta),a*c*np.cos(theta),r) if abs(theta)<np.pi/2 else (a,0.,r)
    return track


def widths(o):
    _,p,_,k,c=o
    return p/(2*np.pi)*np.arcsin(np.sqrt((k*k-c*c)/(1-c*c))) + EXP/2


def assess(t,f,e,i,shift, reference=None):
    o=ORBITS[i]
    epoch,p,*_=o
    freeze=[trajectory(x,shift if i==j else 0.) for j,x in enumerate(ORBITS)]
    other=[q for j,q in enumerate(freeze) if j!=i]
    no_transit=np.ones(t.size,dtype=bool)
    for j,x in enumerate(ORBITS):
        shifts=(0.,shift) if j==i else (0.,)
        for s in shifts:
            no_transit &= abs(wrapped(t,x[0]+s,x[1]))>widths(x)
    start=math.ceil((t.min()-epoch-shift-.26)/p)
    end=math.floor((t.max()-epoch-shift+.26)/p)
    out=[]
    for cycle in range(start,end+1):
        center=epoch+shift+cycle*p
        x=t-center
        lh=no_transit & (x>=-.26) & (x<=-.12)
        rh=no_transit & (x>=.12) & (x<=.26)
        in_event=abs(x)<=widths(o)
        # Discard shifted events contaminated by the unshifted target.
        if shift:
            in_event &= abs(wrapped(t,o[0],o[1]))>widths(o)
        if min(np.sum(lh),np.sum(rh),np.sum(in_event))<8:
            continue
        tm=t[in_event]
        a,b=np.median(x[lh]),np.median(x[rh])
        fa,fb=np.median(f[lh]),np.median(f[rh])
        norm=fa+(tm-center-a)*(fb-fa)/(b-a)
        if not np.all(np.isfinite(norm) & (norm>0)):
            continue
        # A planet's marginal model already excludes mutual overlap, by construction.
        if reference is None:
            alone=np.array([exposure_average(q,EXP,other,nr=18,nt=8) for q in tm])
            full=np.array([exposure_average(q,EXP,freeze,nr=18,nt=8) for q in tm])
        else:
            alone,full=reference(tm,i,shift)
        y=f[in_event]/norm
        inv=(norm/e[in_event])**2
        delta=float(sum(inv*((y-(1-alone))**2-(y-(1-full))**2)))
        score=float(sum(inv*(full-alone)*((1-alone)-y)))
        info=float(sum(inv*(full-alone)**2))
        if info>0:
            concurrence=int(sum(alone>0))
            out.append((cycle,delta,score,info,len(tm),concurrence))
    return out


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('data',type=Path)
    p=parser.parse_args()
    p.data.mkdir(parents=True,exist_ok=True)
    self_test()
    for s,(name,sha) in PRODUCTS.items():
        t,f,e=load(p.data,s,name,sha)
        print(f'sector={s} native_rows={len(t)} BTJD={min(t):.6f}..{max(t):.6f}',flush=True)
        for i in range(len(ORBITS)):
            for shift in SHIFTS:
                result=assess(t,f,e,i,shift)
                if not result:
                    print(f'{s} {"bcd"[i]} shift={shift:+.2f} NO_COVERAGE',flush=True)
                    continue
                q=np.array(result)
                print(f'{s} {"bcd"[i]} shift={shift:+.2f} events={len(q)} rows={int(sum(q[:,4]))} '
                      f'simultaneous={int(sum(q[:,5]))} improve_events={sum(q[:,1]>0)} '
                      f'delta_wss={sum(q[:,1]):.4f} conditional_scale={sum(q[:,2])/sum(q[:,3]):.4f}',flush=True)

if __name__=='__main__':
    main()
