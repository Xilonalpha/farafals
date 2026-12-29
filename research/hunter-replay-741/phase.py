"""Paired, post-hoc check of edge handling. No registration in Hunter or use for promotion."""
import math
import struct
import sys
import json
from pathlib import Path
import numpy as np
from physical import read, pairs, prepared, identity

def reference(data,p,cyclic):
    t,y,w=data
    d=p/256/10
    n=2560 if cyclic else math.ceil(p/d)
    cells=((t-p*np.floor(t/p))/d).astype(int)
    assert cells.min()>=0 and cells.max()<n
    moments=[]
    for series in (w,w*y):
        h=np.bincount(cells,weights=series,minlength=n)
        if cyclic:
            # One complete revolution with all starts and enough wrap for the longest duration.
            extra=np.r_[h,h[:249]]
        else:
            # 1-based archive writes at n, so 0-based cell n-1 is replaced.
            extra=np.r_[h[:-1],h[:10],0.]
        moments.append((np.r_[0.,np.cumsum(extra)],np.cumsum(series)[-1]))
    (mass,W),(light,Y)=moments
    best=None
    possible=finite=dips=zero=0
    for width in range(10,251,10):
        count=n if cyclic else n+11-width
        a=np.arange(count)
        wi=mass[a+width]-mass[a]
        wo=W-wi
        yi=light[a+width]-light[a]
        good=(wi>=np.finfo(float).eps)&(wo>=np.finfo(float).eps)
        possible+=count
        finite+=int(good.sum())
        if not good.any():
            continue
        a,wi,wo,yi=(x[good] for x in (a,wi,wo,yi))
        delta=(Y-yi)/wo-yi/wi
        dips+=int((delta>=0).sum())
        zero+=int((delta==0).sum())
        scores=np.where(delta>=0,0.5*wi*delta*delta,-np.inf)
        index=int(scores.argmax())
        score=float(scores[index])
        if math.isfinite(score) and (best is None or score>best[0]):
            err=math.sqrt(1/wi[index]+1/wo[index])
            depth=float(delta[index])
            best=[score,depth,err,width*d,(int(a[index])*d+width*d/2)%p,depth/err,score]
    assert best is not None
    return best,[possible,finite,dips,zero]

def artificial():
    # One cadence per cell over four identical cycles, no noise or gaps.
    # The first cadence fixes the phase origin at zero.
    t=np.arange(10240,dtype=float)/2560
    t[1:]+=.25/2560
    out=[]
    for start in [1100,2500]:
        dim=(np.arange(len(t))-start)%2560<120
        v=np.array([t,np.where(dim,-.003,0.),np.full_like(t,1e6)])
        a,_=reference(v,1.,False)
        b,_=reference(v,1.,True)
        out.append(dict(first_cell=start,legacy=a,cyclic=b))
    assert math.isclose(out[0]['cyclic'][0],out[1]['cyclic'][0],rel_tol=1e-12)
    assert math.isclose(out[0]['cyclic'][0],2160.,rel_tol=1e-12)
    assert out[1]['legacy'][0]<out[0]['legacy'][0]
    return out

def all_ranks(work):
    out={}
    for root,a,_ in pairs(work):
        record=read(root/'discovery.json')
        assert identity(a)==record['preparedSha']
        v=prepared(a)
        rows=[]
        for i,r in enumerate(record['native']):
            p=r['trial']
            expected=[struct.unpack('>d',struct.pack('>q',int(w)))[0] for w in r['words']]
            old,counts=reference(v,p,False)
            assert np.array_equal(old,expected), (root,i,old,expected)
            c=r['status']['counts']
            assert counts==[c[k] for k in ['opportunities','finiteInformation','eligibleDip','exactZeroDip']]
            new,ncounts=reference(v,p,True)
            assert ncounts[0]==64000
            rows.append(dict(rank=i,period=p,archived=old,cyclic=new,old_counts=counts,new_counts=ncounts))
        out[root.name]=rows
    return out

def digest(out):
    def winner(rows,tag):
        return max(rows,key=lambda r:r[tag][0])['rank']
    def different(a,b):
        return not math.isclose(a,b,abs_tol=1e-11,rel_tol=1e-10)
    effects={}
    for key,rows in out.items():
        o=winner(rows,'archived')
        n=winner(rows,'cyclic')
        effects[key]=dict(archived_rank=o,cyclic_rank=n,
            score_changes=[r['rank'] for r in rows if different(r['archived'][0],r['cyclic'][0])],
            geometry_changes=[r['rank'] for r in rows if any(different(r['archived'][k],r['cyclic'][k]) for k in [3,4])],
            old_peak=rows[o]['archived'][0],new_peak=rows[n]['cyclic'][0])
    rows=[r for group in out.values() for r in group]
    return dict(scope='post-hoc boundary check only, no protocol change',trials=len(rows),
        legacy_opportunities=sum(r['old_counts'][0] for r in rows),
        circular_opportunities=sum(r['new_counts'][0] for r in rows),
        score_changes=sum(len(e['score_changes']) for e in effects.values()),
        geometry_changes=sum(len(e['geometry_changes']) for e in effects.values()),
        winner_changes=sum(e['archived_rank']!=e['cyclic_rank'] for e in effects.values()),
        cases=effects,synthetic=artificial())

if __name__=='__main__':
    root=Path(sys.argv[1])
    out=all_ranks(root)
    result=digest(out)
    (root/'ranks.json').write_text(json.dumps(out,indent=2,allow_nan=False)+'\n')
    print(json.dumps(result,indent=2,allow_nan=False))
