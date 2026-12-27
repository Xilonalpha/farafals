"""Verify every predeclared matched test independently of the JNI outputs."""
from pathlib import Path
import math
from statistics import median
import sys
import json
from physical import read, raw, H, spoc, flatten, identity, prepared, sector
from phase import reference

def sector_check(b,box,measured):
    covered,hits=sector(b,box,0)
    assert covered==measured['covered'] and hits==measured['supported']
    assert [c['percent'] for c in measured['controls']]==[25,50,75]
    cs=[]
    for c in measured['controls']:
        check=sector(b,box,c['percent']/100)
        assert check==(c['covered'],c['hits'])
        cs.append(check)
    control=max(x[1] for x in cs)
    status=('CONTROL_ALERT' if control else 'CONTROL_UNCOVERED' if min(x[0] for x in cs)==0 else
        'NOT_RECOVERED' if hits==0 else 'PARTIAL' if hits<covered else 'ONE_EVENT' if hits==1 else 'REPEATED')
    assert control==measured['control'] and status==measured['status']
    return status

def verify(work):
    results=read(work/'edge-raw.json')
    assert results['legacyAbi']==H(raw(work/'libastropy_bls.so'))==read(work/'clean'/'complete.json')['abi']
    assert results['cyclicAbi']==H(raw(work/'circular.so'))
    pair=spoc(1),spoc(3)
    plan=[(p,h,depth,x) for p,h in [(2.317,2.4),(4.731,3.2)] for depth in [800,3000]
          for x in [0,-.25,.25,-.75,.75,-1.25,1.25,None]]
    baseline=flatten(pair[1],None)
    out=[]
    for (p,h,depth,x),row in zip(plan,results['trials'],strict=True):
        assert (p,h,depth,x)==tuple(row[k] for k in ['period','hours','ppm','offset'])
        origin=pair[0][0][0]
        truth=origin+(p/4 if x is None else x*h/48)
        assert truth==row['center']
        sig=dict(period=p,center=truth,hours=h,ppm=depth)
        a,b=[flatten(ob,sig) for ob in pair]
        assert identity(a)==row['input']
        observed=dict(period=p,ppm=depth,offset=x)
        for tag in ['legacy','cyclic']:
            r=row[tag]
            fit,counts=reference(prepared(a),p,tag=='cyclic')
            assert fit==r['fit'], (p,h,depth,x,tag,fit,r['fit'])
            epoch=origin+fit[4]
            err=abs(math.remainder(epoch-truth,p))
            assert err*1440==r['timingMinutes'] and (err<=h/48)==r['hit']
            box=dict(periodDays=p,epochBtjd=epoch,durationHours=fit[3]*24,depthPpm=fit[1]*1e6)
            status=sector_check(b,box,r['B'])
            off=[c['percent'] for c in r['B']['controls'] if c['hits']>0]
            no_inj=[q for q in (25,50,75) if sector(baseline,box,q/100)[1]>0]
            observed[tag]=dict(score=fit[0],timing_minutes=err*1440,hit=r['hit'],B=status,
                signals=r['B']['supported'],covered=r['B']['covered'],alerts=off,
                post_hoc_original_B_alerts=no_inj)
        out.append(observed)
    def summary(rows):
        report=dict(trials=len(rows))
        for tag in ['legacy','cyclic']:
            report[tag]=dict(median_timing_minutes=median(x[tag]['timing_minutes'] for x in rows),
                             timing_hits=sum(x[tag]['hit'] for x in rows),
                             repeated=sum(x[tag]['B']=='REPEATED' for x in rows),
                             alert=sum(x[tag]['B']=='CONTROL_ALERT' for x in rows))
        report['changed_objective']=sum(not math.isclose(x['legacy']['score'],x['cyclic']['score'],
            abs_tol=1e-11,rel_tol=1e-10) for x in rows)
        report['timing_gains']=sum(x['cyclic']['hit'] and not x['legacy']['hit'] for x in rows)
        report['timing_losses']=sum(x['legacy']['hit'] and not x['cyclic']['hit'] for x in rows)
        report['B_gains']=sum(x['cyclic']['B']=='REPEATED' and x['legacy']['B']!='REPEATED' for x in rows)
        report['B_losses']=sum(x['legacy']['B']=='REPEATED' and x['cyclic']['B']!='REPEATED' for x in rows)
        return report
    return dict(scope='fixed injected period, one public host, no blind recovery, FAR or promotion',
                raw_sha256=H(raw(work/'edge-raw.json')),overall=summary(out),
                crossing=summary([x for x in out if x['offset'] is not None and abs(x['offset'])<1]),
                quarter_period=summary([x for x in out if x['offset'] is None]),records=out)

if __name__=='__main__':
    print(json.dumps(verify(Path(sys.argv[1])),indent=2,allow_nan=False))
