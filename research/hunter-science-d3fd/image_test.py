"""Public image-level sensitivity screen. The aperture and signed differences use the same event times.
No independent host truth, no exclusions. Later EB images have no transferred PRF.
"""
import math,json,sys
from pathlib import Path
import numpy as np
from verify import root,read,raw,H
from neighbors import models,bracket
if not __debug__:raise RuntimeError('Assertions required')
def tpf(directory,r):
    data=raw(directory/r['name'])
    assert H(data)==r['sha']
    def header(start):
        h={}
        for i in range(start,len(data),80):
            line=data[i:i+80].decode('ascii')
            if line[:8].strip()=='END':return h,(i+80+2879)//2880*2880
            if line[8:10]=='= ':h[line[:8].strip()]=line[10:].split('/')[0].strip().strip("'").strip()
        raise ValueError('missing END')
    h,j=header(0)
    assert h['TICID']==r['tic'] and h['SECTOR']==r['sec'] and h['SIMDATA']=='F'
    b,k=header(j)
    assert b['TIMESYS']=='TDB' and float(b['BJDREFI'])==2457000 and float(b.get('BJDREFF','0'))==0
    assert float(b.get('TIMEZERO',0))==0 and b['TUNIT1'].lower() in ['d','bjd - 2457000, days','bjd - 2457000, days ']
    assert b['NAXIS1']=='2448' and [b['TFORM'+str(i)] for i in range(1,12)]==['D','E','J','121J','121E','121E','121E','121E','J','E','E']
    assert [b['TTYPE'+str(i)] for i in [1,5,6,9]]==['TIME','FLUX','FLUX_ERR','QUALITY']
    assert not any(t.startswith(('TZERO','TSCAL')) for t in b)
    n=int(b['NAXIS2'])
    table=np.ndarray(n,dtype=np.dtype(dict(names=['t','f','s','q'],formats=['>f8','121>f4','121>f4','>i4'],
        offsets=[0,500,984,2436],itemsize=2448)),buffer=data,offset=k)
    m,o=header(k+(2448*n+2879)//2880*2880)
    assert m['EXTNAME']=='APERTURE' and m['NAXIS1']==m['NAXIS2']=='11' and m['BITPIX']=='32'
    assert float(m.get('BZERO',0))==0 and float(m.get('BSCALE',1))==1
    mask=np.frombuffer(data,dtype='>i4',offset=o,count=121)
    collected=(mask&1)>0
    use=(table['q']==0)&np.isfinite(table['t'])&np.isfinite(table['f']).any(axis=1)
    t,y,s=[table[q][use].astype(float) for q in ['t','f','s']]
    assert np.all(np.diff(t)>0)
    y[:,~collected]=np.nan
    center=np.array([float(m['CRPIX1']),float(m['CRPIX2'])])
    origin=np.array([int(m['CRVAL1P']),int(m['CRVAL2P'])])
    xy=np.array([(i%11+1,i//11+1) for i in range(121)])
    return t,y,s,xy,center,origin,mask,(int(h['CAMERA']),int(h['CCD']))
def differences(obs,r,shift):
    t,y,s,*_=obs
    u=(t-r['t'])/r['p']-shift
    k=np.floor(u+.5)
    x=(u-k)*2*r['p']/r['d']
    rows=[]
    for j in np.unique(k):
        bins=[(k==j)&(x>=l)&(x<h) for l,h in [(-3,-1.5),(-1,1),(1.5,3)]]
        if min(int(b.sum()) for b in bins)<3:continue
        pre,inside,post=[x[b].mean() for b in bins]
        w=(inside-pre)/(post-pre)
        assert 0<w<1
        maps=[y[b].mean(axis=0) for b in bins]
        var=[np.square(s[b]).sum(axis=0)/b.sum()**2 for b in bins]
        image=(1-w)*maps[0]+w*maps[2]-maps[1]
        if np.isfinite(image).sum()<3:continue
        rows.append((image,(1-w)**2*var[0]+w*w*var[2]+var[1]))
    return rows
def reduce_images(rows,xy,center):
    if len(rows)<3:return dict(events=len(rows),offset=None,hits=None)
    d=np.array([x[0] for x in rows])
    mean=d.mean(axis=0)
    err=d.std(axis=0,ddof=1)/math.sqrt(len(d))
    match=(mean>3*err)&(err>0)&np.isfinite(mean)
    offset=None
    if match.sum()>=3:
        offset=float(np.linalg.norm(np.average(xy[match],axis=0,weights=mean[match])-center))
    return dict(events=len(rows),offset=offset,hits=int(match.sum()))
def model_grid(lib,det,xy,center,offset):
    x,y=center
    x+=offset
    scales=[(wr*wc,lib[det[0],det[1],r,c][0]) for r,wr in bracket(y,[1,513,1025,1536,2048])
            for c,wc in bracket(x,[45,557,1069,1580,2092]) if wr*wc>0]
    assert math.isclose(sum(v for v,_ in scales),1)
    grid=sum(v*q for v,q in scales)
    a=xy[:,0]+offset-round(x)+6
    b=xy[:,1]-round(y)+6
    inside=(a>=0)&(a<13)&(b>=0)&(b<13)
    # No extrapolation of missing stamp light. Fit only pixels covered by the given model.
    return inside,grid[:,b[inside],a[inside]]
def profile(rows,models):
    if len(rows)<3:return None
    d,v=map(np.array,zip(*rows))
    keep=np.isfinite(d).all(0)&np.isfinite(v).all(0)&(v>0).all(0)
    for inside,_ in models:keep&=inside
    if keep.sum()<6:return dict(common=int(keep.sum()),best=None)
    # Common pixels across all hypotheses. Constant background and nonnegative
    # amplitude. Formal electronic error alone is not the event uncertainty.
    y=d[:,keep].mean(0)
    err=np.maximum(v[:,keep].sum(0)/len(rows)**2,d[:,keep].var(axis=0,ddof=1)/len(rows))
    w=1/err
    y-=np.average(y,weights=w)
    gains=[]
    for inside,grid in models:
        x=grid[:,keep[inside]]
        x=x-np.average(x,weights=w,axis=1)[:,None]
        info=(x*x)@w
        assert (info>0).all()
        gain=np.maximum(0,x@(w*y))**2/info
        gains.append(float(gain.max()))
    return dict(common=int(keep.sum()),best=int(np.argmax(gains)),gains=gains)
def run(out):
    lib=models()
    evidence=read(root/'COVARIANCE.json')['rows']
    result=[]
    targets=read(root/'fields.json')
    for r in targets:
        obs=tpf(out/'fields',r)
        t,y,s,xy,center,origin,mask,det=obs
        z=dict(tic=r['tic'],sector=r['sec'],n=len(t),optimal=int(((mask&2)>0).sum()),later=r.get('later',False))
        for shift in [0,.25,.5]:
            rows=differences(obs,r,shift)
            q=reduce_images(rows,xy,center)
            q['leave_one_offsets']=[reduce_images(rows[:j]+rows[j+1:],xy,center)['offset'] for j in range(len(rows))]
            if not z['later']:
                sec=int(r['sec'])
                catalog=[x for x in evidence if x['sec']==sec]
                coords=[(np.array(x['astrometry']['lo'])+x['astrometry']['hi'])/2 for x in catalog]
                geo=read(root.parent/f'prf-nominal-results-20261225/sector{sec}-geometry.json')
                assert det==(geo['camera'],geo['ccd']) and len(coords)>=3
                assert sorted(map(tuple,xy[(mask&2)>0]+origin-1))==sorted(map(tuple,geo['mask']))
                q['models']=[]
                for off in [0,44]:
                    shapes=[model_grid(lib,det,xy+origin-1,c,off) for c in coords]
                    fit=profile(rows,shapes)
                    # Compare target and each neighbour on their shared pixels.
                    pairs=[profile(rows,[shapes[0],shape]) for shape in shapes[1:]]
                    q['models'].append(dict(offset=off,all=fit,pairs=pairs))
            z[str(shift)]=q
        result.append(z)
    # Independent check of the Kotlin image reading and centroid calculation on the known host.
    for sec in ['2','4']:
        name,=[f for f in (out/'tpf').glob('*_tp.fits') if '-s'+sec.zfill(4)+'-' in f.name]
        sha=next(l.split()[0] for l in (root/'PIXEL.txt').read_text().splitlines() if name.name in l)
        ref=read(root/'CATALOG.json')
        r=dict(name=name.name,tic='388104525',sec=sec,sha=sha,p=ref['period'],t=ref['epoch'],d=ref['duration']/24)
        obs=tpf(out/'tpf',r)
        screen=[reduce_images(differences(obs,r,q),obs[3],obs[4]) for q in (0,.25)]
        assert screen[1]['offset'] is None
        assert math.isclose(screen[0]['offset'],{'2':.14921397384405566,'4':.07511787056973633}[sec],abs_tol=1e-10)
        result.append(dict(tic=r['tic'],sector=sec,independent_reader=screen))
    return dict(scope='Fixed development clocks, image screening and nominal PRF fits only',rows=result,exclusions=0,nfpp=None)
if __name__=='__main__':print(json.dumps(run(Path(sys.argv[1])),allow_nan=False,separators=(',',':')))
