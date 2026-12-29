"""Only TIC 388104525 and TCE fits ending before sector 4."""
import sys,json,collections,math
from pathlib import Path
import numpy as np
from clock import here,last,read,H,inputs,transform,fit,evaluate
from detector import raw,fits
if not __debug__:raise RuntimeError('Assertions required')
def run(out,ref):
    snapshot=out/'final/integrated-data.json'
    decision=out/'final/integrated/388104525-resume/decision.json'
    verified=read(here/'INTEGRATED.json')['readback']
    assert H(raw(snapshot))==verified['catalog_snapshot'] and H(raw(decision))==verified['decision']
    dv=read(snapshot)['dv']
    r,=read(decision)['results']
    original,=[row for row in read(here/'LOSSES.json')['noise'] if row['tic']=='388104525']
    a,b=[line.split() for line in (last/'pairs.txt').read_text().splitlines() if line.startswith('388104525 ')]
    start=float(fits(b)[0][0][0])
    data=collections.defaultdict(list)
    for line in (out/'innovations.txt').read_text().splitlines():
        word,*terms=line.split()
        if word=='HOST':tic=terms[0]
        if word=='SERIES':lane=terms[0]
        if word=='INNOV' and tic=='388104525' and (lane=='A' or ref):data[lane].append(list(map(float,terms)))
    selected={q['url'] for q in r['tceMatches'] if q['catalogFitPredatesHoldout']}
    headers=[]
    for url,value in dv.items():
        rec=json.loads(value)
        if 'DV Data Header' not in rec:continue
        h=rec['DV Data Header']
        assert h['TICID']==388104525 and h['TIMESYS']=='TDB' and h['BJDREFI']==2457000 and h['BJDREFF']==0
        if h['TSTOP']<start:
            assert url in selected
            entry,=[s for s in r['tceMatches'] if s['url']==url]
            assert H(value.encode())==entry['sha256']
            assert [entry[k] for k in ('periodDays','epochBtjd','durationHours')]==[h[k] for k in ('TPERIOD','TEPOCH','TDUR')]
            headers.append(h)
    assert len(set(q['SECTORS'] for q in headers))==len(selected)==5
    lines=[]
    records=[]
    for h in sorted(headers,key=lambda x:x['SECTORS']):
        for mode in ('duration','full'):
            key='388104525-'+h['SECTORS']+'-'+mode
            clock=dict(original,hours=h['TDUR'])
            if mode=='full':clock.update(period=h['TPERIOD'],epoch=h['TEPOCH'])
            A,base=inputs(clock,data['A'],a)
            p=fit(base)
            t,s,y,x=A
            corrected=y-p[0]*x
            lines.extend(f'{key} {ta} {sig} {f} {d}\n' for ta,sig,f,d in zip(t,s,y,corrected,strict=True))
            if ref is None:continue
            control,new=ref['A'][key]
            assert control==read(here/'NOISE.json')['A']['388104525'][0]
            updated=transform(*A,new[:3])
            residual=updated[0]-p[0]*updated[1]
            assert abs(-.5*(residual@residual+updated[4]+len(residual)*math.log(2*math.pi))-new[3])<1e-7
            d,info=fit(updated)
            B,baseline=inputs(clock,data['B'],b)
            prediction=transform(*B,new[:3])
            m=evaluate(prediction,d,info)
            z=(prediction[0]-d*prediction[1])/np.sqrt(prediction[2]+prediction[1]**2/info)
            valid=np.diff(B[0])<2*np.median(np.diff(B[0]))
            m.update(btjd=float(B[0][m.pop('index')]),lag1=float(np.corrcoef(z[:-1][valid],z[1:][valid])[0,1]))
            records.append(dict(key=key,TSTOP=h['TSTOP'],mode=mode,duration=h['TDUR'],period=clock['period'],
                epoch=clock['epoch'],boundary=new[-2],depth_ppm=d*1e6,**m))
    text=''.join(lines)
    if ref is None:return text
    assert H(text.encode())==ref['trainingSha256'] and len(records)==10
    ranges={}
    for mode in ('duration','full'):
        group=[q for q in records if q['mode']==mode]
        ranges[mode]={k:[min(a[k] for a in group),max(a[k] for a in group)] for k in
            ('energy','extreme','lag1','log_density_per_df','depth_ppm')}
    return json.dumps(dict(scope='Post hoc diagnostic of a known signal, zero new nulls',
        B_start=start,ranges=ranges,cases=records),indent=2,allow_nan=False)+'\n'
if __name__=='__main__':sys.stdout.write(run(Path(sys.argv[1]),None if sys.argv[2]=='train' else read(Path(sys.argv[2]))))
