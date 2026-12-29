"""Numerical conditioning and convergence of frozen public model outputs only."""
import csv
import json
import math
import decimal
from pathlib import Path
from statistics import median

if not __debug__:
    raise RuntimeError("run without -O")
F=Path("repair_audit/planet_hunter/hunter-sensitivity-20261222/fpp-stability")
E=Path("research/fpp-evidence-convergence-results-20261225/RESULT.json")
ORDER='TP EB EBx2P PTP PEB PEBx2P STP SEB SEBx2P DTP DEB DEBx2P BTP BEB BEBx2P'.split()
PLANET={'TP','PTP','DTP'}
LABELS={'103633434':'planet','21744120':'planet','153742549':'EB','366517337':'EB'}

def partition(z):
    if (set(z)!=set(ORDER) or any(math.isnan(x) or x==math.inf for x in z.values())
            or max(z.values())==-math.inf):
        raise ValueError('missing or nonphysical evidence')
    # Centre before partitioning. Avoid subtracting a rounded probability from 1.
    m=max(z.values())
    def group(planet):
        a=[x-m for k,x in z.items() if (k in PLANET)==planet]
        top=max(a)
        if top==-math.inf: raise ValueError('unresolved zero-support partition')
        return top+math.log(math.fsum(math.exp(v-top) for v in a))
    p,f=group(True),group(False)
    def softplus(x): return max(x,0.)+math.log1p(math.exp(-abs(x)))
    return -softplus(p-f), -softplus(f-p)

def decimal_check(z):
    with decimal.localcontext() as ctx:
        ctx.prec=85
        ctx.Emin=-999999999
        ctx.Emax=999999999
        w={k:(decimal.Decimal(x)-decimal.Decimal(max(z.values()))).exp() for k,x in z.items()}
        return [float((sum(v for k,v in w.items() if (k in PLANET)==planet)/sum(w.values())).ln())
                for planet in [False,True]]

def read_arm(tic,n,seed):
    rows=list(csv.DictReader((F/tic/f'scenarios-{n}-{seed}.csv').read_text().splitlines()))
    weights=list(csv.DictReader((F/tic/f'weights-{n}-{seed}.tsv').read_text().splitlines(),delimiter='\t'))
    assert [r['scenario'] for r in rows]==ORDER and len(weights)==len(rows)
    assert all(r['ID']==tic for r in rows)
    z={r['scenario']:float(r['lnZ']) for r in rows}
    for k,w in zip(ORDER,weights,strict=True):
        assert int(w['N'])==n and int(w['nan'])==int(w['posinf'])==0 and float(w['lnZ'])==z[k]
        assert int(w['finite'])+int(w['neginf'])==n
    lf,lp=partition(z)
    delta=max(abs(x-y) for x,y in zip((lf,lp),decimal_check(z),strict=True))
    assert delta<1e-7
    winner=max(z,key=z.get)
    # Largest contribution of an individual draw to the *pooled* evidence in each class.
    # This can expose a brittle ratio even with a well sampled denominator.
    def leverage(planet):
        top=max(v for k,v in z.items() if (k in PLANET)==planet)
        mass=[(math.exp(z[k]-top),float(w['max_weight']),float(w['ESS']))
              for k,w in zip(ORDER,weights,strict=True) if (k in PLANET)==planet and w['max_weight']]
        denom=math.fsum(t[0] for t in mass)
        return max(v*peak for v,peak,_ in mass)/denom
    return dict(n=n,seed=seed,log_ratio=lf-lp,decimal_error=delta,winner=winner,
                winner_ess=float(weights[ORDER.index(winner)]['ESS']),
                dominant_false_draw=leverage(False),dominant_planet_draw=leverage(True),
                scenarios_without_support=sum(w['finite']=='0' for w in weights))

def recompute():
    data=json.loads(E.read_text())
    seeds=data['independent_seed_pairs']
    assert len({s['seed'] for s in seeds})==len(seeds)==4
    assert all(s['prefixes']==[10000,50000,100000] and s['scenario_order']==ORDER for s in seeds)
    summary={}
    for arm in ['legacy','unobserved']:
        results=[]
        for i,k in enumerate(ORDER):
            x=[s[arm][i] for s in seeds]
            last=[v[-1] for v in x]
            drift=[abs(v[-2][0]-v[-1][0]) for v in x]
            values=[a[0] for a in last]
            bad=dict(ess=sum(a[2]<100 for a in last),mcse=sum(a[3]>.10 for a in last),
                     peak=sum(a[4]>.05 for a in last),top10=sum(a[5]>.25 for a in last),
                     prefix=sum(a>math.log(1.25) for a in drift),spread=int(max(values)-min(values)>math.log(2)))
            passed=not any(bad.values())
            old=data['summary'][arm][i]
            assert old['scenario']==k and old['numerically_stable_under_prespecified_diagnostics']==passed
            results.append(dict(scenario=k,pass_all=passed,failed_counts=bad))
        summary[arm]=dict(stable=[r['scenario'] for r in results if r['pass_all']],results=results)
    paired=[]
    for k in ('EB','PEB','SEB','DEB','BEB'):
        i=ORDER.index(k)
        delta=[s['unobserved'][i][-1][0]-s['legacy'][i][-1][0] for s in seeds]
        if all(k in summary[arm]['stable'] for arm in summary) and max(delta)-min(delta)<=math.log(2):
            paired.append(k)
    return dict(arms=summary,paired_pass=paired)

def run():
    panel={}
    for tic,label in LABELS.items():
        rows=[read_arm(tic,n,seed) for n in (10000,100000) for seed in (93731,93732)]
        x,y=rows[-2:]
        panel[tic]=dict(external_label=label,arms=rows,
            full_draw_seed_gap_log10_odds=abs(x['log_ratio']-y['log_ratio'])/math.log(10),
            winner_changed=x['winner']!=y['winner'], classes_at_full_budget_match_label=
            all(('EB' if t['log_ratio']>0 else 'planet')==label for t in [x,y]))
    return dict(scope='archived numerical sensitivity only',panel=panel,
        convergence=recompute(),calibrated_fpp=None,calibrated_nfpp=None)

if __name__=='__main__': print(json.dumps(run(),indent=2,allow_nan=False))
