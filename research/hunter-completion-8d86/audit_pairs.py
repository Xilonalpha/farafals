"""Independent photometry, all 54 scans, both JNI objectives and the 32 controls."""
from pathlib import Path
import sys,math,json,statistics,itertools
import numpy as np
here=Path(__file__).resolve().parent
sys.path.insert(0,str(here.parent/'hunter-replay-741'))
from physical import read,raw,H,flatten,prepared,identity,sector,solve,kernel,spoc
from phase import reference
from edge import sector_check
if not __debug__: raise RuntimeError('Assertions required')
def fits(row):
    tic,sec,digest,filename=row
    data=raw(Path(filename))
    assert H(data)==digest
    def header(start):
        h={}
        for i in range(start,len(data),80):
            line=data[i:i+80].decode('ascii')
            if line[:8].strip()=='END':return h,(i+80+2879)//2880*2880
            if line[8:10]=='= ':h[line[:8].strip()]=line[10:].split('/')[0].strip().strip("'").strip()
        raise ValueError('missing END')
    h,k=header(0)
    assert h['TICID']==tic and h['SECTOR']==sec and h['NAXIS']=='0' and h['SIMDATA']=='F'
    block=[int(h[q]) for q in ['SECTOR','CAMERA','CCD']]
    h,k=header(k)
    assert h['TIMESYS']=='TDB' and float(h['BJDREFI'])==2457000 and float(h.get('BJDREFF','0'))==0
    assert float(h.get('TIMEZERO','0'))==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
    types={'D':'>f8','E':'>f4','J':'>i4'}
    dtype=np.dtype([(h['TTYPE'+str(i)],types[h['TFORM'+str(i)]]) for i in range(1,int(h['TFIELDS'])+1)])
    assert dtype.itemsize==int(h['NAXIS1']) and not any(k.startswith(('TSCAL','TZERO')) for k in h)
    data=np.frombuffer(data,dtype=dtype,offset=k,count=int(h['NAXIS2']))
    t,f,s=(data[name].astype(float) for name in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR'))
    use=(data['QUALITY']==0)&np.isfinite(t)&np.isfinite(f)&np.isfinite(s)&(s>0)
    t,f,s=t[use],f[use],s[use]
    assert len(t)>3600 and np.all(np.diff(t)>1e-9)
    return (t,f,s),block

def verify(work,out):
    inputs=[r.split() for r in (here/'pairs.txt').read_text().splitlines()]
    f=kernel(work/'fold.so')
    totals=[0,0,0]
    maxerr=[0.,0.]
    cases=[];targets=[]
    for left,right in zip(inputs[::2],inputs[1::2],strict=True):
        (obsA,ba),(obsB,bb)=fits(left),fits(right)
        tic=left[0]
        assert tic==right[0] and obsA[0][-1]<obsB[0][0]
        targets.append(dict(tic=tic,blocks=[ba,bb],rows=[len(obsA[0]),len(obsB[0])]))
        for ppm in (0,100,250,800,3000):
            for phase in ([0.,.25] if ppm else [0.]):
                p,h=2.317,2.4
                t=obsA[0][0]+p*phase
                signal=dict(center=t,period=p,hours=h,ppm=ppm)
                a,b=flatten(obsA,signal),flatten(obsB,signal)
                path=out/'pairs'/f'{tic}-{ppm}-{phase}.json'
                r=read(path)
                assert [r['tic'],r['ppm'],r['phase']]==[int(tic),ppm,phase] and not r['fullWorker'] and r['fap'] is None
                assert r['prepared']==identity(a) and [r['NA'],r['NB']]==[len(a[0]),len(b[0])]
                n=r['grid']['gridPoints']
                lo,hi=r['grid']['minimum'],r['grid']['maximum']
                scale=(math.log(hi)-math.log(lo))/(n-1)
                grid=np.array([hi*math.exp(-j*scale) for j in range(n)])
                grid[-1]=lo
                power,counts=solve(f,a,256,grid)
                totals[0]+=n;totals[1]+=int(counts.sum())
                for i,(x,y) in enumerate([(power.max(),r['power']),((power.max()-power.mean())/power.std(),r['sde'])]):
                    assert np.isclose(x,y,rtol=1e-10,atol=1e-17)
                    maxerr[i]=max(maxerr[i],float(abs(x-y)))
                assert len(r['nominees'])==12
                assert np.allclose(grid[np.argsort(-power,kind='stable')[:12]],r['nominees'],rtol=1e-13,atol=0)
                data=prepared(a)
                for trial,fit in zip(r['nominees']+[p],r['fits'],strict=True):
                    for mode in (0,1):
                        assert reference(data,trial,bool(mode))[0]==fit[mode]
                        totals[2]+=1
                assert r['indices']==[max(range(12),key=lambda j:r['fits'][j][i][0]) for i in range(2)]
                result={}
                for kind,x in r['diagnostics'].items():
                    if kind=='K':assert x['p']==r['nominees'][0]
                    else:
                        m=int(kind.startswith('circular'))
                        j=12 if kind.endswith('_fixed') else r['indices'][m]
                        z=r['fits'][j][m]
                        assert x['p']==(r['nominees']+[p])[j] and x['t']==a[0][0]+z[4] and x['h']==z[3]*24 and x['depth']==z[1]
                    hit=bool(abs(x['p']/p-1)<=.01 and abs(math.remainder(x['t']-t,x['p']))<=h/48) if ppm else None
                    assert x['hit']==hit
                    box=dict(periodDays=x['p'],epochBtjd=x['t'],durationHours=x['h'],depthPpm=x['depth']*1e6)
                    status=sector_check(b,box,x['B'])
                    assert x['repeat']==(status=='REPEATED' and x['B']['covered']>=3)
                    result[kind]=[hit,x['repeat'],status=='CONTROL_ALERT',x['vetoA'] and x['vetoB']]
                cases.append(dict(id=path.stem,ppm=ppm,phase=phase,sha256=H(raw(path)),methods=result))
        print(tic,'verified',file=sys.stderr)
    assert len(cases)==54 and len(list((out/'pairs').glob('*.json')))==54
    def summary(rows):
        return {k:[len(rows),sum(int(bool(q[0])) for q in values),sum(int(bool(q[0] and q[1])) for q in values),
            sum(int(bool(q[0] and q[1] and q[3])) for q in values),sum(int(q[2]) for q in values)]
            for k in cases[0]['methods'] for values in [[r['methods'][k] for r in rows]]}
    return dict(periods=totals[0],finite_windows=totals[1],jni_checks=totals[2],max_power_error=maxerr[0],
        max_sde_error=maxerr[1],targets=targets,order=['n','A_hit','A_hit_and_B_repeat','both_plus_morphology','control_alerts_any'],
        per_depth={ppm:summary([r for r in cases if r['ppm']==ppm]) for ppm in [100,250,800,3000]},
        all_injected=summary([r for r in cases if r['ppm']]),case_fields=['hit','repeat','control','passes_A_B_morphology'],cases=cases)
def factorial(work):
    raw_edges=read(work/'edge-raw.json')
    assert H(raw(work/'edge-raw.json'))==read(here.parent/'hunter-replay-741'/'EDGE.json')['raw_sha256']
    a0,b0=spoc(1),spoc(3)
    orig=flatten(b0,None)
    res=[]
    for i,r in enumerate(raw_edges['trials']):
        p=r['period'];center=r['center']
        b=flatten(b0,dict(period=p,center=center,hours=r['hours'],ppm=r['ppm']))
        m=[r[k]['fit'] for k in ('legacy','cyclic')]
        status={}
        for x,y,z in itertools.product((0,1),repeat=3):
            box=dict(periodDays=p,epochBtjd=a0[0][0]+m[x][4],durationHours=m[y][3]*24,depthPpm=m[z][1]*1e6)
            def hits(v):return [sector(v,box,q)[1] for q in (0,.25,.5,.75)]
            status[f'{x}{y}{z}']=[hits(b),hits(orig)]
        for k,key in [('legacy','000'),('cyclic','111')]:
            t=r[k]['B']
            assert status[key][0]==[t['supported']]+[q['hits'] for q in t['controls']]
        res.append(dict(case=i,tests=status))
    assert len(res)==32
    def count(tags):
        return {k:sum(max(r['tests'][k][tags][1:])>0 for r in res) for k in res[0]['tests']}
    gained=[r['case'] for r in res if not any(r['tests']['000'][0][1:]) and any(r['tests']['111'][0][1:])]
    lost=[r['case'] for r in res if any(r['tests']['000'][0][1:]) and not any(r['tests']['111'][0][1:])]
    return dict(keys='epoch duration depth, 0 historical 1 circular, B then pre-injection B, phase 0/25/50/75',
                injected=count(0),original=count(1),gained=gained,lost=lost,details=res)
if __name__=='__main__':
    work,out=map(Path,sys.argv[1:])
    for name,value in [('FACTORIAL',factorial(work)),('PAIRS',verify(work,out))]:
        (out/(name+'.json')).write_text(json.dumps(value,separators=(',',':'),allow_nan=False)+'\n')
