#!/usr/bin/env python3
"""Compare frozen orbital templates with train-only celerite2 kernel; not FAP."""
import argparse
import csv
import hashlib
from pathlib import Path
from urllib.parse import urlencode
from urllib.request import urlopen
import numpy as np
from astropy.io import fits
import celerite2
from celerite2 import GaussianProcess, terms

HERE=Path(__file__).resolve().parent
TICS={100100827,377064495,309658221,53847727}
PHASES=(0.,.125,.25,.5,.75)


def get(root,row):
    path=root/row['file']
    if not path.exists():
        url='https://mast.stsci.edu/api/v0.1/Download/file?'+urlencode({'uri':'mast:TESS/product/'+row['file']})
        body=urlopen(url,timeout=60).read(10*1024*1024+1)
        if hashlib.sha256(body).hexdigest()!=row['sha256']:
            raise ValueError('Unverified FITS from MAST')
        path.write_bytes(body)
    raw=path.read_bytes()
    if hashlib.sha256(raw).hexdigest()!=row['sha256']:
        raise ValueError('Unverified FITS')
    with fits.open(path,checksum=False) as ff:
        if ff[0].header['TICID']!=int(row['tic']) or ff[0].header['SECTOR']!=int(row['sector']):
            raise ValueError('Wrong target or sector')
        h=ff[1].header
        if (h['TIMESYS'],h['BJDREFI'],h['BJDREFF'],h['TIMEUNIT'])!=('TDB',2457000,0.,'d') or abs(h['TIMEDEL']*86400-120)>1:
            raise ValueError('Wrong time system or cadence')
        for hdu in ff:
            a=hdu.fileinfo()
            begin,end=a['hdrLoc'],a['datLoc']+a['datSpan']
            if not (0<=begin<end<=len(raw) and (end-begin)%2880==0 and 'CHECKSUM' in hdu.header):
                raise ValueError('Invalid FITS HDU')
            check=int(np.frombuffer(raw,dtype='>u4',offset=begin,count=(end-begin)//4).sum(dtype=np.uint64))
            while check>>32:
                check=(check&0xffffffff)+(check>>32)
            if check!=0xffffffff:
                raise ValueError('Invalid FITS byte checksum')
        t,f,e,q=[np.array(ff[1].data[k],dtype=np.float64) for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY')]
    good=(q==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(e)&(f>0)&(e>0)
    t,f,e=t[good],f[good],e[good]
    return t,f,e


def profile(t,p,ep,d,phase):
    sample=t[:,None]+((np.arange(16)+.5)/16-.5)*(120/86400)
    off=(sample-ep-phase*p+p/2)%p-p/2
    return np.clip((d/2-abs(off))/(.15*d),0.,1.).mean(axis=1)


def keep_out(t,templates,phases):
    select=np.ones(t.size,dtype=bool)
    for p,ep,d in templates:
        for ph in phases:
            off=(t-ep-ph*p+p/2)%p-p/2
            select &= abs(off)>(.75*d+120/86400)
    return select


def normalize(t,f,e,mask):
    if np.sum(mask)<100:
        raise ValueError('Insufficient frozen out-of-event rows')
    m=np.median(f[mask])
    return t,(f/m-1.)*1e6,(e/m)*1e6


class Covariance:
    def __init__(self,t,e,theta):
        a,r,j=theta
        self.v=e**2+j*j
        self.gp=None
        if a>0.:
            self.gp=GaussianProcess(terms.SHOTerm(sigma=a,rho=r,Q=2**-.5))
            self.gp.compute(t-t[0],diag=self.v)
    def inverse(self,x):
        if self.gp is not None:
            return self.gp.apply_inverse(x)
        return x/self.v if x.ndim==1 else x/self.v[:,None]
    def loglike(self,r):
        if self.gp is not None:
            return self.gp.log_likelihood(r)
        return -.5*np.sum(r*r/self.v+np.log(2*np.pi*self.v))
    def whiten(self,y):
        if self.gp is None:
            return y/np.sqrt(self.v)
        # C=L diag(D) Lᵀ. Use the official driver solve, no covariance inverse as whitening proxy.
        v=y[:,None].copy()
        from celerite2 import driver
        driver.solve_lower(self.gp._t,self.gp._c,self.gp._U,self.gp._W,v,v)
        return v[:,0]/np.sqrt(self.gp._d)


def design(t):
    return np.column_stack((np.ones(t.size),(t-t.mean())/(t.max()-t.min())))


def residual(c,x,y):
    # Joint linear nuisance level and slope; no candidate geometry fit.
    return y-x@np.linalg.solve(x.T@c.inverse(x),x.T@c.inverse(y))


def score(data,theta):
    t,y,e=data
    g=Covariance(t,e,theta)
    z=residual(g,design(t),y)
    return g.loglike(z)


def choose(sets):
    # Dimensions: ppm, days, ppm. Separate discovery sectors' GP realizations, shared hyperparameters.
    white=[(0.,.02,j) for j in (0.,100.,400.,1000.)]
    sho=[(a,r,j) for a in (100.,400.,1000.,3000.) for r in (.005,.02,.08,.32) for j in (0.,100.,400.,1000.)]
    return [max(group,key=lambda th:sum(score(data,th) for data in sets)) for group in (white,sho)]


def acf(t,z):
    # Compare only genuinely adjacent, native 120-second sample pairs.
    same=np.isclose(np.diff(t),120/86400,atol=.2/86400,rtol=0.)
    return float(np.corrcoef(z[:-1][same],z[1:][same])[0,1])


def shadow(data,theta,orbits):
    t,y,e=data
    g=Covariance(t,e,theta)
    x=design(t)
    z=residual(g,x,y)
    pp=[-profile(t,*q,ph) for q in orbits for ph in PHASES]
    # Profile both signal and data against identical covariant nuisance design.
    uu=[residual(g,x,pr) for pr in pp]
    h=np.array([pr@g.inverse(pr) for pr in uu])
    n=np.array([pr@g.inverse(z) for pr in uu])
    if not np.all(h>0):
        raise ValueError('No support at one frozen phase')
    print('depth_ppm='+','.join(f'{v:.5f}' for v in n/h),
          'conditional_sd_ppm='+','.join(f'{v:.5f}' for v in h**-.5))
    # Paired known-template linearity only; does not establish detection sensitivity.
    z2=residual(g,x,y+75.*pp[0])
    diff=uu[0]@g.inverse(z2-z)/h[0]
    if abs(diff-75.)>1e-8:
        raise ValueError('Matched filter linearity control failed')
    print(f'paired_75ppm_synthetic_recovery={diff:.5f}')


def verify():
    t=np.array([0.,.001,.005,.0064,.021,.0226,.1,.102,.107,.301,.305,.311])
    y=300*np.sin(np.arange(t.size)*1.13)
    e=np.linspace(50,150,t.size)
    g=Covariance(t,e,(400.,.08,100.))
    C=g.gp.kernel.get_value(t[:,None]-t[None,:])+np.diag(g.v)
    dense=np.linalg.solve(C,y)
    check=np.linalg.solve(np.linalg.cholesky(C),y)
    np.testing.assert_allclose(g.inverse(y),dense,rtol=1e-11,atol=1e-13)
    np.testing.assert_allclose(g.whiten(y),check,rtol=1e-11,atol=1e-13)
    print('DENSE_INVERSE_WHITENING_PASS')


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('data',type=Path)
    p=parser.parse_args()
    p.data.mkdir(parents=True,exist_ok=True)
    if celerite2.__version__!='0.3.2':
        raise ValueError('Use the pinned celerite2 release')
    verify()
    files={(int(r['tic']),r['role']):r for r in csv.DictReader(open(HERE/'kotlin-coherent-control-products.tsv'),delimiter='\t')}
    for r in csv.DictReader(open(HERE/'kotlin-coherent-control-results.tsv'),delimiter='\t'):
        tic=int(r['TIC'])
        if tic not in TICS or r['discovery_arm']!='RAW_PDCSAP':
            continue
        orbits=[tuple(float(r[f'{mode}_{key}']) for key in ('period_days','epoch_BTJD','duration_days')) for mode in ('seed','shadow')]
        sets=[]
        for role in ('DISCOVERY_1','DISCOVERY_2'):
            t,y,e=get(p.data,files[tic,role])
            m=keep_out(t,orbits,(0.,))
            sets.append(normalize(t[m],y[m],e[m],np.ones(np.sum(m),dtype=bool)))
        white,sho=choose(sets)
        t,y,e=get(p.data,files[tic,'HOLDOUT'])
        m=keep_out(t,orbits,PHASES)
        b=normalize(t,y,e,m)
        oot=tuple(x[m] for x in b)
        print(f'TIC={tic} discovery_oot={[len(x[0]) for x in sets]} holdout_oot={np.sum(m)} holdout_all={len(t)}')
        for name,no in (('white',white),('sho',sho)):
            c=Covariance(oot[0],oot[2],no)
            z=residual(c,design(oot[0]),oot[1])
            zw=c.whiten(z)
            print(f'{name} kernel={no} training_loglike={sum(score(x,no) for x in sets):.5f} '
                  f'holdout_loglike={score(oot,no):.5f} adjacent_acf={acf(oot[0],zw):.6f} '
                  f'innovation_rms={np.sqrt(np.mean(zw*zw)):.6f}')
            shadow(b,no,orbits)


if __name__=='__main__':
    main()
