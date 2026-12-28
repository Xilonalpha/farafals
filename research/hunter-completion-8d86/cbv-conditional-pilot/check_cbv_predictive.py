#!/usr/bin/env python3
"""Research-only CBV conditional predictive diagnostic; no null law or FAP."""
import argparse
import ctypes as C
import hashlib
import json
import math
from pathlib import Path
import sys
import numpy as np
if not __debug__: raise RuntimeError("Assertions required")

HERE=Path(__file__).resolve().parent
PARENT=HERE.parent
sys.path.insert(0,str(PARENT))
from audit_ou_null_feasibility import trans
H=lambda b:hashlib.sha256(b).hexdigest()
PLAN='8e35e0b230406cd5bb3eeb11f517e81dc12900b00bb4621c6521cd3c95529a57'
SCOPE='b4092348463eda7ed3e6decb2d8ed407cbbaa90f386016d07448113860a70977'
TRAIN='56f605944003f10601e8114ebb7a20d5ac06eed8be996a26c567e077488940fe'
ORIGINAL={10:('9eb1387ea84ed9f0f1685a7ca2b09aac3a0fd2b9e9a12b5cccbe7c2fc1649449','tess2019085135100-s0010-2-2-0140-s_cbv.fits','384380d25820ce99de16d2c508d754416b335005d91171deb6bbfbfe3d233dae',2,2),11:('ab7a076a8b54e87df0713fd03d01e735bfec9a0725669e8a67d2aa16b9b2f2c8','tess2019112060037-s0011-2-1-0143-s_cbv.fits','0d6b9355715fb9a7ccd16d16f1e18aa2cb61d540375cb250af94ec2f138af976',2,1)}


