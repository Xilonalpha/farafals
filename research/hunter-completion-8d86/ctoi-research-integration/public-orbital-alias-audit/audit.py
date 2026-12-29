#!/usr/bin/env python3
from pathlib import Path
import csv,re,json,hashlib,collections,decimal,itertools
D=decimal.Decimal; decimal.getcontext().prec=60
p=Path(__file__).resolve().parent; plan=json.loads((p/'PLAN.json').read_text())
def norm(s,prefix):return s.strip().removeprefix(prefix+' ').strip()
def val(x):
    try:
        v=D(x)
        return v if v.is_finite() and v>0 else None
    except decimal.InvalidOperation:return None
def rows(f):
    b=(p.parent/f).read_bytes();assert hashlib.sha256(b).hexdigest()==plan['sources'][f]
    return list(csv.DictReader((p.parent/f).open()))
ct,t=rows('ctois.csv'),rows('tois.csv')
toi=collections.defaultdict(list)
for r in t:toi[(r['TIC ID'],norm(r['TOI'],'TOI'))].append(r)
count=collections.Counter(); ratios=[(1,1),(2,1),(1,2),(3,1),(1,3)]; nominal=[];best=[]; all_overlaps=collections.Counter()
for c in ct:
    tid=c['TIC ID']; cid=norm(c['CTOI'],'TIC');prom=norm(c['Promoted to TOI'],'TOI')
    matches=[r for r in toi[(tid,prom)] if norm(r['Previous CTOI'],'TIC')==cid]
    if not matches:continue
    assert len(matches)==1
    count['reciprocal_public_pairs']+=1
    r=matches[0]
    a,b=val(c['Period (days)']),val(r['Period (days)'])
    if a is None or b is None:count['period_missing_or_invalid']+=1;continue
    count['both_periods_positive']+=1
    if a==b:count['nominal_period_exactly_equal']+=1
    nominal.append(abs(a-b)/max(a,b))
    # Compare exact scaled values using rational ratios. No empirical cutoff.
    n,d=min(ratios,key=lambda q: abs(a*q[1]-b*q[0])/max(a*q[1],b*q[0]))
    best.append((n,d))
    e1,e2=val(c['Period (days) Error']),val(r['Period (days) err'])
    if e1 is None or e2 is None or a-e1<=0 or b-e2<=0:count['reported_interval_incomplete']+=1;continue
    count['two_positive_reported_error_intervals']+=1
    overlap=[]
    for n,d in ratios:
        if max((a-e1)*d,(b-e2)*n)<=min((a+e1)*d,(b+e2)*n):overlap.append((n,d));all_overlaps[f'{n}:{d}']+=1
    if not overlap: count['no_overlap_among_five_reported_intervals']+=1
    elif (1,1) not in overlap:count['harmonic_interval_overlap_only']+=1
    if (1,1) in overlap:count['direct_reported_interval_overlap']+=1
    if len(overlap)>1:count['multiple_reported_interval_overlaps']+=1
s={'counts':dict(sorted(count.items())),'nearest_nominal_scaled_ratio_counts':{f'{n}:{d}':best.count((n,d)) for n,d in ratios},'reported_interval_overlap_counts':dict(sorted(all_overlaps.items())),'nominal_direct_relative_difference':{'median':str(sorted(nominal)[len(nominal)//2]),'max':str(max(nominal))},'can_certify_orbital_identity':0,'protected_access':False,'scope':plan['scope']}
assert count['reciprocal_public_pairs']==830
print(json.dumps(s,sort_keys=True,indent=2))
