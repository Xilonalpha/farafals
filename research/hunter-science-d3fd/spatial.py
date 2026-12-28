"""Prediction on omitted TPF events. Every score is conditional on the common support."""
import math,json,sys
from pathlib import Path
import numpy as np
from image_test import root,read,models,tpf,differences,model_grid
if not __debug__:raise RuntimeError('Assertions required')
def predict(d,v,background,library):
    rows=[]
    for y,var in zip(d,v,strict=True):
        w=1/np.sqrt(var)
        b=w[:,None]*background
        if np.linalg.matrix_rank(b)!=b.shape[1]:return None
        q=np.linalg.qr(b,mode='reduced')[0]
        z=y*w
        x=library*w
        z-=q@(q.T@z)
        x-=(x@q)@q.T
        rows.append((x@z,np.sum(x*x,axis=1)))
    cross,info=np.array(rows).transpose(1,0,2)
    if not (np.isfinite(cross).all() and (info>0).all()):return None
    gain=[]
    for j in range(len(d)):
        keep=np.arange(len(d))!=j
        a=cross[keep].sum(0)
        b=info[keep].sum(0)
        depth=np.maximum(0,a)/b
        i=int(np.argmax(depth*a))
        u=depth[i]
        # Difference between held-event background SSE and model SSE.
        gain.append(float(2*u*cross[j,i]-u*u*info[j,i]))
    return np.array(gain)
def pair(rows,xy,ap,target,neighbor,plane):
    d,v=map(np.array,zip(*rows))
    keep=np.isfinite(d).all(0)&np.isfinite(v).all(0)&(v>0).all(0)&target[0]&neighbor[0]
    z=dict(common=int(keep.sum()),aperture_total=int(ap.sum()),aperture_kept=int((ap&keep).sum()),
            events=len(rows),status='INSUFFICIENT_COMMON_PIXELS')
    if keep.sum()<6:return z
    b=np.ones((int(keep.sum()),1))
    if plane:b=np.column_stack([b,xy[keep]-xy[keep].mean(0)])
    gains=[predict(d[:,keep],v[:,keep],b,g[:,keep[m]]) for m,g in (target,neighbor)]
    if any(v is None for v in gains):return dict(z,status='SINGULAR')
    a,c=gains
    delta=c-a
    return dict(z,status='MEASURED',target_gain=float(a.sum()),neighbor_gain=float(c.sum()),
        delta=float(delta.sum()),neighbor_wins=int((delta>0).sum()),ties=int((delta==0).sum()),
        both_nonpositive=int(((a<=0)&(c<=0)).sum()),fold_delta=delta.tolist())
def tests():
    rng=np.random.default_rng(42)
    x=rng.normal(size=(11,3))
    x[:,0]=1.
    v=rng.uniform(.8,2,size=(6,11))
    g=rng.normal(size=(4,11))
    y=rng.normal(size=(6,3))@x.T+3*g[2]
    base=predict(y,v,x,g)
    # Independent least squares on the ideal signal. Free background per event.
    for j,w in enumerate(1/np.sqrt(v)):
        a=x*w[:,None]
        z=y[j]*w
        z-=a@np.linalg.lstsq(a,z,rcond=None)[0]
        assert math.isclose(z@z,base[j],rel_tol=1e-12)
    shifted=y.copy()
    shifted[0]+=9*g[1]
    w=1/np.sqrt(v[0])
    a=x*w[:,None]
    proj=np.eye(len(w))-a@np.linalg.pinv(a)
    err=lambda y:np.square(proj@(y*w)).sum()
    assert math.isclose(predict(shifted,v,x,g)[0],err(shifted[0])-err(shifted[0]-3*g[2]),rel_tol=1e-10)
    assert predict(y,v,np.column_stack([x,x[:,1]]),g) is None
def run(out):
    tests()
    lib=models()
    evidence=read(root/'COVARIANCE.json')['rows']
    image=read(root/'IMAGES.json')['rows']
    rows=[]
    for r in read(root/'fields.json'):
        if r.get('later'):continue
        obs=tpf(out/'fields',r)
        t,y,s,xy,center,origin,mask,det=obs
        sec=int(r['sec'])
        original,=[z for z in image if z['tic']==r['tic'] and z['sector']==r['sec']]
        catalog=[q for q in evidence if q['sec']==sec]
        positions=[(np.array(q['astrometry']['lo'])+q['astrometry']['hi'])/2 for q in catalog]
        ap=(mask&2)>0
        for offset in (0,44):
            shapes=[model_grid(lib,det,xy+origin-1,c,offset) for c in positions]
            for shift in (0,.25,.5):
                events=differences(obs,r,shift)
                ref=original[str(shift)]
                assert len(events)==ref['events']>=3
                rr,=[z for z in ref['models'] if z['offset']==offset]
                for i,shape in enumerate(shapes[1:],1):
                    for plane in (False,True):
                        z=pair(events,xy,ap,shapes[0],shape,plane)
                        assert z['common']==rr['pairs'][i-1]['common']
                        rows.append(dict(tic=r['tic'],sector=sec,neighbor=i,gaia=catalog[i]['id'],
                            offset=offset,shift=shift,plane=plane,**z))
    assert len(rows)==22*2*3*2 and len({z['gaia'] for z in rows})==22
    summary=[]
    for phase in (0,.25,.5):
        phase_rows=[x for x in rows if x['shift']==phase]
        result=dict(shift=phase,all_settings=[],any_neighbor_advantage=[],consistent_advantage=[],
                    target_always_positive=[],always_full_aperture=[])
        for gaia in sorted(set(x['gaia'] for x in phase_rows)):
            tests4=[x for x in phase_rows if x['gaia']==gaia]
            assert len(tests4)==4
            label=[tests4[0]['sector'],tests4[0]['neighbor']]
            if any(x['status']!='MEASURED' for x in tests4):continue
            result['all_settings'].append(label)
            if all(x['aperture_kept']==x['aperture_total'] for x in tests4):result['always_full_aperture'].append(label)
            if all(x['target_gain']>0 for x in tests4):result['target_always_positive'].append(label)
            if any(x['delta']>0 for x in tests4):result['any_neighbor_advantage'].append(label)
            if all(x['delta']>0 and x['neighbor_gain']>0 for x in tests4):result['consistent_advantage'].append(label)
        summary.append(result)
    return dict(scope='Development matched-pixel predictive contrasts. Formal errors only.',
        summary=summary,records=rows,exclusions=0,unresolved=22,nfpp=None)
if __name__=='__main__':print(json.dumps(run(Path(sys.argv[1])),separators=(',',':'),allow_nan=False))