def hdus(path,digest):
    b=path.read_bytes();assert H(b)==digest and len(b)%2880==0
    s=0;ans=[]
    while s<len(b):
        h={}
        for i in range(s,len(b),80):
            c=b[i:i+80].decode('ascii');k=c[:8].strip()
            if k=='END':o=(i+80+2879)//2880*2880;break
            if c[8:10]=='= ':h[k]=c[10:].split('/')[0].strip().strip("'").strip()
        else:raise ValueError('missing END')
        n=int(h['NAXIS']);size=(math.prod(int(h[f'NAXIS{j}']) for j in range(1,n+1))*abs(int(h['BITPIX']))//8 if n else 0)+int(h.get('PCOUNT','0'))
        end=o+(size+2879)//2880*2880;assert end<=len(b)
        q=int(np.frombuffer(b[s:end],dtype='>u4').sum(dtype=np.uint64))
        while q>>32:q=(q&0xffffffff)+(q>>32)
        checksum=(q==0xffffffff) if 'CHECKSUM' in h else None
        ans.append((h,o,size,checksum));s=end
    return b,ans


def table(b,h,o):
    assert h['XTENSION']=='BINTABLE' and h['PCOUNT']=='0' and not any(k.startswith(('TSCAL','TZERO')) for k in h)
    types={'D':'>f8','E':'>f4','J':'>i4','L':'S1'}
    d=np.dtype([(h['TTYPE'+str(i)],types[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)])
    assert d.itemsize==int(h['NAXIS1'])
    return np.frombuffer(b,dtype=d,offset=o,count=int(h['NAXIS2']))


def cf_checks(path):
    l=C.CDLL('libcfitsio.so.10');st=C.c_int();f=C.c_void_p();n=C.c_int()
    l.ffopen(C.byref(f),str(path).encode(),0,C.byref(st));l.ffthdu(f,C.byref(n),C.byref(st));assert st.value==0
    ans=[]
    try:
        for i in range(1,n.value+1):
            typ=C.c_int();d=C.c_int();h=C.c_int()
            l.ffmahd(f,i,C.byref(typ),C.byref(st));l.ffvcks(f,C.byref(d),C.byref(h),C.byref(st));assert st.value==0
            ans.append([d.value,h.value])
    finally:l.ffclos(f,C.byref(st))
    assert st.value==0
    return ans


def load(sector,root,training):
    lcsha,cbname,cbsha,cam,ccd=ORIGINAL[sector]
    path=root/'fits'/(lcsha+'.fits');cbp=HERE/cbname
    b,hl=hdus(path,lcsha);v,cv=hdus(cbp,cbsha)
    q=hl[0][0];r=cv[0][0];sh=cv[1][0]
    assert q['TICID']=='15363900' and q['SIMDATA']=='F' and q['SECTOR']==r['SECTOR']==str(sector)
    assert q['DATA_REL']==r['DATA_REL']=='46' and q['PROCVER']==r['PROCVER']
    assert q['CAMERA']==sh['CAMERA']==str(cam) and q['CCD']==sh['CCD']==str(ccd)
    assert sh['EXTNAME']==f'CBV.single-scale.{cam}.{ccd}' and sh['TIMESYS']=='TDB'
    cf=cf_checks(cbp);assert len(cf)==len(cv)==6
    assert [None if x[1]==0 else x[1]==1 for x in cf]==[h[3] for h in cv]
    assert cv[0][3] is True and cv[1][3] is True
    hh=hl[1][0];assert hh['TIMESYS']=='TDB' and float(hh['BJDREFI'])==2457000 and float(hh.get('BJDREFF','0'))==0 and float(hh.get('TIMEZERO','0'))==0 and abs(float(hh['TIMEDEL'])*86400-120)<.5
    lc=table(b,hh,hl[1][1]);cb=table(v,sh,cv[1][1])
    t,f,s=(lc[name].astype(float) for name in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'))
    ok=(lc['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0)
    t,f,s,ids=t[ok],f[ok],s[ok],lc['CADENCENO'][ok].astype(np.int64)
    assert len(set(ids))==len(ids) and np.all(np.diff(ids)>0) and np.all(np.diff(t)>0)
    n=training['train_rows'];m=training['training_median'];assert len(t)==n+training['holdout_rows'] and float(np.median(f[:n]))==m
    assert list(np.flatnonzero(np.diff(t)>.25)+1)==[n]
    cids=cb['CADENCENO'].astype(np.int64);assert np.all(np.diff(cids)>0)
    pos=np.searchsorted(cids,ids);inrange=pos<len(cids);safe=np.minimum(pos,len(cids)-1)
    hit=inrange&(cids[safe]==ids)
    x=np.array([cb['VECTOR_'+str(i)][safe] for i in range(1,5)]).T.astype(float)
    use=hit&(cb['GAP'][safe]==b'F')&np.isfinite(x).all(axis=1)&np.isfinite(cb['TIME'][safe])
    mA=int(use[:n].sum());mB=int(use[n:].sum());assert mA/n>=.9 and mB/(len(t)-n)>=.9
    # TIME offset is recorded, never used to re-associate identities.
    delta=(t[use]-cb['TIME'][safe[use]])*86400
    custody={'sector':sector,'lc_sha256':lcsha,'cbv_sha256':cbsha,'cbv_file':cbname,'release':int(q['DATA_REL']),'procver':q['PROCVER'],'camera':cam,'ccd':ccd,'cfitsio_hdu_checksums':cf,'independent_hdu_checksums':[h[3] for h in cv],'whole_file_embedded_integrity_verified':all(h[3] is True for h in cv),'used_extensions':[0,1],'rows_original':[n,len(t)-n],'missing_cadence':int((~hit).sum()),'matched_but_unusable':int((hit&~use).sum()),'rows_used':[mA,mB],'time_delta_secs_min':float(delta.min()),'time_delta_secs_max':float(delta.max())}
    return t[use],f[use]/m-1,s[use]/m,x[use],mA,custody


def whiten(t,s,y,x,pars):
    z,v,_=trans(t,s,y,pars);u=np.stack([trans(t,s,x[:,j],pars)[0] for j in range(x.shape[1])],axis=1)
    return z,v,u


def fit_model(t,s,y,x,n,pars):
    z,v,u=whiten(t[:n],s[:n],y[:n],x[:n],pars)
    a=u.T@u
    beta=np.linalg.solve(a,u.T@z);cov=np.linalg.inv(a)
    qr=np.linalg.lstsq(u,z,rcond=None)[0];assert np.linalg.norm(u@(beta-qr))<1e-8
    return {'beta':beta.tolist(),'cov':cov.tolist(),'training_condition':float(np.linalg.cond(u)),'training_mean_z2':float(np.mean((z-u@beta)**2)),'parameters':pars}


def predictive_nll(z,v,x,cov):
    # The joint predictive covariance in whitened holdout space is I+X Cov X^T.
    # Conditional on fixed covariance and design, include estimation uncertainty.
    L=np.linalg.cholesky(cov);w=x@L;q=np.eye(w.shape[1])+w.T@w;rhs=w.T@z
    quad=float(z@z-rhs@np.linalg.solve(q,rhs));sign,ld=np.linalg.slogdet(q);assert sign==1 and quad>=0
    return .5*(quad+ld+np.log(v).sum()+len(z)*math.log(2*math.pi))/len(z),np.sqrt(1+np.einsum('ij,ij->i',w,w))


def algebra():
    x=np.array([[.2,1.],[.1,2.],[.5,3.]])
    cov=np.array([[.1,.02],[.02,.04]]);z=np.array([.5,-.4,1.]);v=np.array([.1,.2,.3]);a,s=predictive_nll(z,v,x,cov)
    k=np.eye(3)+x@cov@x.T;truth=.5*(z@np.linalg.solve(k,z)+np.linalg.slogdet(k)[1]+np.log(v).sum()+3*math.log(2*math.pi))/3
    assert abs(a-truth)<1e-12 and np.allclose(s,np.sqrt(np.diag(k)),rtol=0,atol=1e-12)
    return float(abs(a-truth))


def eval_model(t,s,y,x,n,r):
    z,v,u=whiten(t,s,y,x,r['parameters']);beta=np.array(r['beta']);cov=np.array(r['cov']);res=z-u@beta
    res=res[n:];v=v[n:];u=u[n:];t=t[n:]
    nll,sd=predictive_nll(res,v,u,cov);z=res/sd
    gaps=np.r_[0,np.cumsum(np.diff(t)>1.5*120/86400)];lags={}
    for k in [1,30]:
        keep=gaps[k:]==gaps[:-k];a,b=z[:-k][keep],z[k:][keep]
        lags[str(k)]=[int(keep.sum()),float(np.corrcoef(a,b)[0,1])]
    return {'holdout_joint_nll_per_cadence':float(nll),'holdout_marginal_mean_z2':float(np.mean(z*z)), 'holdout_3sigma_counts':[int((z<-3).sum()),int((z>3).sum())], 'holdout_lag_correlations':lags,'coefficient_uncertainty_sd_factor':[float(sd.min()),float(np.median(sd)),float(sd.max())]}


def main():
    p=argparse.ArgumentParser();p.add_argument('mode',choices=['fit','evaluate']);p.add_argument('root',type=Path);p.add_argument('--training-sha');a=p.parse_args()
    assert H((HERE/'CBV_PLAN.json').read_bytes())==PLAN and H((HERE/'CHECKSUM_SCOPE.json').read_bytes())==SCOPE
    raw=(PARENT/'OU_NULL_TRAINING.json').read_bytes();assert H(raw)==TRAIN
    prior=json.loads(raw);rows=[];frozen_path=HERE/'CBV_TRAINING.json'
    if a.mode=='evaluate':
        raw=frozen_path.read_bytes();assert H(raw)==a.training_sha
        frozen=json.loads(raw);assert frozen['plan_sha256']==PLAN and frozen['scope_sha256']==SCOPE
    for i,old in enumerate(prior['fits']):
        sec=old['sector']
        t,y,s,x,n,custody=load(sec,a.root,old)
        x=np.column_stack([np.ones(len(t)),x]);row={'custody':custody,'models':{}}
        for orig in old['fits']:
            kind=orig['kind'];pars=orig['allruns'][orig['chosen']]['parameters']
            for k,design in [('intercept',x[:,:1]),('cbv4',x)]:
                name=kind+'_'+k
                if a.mode=='fit':row['models'][name]=fit_model(t,s,y,design,n,pars)
                else:
                    r=frozen['rows'][i];assert r['custody']==custody and r['models'][name]['parameters']==pars
                    row['models'][name]=eval_model(t,s,y,design,n,r['models'][name])
        rows.append(row)
    out={'scope':'MODEL_CONDITIONAL_EXPLORATORY_NOT_VALIDATION_NOT_FAP','plan_sha256':PLAN,'scope_sha256':SCOPE,'prior_training_sha256':TRAIN,'rows':rows,'fap':None,'certified_independent_nulls':0}
    if a.mode=='fit':name=frozen_path
    else:out.update({'cbv_training_sha256':a.training_sha,'low_rank_dense_algebra_abs_error':algebra()});name=HERE/'CBV_RESULT.json'
    name.write_text(json.dumps(out,indent=2,allow_nan=False,sort_keys=True)+'\n')
if __name__=='__main__':main()
