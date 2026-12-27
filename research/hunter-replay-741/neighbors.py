"""Independent finite-stamp PRF reduction on retained public TESS model bytes.

Joint maximum allows every listed neighbor to eclipse completely at once.
This is a deterministic stress calculation, not an eclipse prior or an NFPP.
"""
from pathlib import Path
import ast, hashlib, json, math, re, statistics
import numpy as np

if not __debug__: raise RuntimeError("run without -O")
R=Path('research')
N=R/'prf-nominal-results-20261225'
def load(path): return json.loads(path.read_text())
def images(buf):
    # The 14 selected official PRFs have two 117x117 unscaled double images.
    offset=0
    for _ in range(2):
        cards={}
        while True:
            card=buf[offset:offset+80].decode('ascii')
            assert len(card)==80
            offset+=80
            key=card[:8].strip()
            if key=='END': break
            if card[8:10]=='= ':cards[key]=card[10:].split('/')[0].strip()
        assert [int(cards[k]) for k in ['NAXIS','NAXIS1','NAXIS2','BITPIX']]==[2,117,117,-64]
        assert float(cards.get('BZERO','0'))==0 and float(cards.get('BSCALE','1'))==1
        offset=math.ceil(offset/2880)*2880
        data=np.frombuffer(buf,dtype='>f8',offset=offset,count=117*117)
        assert np.isfinite(data).all()
        yield data.reshape(13,9,13,9).transpose(1,3,0,2).reshape(81,13,13).astype(float)
        offset=math.ceil((offset+117*117*8)/2880)*2880
    assert offset==len(buf)

def models():
    ans={}
    for tag in ['original','offset-additional']:
        directory=R/f'prf-{tag}-custody-20261225'
        for line in (directory/'MODEL-CUSTODY.jsonl').read_text().splitlines():
            p=json.loads(line)
            name=p['filename']
            assert Path(name).name==name
            buf=(directory/name).read_bytes()
            assert len(buf)==p['bytes'] and hashlib.sha256(buf).hexdigest()==p['sha256']
            key=tuple(map(int,re.search(r'prf-(\d)-(\d)-row(\d+)-col(\d+)',name).groups()))
            assert key not in ans
            ans[key]=tuple(images(buf))
    assert len(ans)==14
    return ans

def bracket(z,axis):
    assert axis[0]<=z<=axis[-1]
    i=min(len(axis)-1,max(1,int(np.searchsorted(axis,z))))
    lo,hi=axis[i-1:i+1]
    return [(lo,(hi-z)/(hi-lo)),(hi,(z-lo)/(hi-lo))]

def apertures(models,geo,xy,offset):
    x,y=xy
    x+=offset
    assert x%1!=.5 and y%1!=.5
    scale=[(wr*wc,models[geo['camera'],geo['ccd'],r,c]) for r,wr in bracket(y,[1,513,1025,1536,2048])
           for c,wc in bracket(x,[45,557,1069,1580,2092]) if wr*wc>0]
    assert math.isclose(sum(w for w,_ in scale),1)
    p,e=(sum(w*pair[i] for w,pair in scale) for i in [0,1])
    assert np.min(p)>=0 and np.min(e)>=0
    mask=np.zeros((13,13),bool)
    for col,row in geo['mask']:
        i,j=row-round(y)+6,col+offset-round(x)+6
        if 0<=i<13 and 0<=j<13: mask[i,j]=True
    outside=mask.sum()<len(geo['mask'])
    def limits(u,v):
        inside=u[:,mask].sum(axis=1)
        rest=v[:,~mask].sum(axis=1)
        assert np.min(inside+rest)>0
        return inside/(inside+rest)
    lo=np.maximum(p-e,0)
    hi=p+e
    return (float(min(limits(p,p))),float(max(limits(p,p))),float(min(limits(lo,hi))),
            float(max(limits(hi,lo))),bool(outside))

