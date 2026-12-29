"""Exact all-zero extremum for heterogeneous marginals with independent blocks.
A conditional mathematical bound, not a Hunter calibration or a null certificate.
"""
from pathlib import Path
from fractions import Fraction as F
from decimal import Decimal as D, localcontext
from itertools import product
import hashlib,json,sys

def optimum(sizes, p):
    n=sum(sizes); burden=n*p
    assert 0<=p<=1 and all(s>0 for s in sizes)
    if p==0:return F(max(sizes)),F(1),0
    if p==1:return F(0),F(0),len(sizes)
    s=sorted(sizes,reverse=True); top=0
    for k,m in enumerate(s,1):
        top+=m; lam=(top-burden)/k
        if lam>=0 and lam<=m and (k==len(s) or lam>=s[k]):break
    else:raise AssertionError('no water level')
    q=[max(F(0),1-lam/m) for m in s]
    assert sum(m*x for m,x in zip(s,q))==burden
    # KKT: active derivative of log survival is -m/lambda;
    # inactive at zero has derivative -1 <= -m/lambda.
    assert all((m*(1-x)==lam if x>0 else m<=lam) for m,x in zip(s,q))
    survival=F(1)
    for x in q:survival*=1-x
    return lam,survival,sum(x>0 for x in q)

def capped_optimum(sizes,p,cap):
    n=sum(sizes); burden=n*p
    assert 0<=p<=cap<=1
    if p==cap:return (1-cap)**len(sizes)
    if p==0:return F(1)
    edges=sorted({F(0), *(F(m) for m in sizes), *(m*(1-cap) for m in sizes)})
    def contribution(lam):return sum(m*max(F(0),min(cap,1-lam/m)) for m in sizes)
    # monotone piecewise affine; locate crossing using exact rational arithmetic.
    a,b=0,len(edges)-1
    while b-a>1:
        k=(a+b)//2
        if contribution(edges[k])>=burden:a=k
        else:b=k
    lo,hi=edges[a],edges[b];v,w=contribution(lo),contribution(hi)
    assert v>=burden>=w and v>w
    lam=lo+(hi-lo)*(v-burden)/(v-w)
    q=[max(F(0),min(cap,1-lam/m)) for m in sizes]
    assert sum(m*x for m,x in zip(sizes,q))==burden
    # KKT including upper-bound active coordinates.
    assert all((m*(1-x)==lam if 0<x<cap else m<=lam if x==0 else m*(1-cap)>=lam) for m,x in zip(sizes,q))
    ans=F(1)
    for x in q:ans*=1-x
    return ans

def check_small():
    checks=0
    for sizes in product(range(1,5),repeat=3):
        for q in product([F(i,8) for i in range(9)],repeat=3):
            p=sum(m*x for m,x in zip(sizes,q))/sum(sizes)
            _,maximum,_=optimum(sizes,p)
            below=(1-q[0])*(1-q[1])*(1-q[2]);assert below<=maximum
            assert below<=capped_optimum(sizes,p,max(q))<=maximum
            checks+=1
    return checks

def fmt(f):
    with localcontext() as c:
        c.prec=45; return format(D(f.numerator)/D(f.denominator),'.18f')

def main(path):
    raw=path.read_bytes();assert hashlib.sha256(raw).hexdigest()=='bfd57ae75fe2e3088b81051dee01d6892d5233b2c72f1362cde36cc7a6bdebeb'
    data=json.loads(raw);st=[int(k) for k,v in data['block_size_histogram'].items() for _ in range(v)]
    n=sum(st);assert n==9978 and len(st)==517 and max(st)==164
    alpha=F(1,40);p=F(1,100);l,w,active=optimum(st,p)
    # Simple explicit witness, independent blocks, one nonzero star-level risk.
    one=1-n*p/max(st);assert w>=one>alpha
    # Exact rational bisection gives certified 2^-60 interval, no floating-point comparison.
    lo=F(0);hi=F(1)
    for _ in range(60):
        m=(lo+hi)/2
        if optimum(st,m)[1]>alpha:lo=m
        else:hi=m
    assert optimum(st,lo)[1]>alpha>=optimum(st,hi)[1]
    homogeneous=(1-p)**len(st)
    # Exactly same target-average risk, but different legitimate block-marginal model.
    assert homogeneous<alpha and w>alpha
    # How strong would an independently proven bound on every block's mean risk need to be?
    cl=p;ch=F(1)
    for _ in range(40):
        c=(cl+ch)/2
        if capped_optimum(st,p,c)<=alpha:cl=c
        else:ch=c
    assert capped_optimum(st,p,cl)<=alpha<capped_optimum(st,p,ch)
    result={'scope':'HETEROGENEOUS_BLOCK_RISK_CONDITIONAL_MATHEMATICAL_BOUND_ONLY','aggregate_sha256':hashlib.sha256(raw).hexdigest(),'blocks':len(st),'targets':n,'largest_block':max(st),'hypothetical_average_risk':'1/100','alpha':'1/40','uniform_risk_probability_all_zero':fmt(homogeneous),'single_largest_block_witness_probability_all_zero':fmt(one),'sharp_maximum_all_zero':fmt(w),'maximum_hypothetical_per_block_risk_cap_bracket':[fmt(cl),fmt(ch)],'maximum_hypothetical_per_block_risk_cap_exact_bracket':[str(cl),str(ch)],'water_level_exact':str(l),'active_blocks':active,'upper_endpoint_bracket':[fmt(lo),fmt(hi)],'upper_endpoint_exact_bracket':[str(lo),str(hi)],'exact_grid_checks':check_small(),'independent_nulls_certified':0,'actual_fap':None,'actual_fpp':None,'actual_nfpp':None,'protected_access':False}
    print(json.dumps(result,indent=2,sort_keys=True))
if __name__=='__main__':main(Path(sys.argv[1]))
