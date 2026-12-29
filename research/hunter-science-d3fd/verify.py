"""Cross-implementation checks on all 70 development scans including negative outcomes."""
import sys,json,math,collections
from pathlib import Path
import numpy as np
root=Path(__file__).resolve().parent
sys.path.insert(0,str(root.parent/'hunter-completion-8d86'))
from audit_pairs import fits,flatten,solve,kernel,prepared,identity,reference,sector_check,read,H,raw
if not __debug__:raise RuntimeError('Assertions required')
def verify(work,out):
    groups=collections.defaultdict(list)
    for line in (root/'public.txt').read_text().splitlines():
        row=line.split()
        obs,meta=fits(row[:4])
        assert meta==list(map(int,[row[1],*row[4:]]))
        groups[int(row[0])].append(obs)
    groups=sorted((t,d) for t,d in groups.items() if len(d)>=3)
    assert len(groups)==7
    f=kernel(work/'fold.so')
    totals=[0,0,0]
    maxerr=[0.,0.]
    cases=[]
    for j,(tic,curves) in enumerate(groups):
        p,h=1.83+.173*j,2.2
        phase=(.137+.211*j)%1
        t=curves[0][0][0]+p*phase
        for ppm in (0,50,100,150,250):
            sig=dict(center=t,period=p,hours=h,ppm=ppm)
            a1,a2,b=[flatten(obs,sig) for obs in (curves[0],curves[1],curves[-1])]
            for label,a in [('one',a1),('two',tuple(np.concatenate(x) for x in zip(a1,a2)))]:
                path=out/'multi'/f'{tic}-{ppm}-{label}.json'
                r=read(path)
                assert [r['tic'],r['ppm'],r['phase'],r['pInjected']]==[tic,ppm,phase,p]
                assert r['trueEpoch']==(t if ppm else None) and not r['fullWorker'] and r['fap'] is None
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
                    elif kind!='coherent':
                        m=int(kind.startswith('circular'))
                        idx=12 if kind.endswith('_fixed') else r['indices'][m]
                        z=r['fits'][idx][m]
                        assert x['p']==(r['nominees']+[p])[idx] and x['t']==a[0][0]+z[4] and x['h']==z[3]*24 and x['depth']==z[1]
                    hit=bool(abs(x['p']/p-1)<=.01 and abs(math.remainder(x['t']-t,x['p']))<=h/48) if ppm else None
                    assert x['hit']==hit
                    box=dict(periodDays=x['p'],epochBtjd=x['t'],durationHours=x['h'],depthPpm=x['depth']*1e6)
                    status=sector_check(b,box,x['B'])
                    assert x['repeat']==(status=='REPEATED' and x['B']['covered']>=3)
                    mid=t+round((r['bmid']-t)/p)*p
                    result[kind]=[hit,x['repeat'],status,x['vetoA'],x['vetoB'],round(abs(math.remainder(mid-x['t'],x['p']))*1440,4)]
                oracle=r['oracleBEvents']
                if ppm:
                    sector_check(b,dict(periodDays=p,epochBtjd=t,durationHours=h,depthPpm=ppm),oracle)
                cases.append(dict(id=path.stem,ppm=ppm,mode=label,sha256=H(raw(path)),methods=result,
                    period_in_top12=any(abs(q/p-1)<=.01 for q in r['nominees']),shadow=r['shadow']['state'],
                    known_template=[round(r[k]['weightedContrast'],5) for k in ('oracleA','oracleB')]+[oracle['covered'],oracle['supported'],oracle['control'],oracle['status']]))
        print(tic,'verified',file=sys.stderr,flush=True)
    assert len(cases)==len(list((out/'multi').glob('*.json')))==70
    def aggregate(rows):
        totals={}
        for name in ['K','JNI','circular','coherent','JNI_fixed','circular_fixed']:
            data=[r['methods'][name] for r in rows if name in r['methods']]
            totals[name]=[len(data),sum(bool(t[0]) for t in data),sum(bool(t[0] and t[1]) for t in data),
                sum(bool(t[0] and t[1] and t[3] and t[4]) for t in data),sum(t[2]=='CONTROL_ALERT' for t in data)]
        return dict(n=len(rows),top12=sum(r['period_in_top12'] for r in rows),methods=totals,
            oracle_B_repeats=sum(r['known_template'][-1]=='REPEATED' and r['known_template'][2]>=3 for r in rows),
            oracle_B_controls=sum(r['known_template'][-1]=='CONTROL_ALERT' for r in rows),
            shadow=collections.Counter(r['shadow'] for r in rows))
    return dict(periods=totals[0],finite_windows=totals[1],jni_checks=totals[2],max_power_error=maxerr[0],
        max_sde_error=maxerr[1],order=['available','hit','hit_and_repeat','both_plus_morphology','control_any'],
        per_depth={label:{d:aggregate([r for r in cases if r['mode']==label and (r['ppm']==d if d!='injected' else r['ppm']>0)])
          for d in (0,50,100,150,250,'injected')} for label in ('one','two')},
        method_fields=['hit','repeat','B_status','vetoA_pass','vetoB_pass','mid_B_offset_min'],
        template_fields=['weighted_A','weighted_B','B_covered','B_supported','B_control','B_status'],cases=cases)
if __name__=='__main__':print(json.dumps(verify(*map(Path,sys.argv[1:])),allow_nan=False,separators=(',',':')))