def position(source,w,years):
    # Conditional proper motion, with no imputed missing entry.
    if not(source['posFlag'] in ('gaia2','tmgaia2') and source['pmFlag']=='gaia2' and source['dr2']):
        return None
    if any(source[k] is None for k in ('RA_orig','Dec_orig','pmRA','pmDEC','e_RA_orig','e_Dec_orig','e_pmRA','e_pmDEC')):
        return None
    def basis(ra,de):
        a,b=map(math.radians,[ra,de])
        ca,sa,cb,sb=math.cos(a),math.sin(a),math.cos(b),math.sin(b)
        return np.array([[ca*cb,sa*cb,sb],[-sa,ca,0],[-ca*sb,-sa*sb,cb]])
    star=basis(source['RA_orig'],source['Dec_orig'])
    v=star[0]+math.radians(years/3600000)*(star[1]*source['pmRA']+star[2]*source['pmDEC'])
    u=basis(w['CRVAL1'],w['CRVAL2'])@v
    assert u[0]>0
    pc=np.array([[w['PC1_1'],w['PC1_2']],[w['PC2_1'],w['PC2_2']]])
    shift=np.linalg.solve(pc,np.degrees(u[1:]/u[0])/[w['CDELT1'],w['CDELT2']])
    return shift+[w['CRPIX1']-1+w['CRVAL1P'],w['CRPIX2']-1+w['CRVAL2P']]

def run():
    # Parse only the already public literal, never run the archived Python driver.
    src=(R/'prf-tail-astrometry-result-20261225/reproduce.py').read_text()
    expr=next(n for n in ast.parse(src).body if isinstance(n,ast.Assign) and
              isinstance(n.targets[0],ast.Name) and n.targets[0].id=='inputs')
    dataset=json.loads(ast.literal_eval(expr.value.args[0]))
    original=load(R/'prf-offset-additional-result-20261225/RESULTS.json')['ROWS']
    tab={(e['sector'],e['ordinal']):e for e in original}
    assert len(tab)==22
    library=models()
    checks=0
    totals=[]
    for group in dataset:
        sec=group['sec']
        geo=load(N/f'sector{sec}-geometry.json')
        prior=load(N/f'sector{sec}-results.json')
        stars=group['arr']
        assert len(stars)==1+len(prior['neighbors'])==len(geo['nominal_xy'])
        years=2000+(2457000+statistics.mean(geo['time_declared_btjd'])-2451545)/365.25-2015.5
        for pm,offset,tag in [(False,0,'native'),(False,44,'offset44'),(True,0,'pm_native'),(True,44,'pm_offset44')]:
            locations=[position(s,geo['wcs_declared'],years) for s in stars] if pm else [
                (s['rawx'],s['rawy']) for s in geo['nominal_xy']]
            target=apertures(library,geo,locations[0],offset)
            upper=[];nominal=[];tail=0.;miss=0
            for i,source in enumerate(stars[1:],1):
                orig=tab[sec,i]
                if locations[i] is None:
                    assert pm and orig[tag+'_capacity'] is None
                    miss+=1
                    continue
                comp=apertures(library,geo,locations[i],offset)
                ratio=source['ratio']/source['depth']
                a=ratio*comp[1]/target[0]
                b=ratio*comp[3]/target[2]
                if tag=='native':
                    ref=prior['neighbors'][i-1]
                    aa,bb=ref['nominal_discrete_model_capacity'][1],ref['illustrative_error_box_capacity'][1]
                else:
                    ref=orig[tag+'_capacity']
                    aa,bb=ref['nominal'],ref['box']
                assert math.isclose(a,aa,abs_tol=1e-10,rel_tol=1e-9)
                assert math.isclose(b,bb,abs_tol=1e-10,rel_tol=1e-9)
                checks+=1
                nominal.append(a); upper.append(b)
                if comp[4]: tail+=ratio*(1-comp[3])/target[2]
            # If every stamp contains a fraction >= s of its own true total,
            # the joint ratio is <= (sum(upper)+tail*(1-s))/s. The neighbor
            # wing can enter only if some aperture pixels lie outside its stamp.
            # Solve strict ratio < 1. No measured lower bound on s is assumed.
            joint=math.fsum(upper)
            critical=(joint+tail)/(1+tail)
            totals.append(dict(sector=sec,geometry=tag,aperture_pixels=len(geo['mask']),available=len(upper),
                missing=miss,one_max=max(upper),listed_nominal_sum=math.fsum(nominal),listed_box_sum=joint,
                required_common_capture_strictly_over=critical if not miss and critical<1 else None,
                full_stamp_flux_multiplier_to_break_even=1/joint if not miss and joint else None,
                physical_exclusions=0, nfpp=None))
    assert checks==86
    return dict(models=len(library),neighbors=len(tab),capacity_pairs_reproduced=checks,
        scenarios=totals,source_identity_certified=False,observed_wing_lower_bound=None)
if __name__=='__main__':print(json.dumps(run(),allow_nan=False,indent=2))
