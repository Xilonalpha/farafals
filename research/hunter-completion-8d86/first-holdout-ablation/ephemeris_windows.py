"""Exact decimal interval geometry; archived development data, not a transit validation."""
from pathlib import Path
from fractions import Fraction
import sys,hashlib,json,math,statistics
p=Path(__file__).resolve().parent
plan=(p/'EPHEMERIS_PLAN.json').read_bytes();assert hashlib.sha256(plan).hexdigest()=='730ab0d53b4028420a9257e7af9496b41027ae90dd81aaf7aa8adeea9c59ccb1'
a=Path(sys.argv[1]).resolve(); ref=Path(sys.argv[2]).resolve();arc=Path(sys.argv[3]).resolve();source=a.read_text();end=source.index('diags["score_geometry_join_by_side"]=');end=source.index('\n',end)
argv=sys.argv;sys.argv=[str(a),'--reference-dir',str(ref),'--archive',str(arc)]
ns={'__file__':str(a),'__name__':'__main__'};exec(compile(source[:end],str(a),'exec'),ns);sys.argv=argv
A,B=ns['A'],ns['B'];assert len(A)==len(B)==9978 and set(A)==set(B) and ns['file_count']==3344 and ns['seal_count']==836 and not ns['mismatches']
S={t for t in A if A[t]['qualifiesA']=='true'};assert len(S)==38
C={t for t in S if B[t]['firstFailure']=='B_PARTIAL' and B[t]['BfixedStatus']=='PARTIAL' and int(B[t]['Bcovered'])>=3 and 0<int(B[t]['Bsupported'])<int(B[t]['Bcovered']) and B[t]['BcontrolCoverage']=='true' and int(B[t]['Bcontrol'])==0};assert len(C)==6

def val(s):
    try:return Fraction(s)
    except (ValueError,TypeError,ZeroDivisionError):return None

def intervals(period,epoch,hours,start,end):
    if None in (period,epoch,hours,start,end) or not (period>0 and 0<hours<24*period and end>start):return None
    h=hours/48;lo=math.floor((start-epoch-h)/period);hi=math.ceil((end-epoch+h)/period)
    if hi-lo>10000:raise ValueError('unexpected ephemeris interval count; no silent truncation')
    out=[]
    for i in range(lo,hi+1):
        c=epoch+i*period;left=max(start,c-h);right=min(end,c+h)
        if right>left:out.append((left,right))
    assert all(out[i][1]<=out[i+1][0] for i in range(len(out)-1))
    return out

def geom(a,b):
    start,end=map(val,(a['startB'],a['endB']));ap,ae,ah=map(val,(b['AfitP'],b['Aepoch'],b['Ahours']));bp,be,bh=map(val,(b['BblindP'],b['BblindEpoch'],b['BblindHours']))
    for old,new in zip(map(val,(a['fitP'],a['fitT0'],a['fitHours'])),(ap,ae,ah)):assert old==new
    if b['BblindState']!='SIGNIFICANT_TRANSIT':return None
    x=intervals(ap,ae,ah,start,end);y=intervals(bp,be,bh,start,end)
    if x is None or y is None:return None
    pairs=[(i,j,min(r,s)-max(l,t)) for i,(l,r) in enumerate(x) for j,(t,s) in enumerate(y) if min(r,s)>max(l,t)]
    dx=sum((r-l for l,r in x),Fraction());dy=sum((r-l for l,r in y),Fraction());inter=sum((d for _,_,d in pairs),Fraction())
    assert 0<=inter<=min(dx,dy)
    # independent interval sweep reproducibility, exact arithmetic on the stored decimal strings
    events=sorted(set(z for q in x+y for z in q));sw=Fraction()
    for l,r in zip(events,events[1:]):
        mid=(l+r)/2
        if any(s<=mid<t for s,t in x) and any(s<=mid<t for s,t in y):sw+=r-l
    assert sw==inter
    return {'a':len(x),'b':len(y),'ap':len({i for i,_,_ in pairs}),'bp':len({j for _,j,_ in pairs}),'intersection':inter,'jaccard':inter/(dx+dy-inter) if dx+dy-inter else None,'afrac':inter/dx if dx else None,'bfrac':inter/dy if dy else None}
G={t:geom(A[t],B[t]) for t in S}
sets={'all_A_qualified':S,'B_blind_qualified':{t for t in S if B[t]['BblindQualified']=='true'},'clean_B_partial':C,'clean_B_partial_blind_qualified':{t for t in C if B[t]['BblindQualified']=='true'}}
assert list(map(len,sets.values()))==[38,16,6,5]

def summary(xs):
    v=[x for x in xs if x is not None];return {'n':len(v),'missing':len(xs)-len(v),'min':float(min(v)) if v else None,'median':float(statistics.median(v)) if v else None,'max':float(max(v)) if v else None}
result={'scope':'HISTORICAL_A_B_PREDICTED_WINDOW_HULL_GEOMETRY_NOT_OBSERVED_SUPPORT_NOT_FAP','plan_sha256':hashlib.sha256(plan).hexdigest(),'input_parser_sha256':hashlib.sha256(source.encode()).hexdigest(),'protected_access':False,'actual_fap':None,'qualified_nulls':0,'groups':{}}
for lab,S0 in sets.items():
    g=[G[t] for t in S0 if G[t] is not None]
    result['groups'][lab]={'n':len(S0),'valid_significant_B_fit':len(g),'unknown_or_unfit':len(S0)-len(g),'zero_overlap':sum(x['intersection']==0 for x in g),'all_A_windows_overlap':sum(x['ap']==x['a'] and x['a']>0 for x in g),'all_B_windows_overlap':sum(x['bp']==x['b'] and x['b']>0 for x in g),'A_window_count':sum(x['a'] for x in g),'A_window_overlap_count':sum(x['ap'] for x in g),'B_window_count':sum(x['b'] for x in g),'B_window_overlap_count':sum(x['bp'] for x in g),'Jaccard':summary([x['jaccard'] for x in g]),'A_time_fraction_overlap':summary([x['afrac'] for x in g]),'B_time_fraction_overlap':summary([x['bfrac'] for x in g])}
print(json.dumps(result,sort_keys=True,indent=2))
