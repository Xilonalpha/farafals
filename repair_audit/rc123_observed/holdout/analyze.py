"""Descriptive recovery and FP response, never a planet probability."""
from collections import Counter
import json, math
data=[json.loads(line) for line in open('observed.jsonl')]
records=[p for p in map(str.split,open('kotlin.txt')) if p]
assert len(records)==len({p[0] for p in records}), 'Duplicate Kotlin product'
measured={p[0]:p[1:] for p in records}
assert set(measured)=={r['file'] for r in data}, 'Product manifest mismatch'
assert len(data)==len({r['tic_id'] for r in data})==120
for fp in (False,True):
    c=Counter()
    for r in data:
        if ('toi' in r)!=fp:continue
        c['selected']+=1
        if 'error' in r: c['reader_error']+=1;continue
        t=measured[r['file']]
        if t==['INVALID']:c['parser_rejected']+=1;continue
        assert int(t[0])==int(r['tic_id'].split()[1]) and int(t[1])==int(r['file'].split('-')[1][1:]) and abs(float(t[2])-120)<.5
        c['read']+=1
        c['same_row_count']+=int(int(t[3])==r['n'])
        c['astropy_within_1pct']+=int(r['relative_error']<=.01)
        if t[6]=='SIGNIFICANT_TRANSIT':
            c['significant']+=1
            q=float(t[4])/r['pl_orbper']
            if abs(q-1)<=.01: c['within_1pct']+=1
            elif abs(q*2-1)<=.01 or abs(q/2-1)<=.01: c['half_or_double']+=1
            else:c['other_period']+=1
    print('TOI FP' if fp else 'pscomppars',dict(c))
    for metric in ('significant','within_1pct'):
        # Report intention-to-evaluate denominator, including failed reads.
        n=c['selected']
        if not n: continue
        p=c[metric]/n
        z=1.959963984540054
        mid=p+z*z/(2*n)
        half=z*math.sqrt(p*(1-p)/n+z*z/(4*n*n))
        print(metric, 'descriptive Wilson 95% (all selected targets)', [round((mid+s*half)/(1+z*z/n),4) for s in [-1,1]])
