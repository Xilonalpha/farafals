"""Sharp worst-case all-zero event probability under a hypothesized edge
dependency graph. Exact combinatorics only; NOT a Hunter null calibration.

Public aggregate geometry is pinned; target membership/photometry not read.
The graph assumption is hypothetical and unverified, not imposed on science.
"""
from pathlib import Path
from fractions import Fraction as F
from decimal import Decimal as D, localcontext
import hashlib, itertools as it, json, sys

def matching(es):
    return max((len(t) for r in range(len(es)+1) for t in it.combinations(es,r)
                if len({v for e in t for v in e})==2*r),default=0)

def covers(es, vertices):
    for c in range(len(vertices)+1):
        cs=[set(t) for t in it.combinations(vertices,c)
            if all(set(e)&set(t) for e in es)]
        if cs:return cs
    raise AssertionError('no cover')

def rational_masses(k, p):
    for bits in it.product((0,1),repeat=k):
        w=sum(bits)
        yield bits,p**w*(1-p)**(k-w)

def validate_small():
    p=F(2,7)
    vertices=tuple(range(6)); all_edges=list(it.product(range(3),range(3,6)))
    gcount=ccount=matchsets=masschecks=0
    for bitmask in range(1<<len(all_edges)):
        es=[e for i,e in enumerate(all_edges) if bitmask>>i&1]
        a=matching(es); cs=covers(es,vertices); assert len(cs[0])==a
        gcount+=1
        for c in cs:
            cv=sorted(c)
            # Every edge is assigned a cover endpoint using a deterministic tie break.
            assigns=[min(set(e)&c) for e in es]
            assert set(assigns)==c
            # Verify all disjoint-edge subsets use distinct independent latents.
            independent=[]
            for n in range(a+1):
                for I in it.combinations(range(len(es)),n):
                    if len({v for i in I for v in es[i]})!=2*n:continue
                    assert len({assigns[i] for i in I})==n
                    independent.append(I)
                    matchsets+=1
            probs={};zero=F(0); marginal=[F(0)]*len(es)
            for bits,mass in rational_masses(a,p):
                xs=tuple(bits[cv.index(v)] for v in assigns)
                if not any(xs):zero+=mass
                for i,x in enumerate(xs):marginal[i]+=mass*x
                for I in independent:
                    t=tuple(xs[i] for i in I)
                    probs[I,t]=probs.get((I,t),F(0))+mass
            assert zero==(1-p)**a and all(x==p for x in marginal)
            for I in independent:
                for t in it.product((0,1),repeat=len(I)):
                    assert probs[I,t]==p**sum(t)*(1-p)**(len(t)-sum(t))
                    masschecks+=1
            ccount+=1
    # Parallel targets sharing the same two detector vertices add no independent copy.
    es=[(0,3),(0,3),(1,4),(1,4),(1,4)]
    assert matching(es)==2
    assert len(covers(es,vertices)[0])==2
    return dict(graphs=gcount,minimum_covers=ccount,independent_subset_checks=matchsets,
                exact_joint_bernoulli_mass_checks=masschecks,parallel_edge_check=True)

EXPECTED_SHA = '1332236f9b8560f70e94924cd165f8abe4c57eb2a9c47b02bef287afcafe2c00'

def main(path):
    b=path.read_bytes();sha=hashlib.sha256(b).hexdigest()
    # The pinned digest is the exact prior aggregate from the geometry audit, verified below.
    assert sha==EXPECTED_SHA
    x=json.loads(b);assert x['cover_verified_every_edge'] and x['vertex_sets_disjoint']
    m=x['maximum_detector_disjoint_pairs'];assert m==x['equal_size_minimum_vertex_cover']==233
    assert x['reference_pairs']==9978 and x['certified_independent_nulls']==0
    p=F(1,100);alpha=F(1,40)
    prob=(1-p)**m
    assert prob>alpha
    # Exact rational comparison; Decimal only for presentation.
    with localcontext() as ctx:
        ctx.prec=60
        fmt=lambda f:format(D(f.numerator)/D(f.denominator),'.18f')
        upper=1-(D(alpha.numerator)/D(alpha.denominator))**(D(1)/D(m))
        n=1
        while (1-p)**n>alpha:n+=1
        assert n==368
        result={
          'scope':'SHARP_HYPOTHETICAL_DEPENDENCY_GRAPH_ZERO_EVENT_BOUND_NOT_CALIBRATION',
          'assumption':'Common marginal Bernoulli exceedance p and independence for collections of edges with no shared vertices. Not demonstrated for Hunter.',
          'reference_aggregate_sha256':sha,'archived_scoped_pairs':x['reference_pairs'],
          'matching_equals_minimum_cover':m,'hypothetical_p':str(p),'alpha':str(alpha),
          'sharp_worst_case_probability_all_zero':fmt(prob),
          'exact_comparison_probability_exceeds_alpha':prob>alpha,
          'best_nonrandomized_all_zero_one_sided_upper_bound':format(upper,'.18f'),
          'maximum_randomized_rejection_probability_at_zero':fmt(alpha/prob),
          'min_disjoint_independent_units_for_one_percent_zero_event_bound':n,
          'finite_exact_verification':validate_small(),'actual_certified_null_units':0,
          'actual_fap':None,'protected_access':False,'protocol_changed':False}
    print(json.dumps(result,indent=2))
if __name__=='__main__':
    main(Path(sys.argv[1]))
