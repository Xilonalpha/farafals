"""Repository-only admission check. No input arguments or target manifest reader.
Mixture calculations below are proposals on hypothetical COUNTS. No authorization path.
"""
from pathlib import Path
import math,sys,hashlib,json
from scipy.stats import beta,binom
if not __debug__:raise RuntimeError('Assertions required')
here=Path(__file__).resolve().parent
def pinned(path,sha):
    b=path.read_bytes()
    if hashlib.sha256(b).hexdigest()!=sha:raise ValueError(path.name)
    return b.decode()
def upper(x,n,alpha):
    if type(n)!=int or type(x)!=int or n<=0 or x<0 or x>n or not 0<alpha<1:raise ValueError('invalid count')
    if x==n:return 1.
    v=float(beta.isf(alpha,x+1,n-x))
    assert abs(binom.cdf(x,n,v)-alpha)<1e-10
    return v
def maximum_count(limit,n,alpha):
    if not 0<=limit<1:raise ValueError('limit')
    # CP upper bound <= limit iff P_limit(X<=x) <= alpha.
    x=int(binom.ppf(alpha,n,limit))
    if upper(x,n,alpha)>limit:x-=1
    assert x<0 or upper(x,n,alpha)<=limit
    assert upper(x+1,n,alpha)>limit
    return x
def alternative(suspect,total):
    # Independent error budgets and fixed-size, IID whole-block samples only.
    u=upper(suspect,total,.0125)
    limit=.01*(1-u)
    x=maximum_count(limit,12000,.0125)
    return dict(audit_suspect_or_unresolved=suspect,audit_size=total,prevalence_upper=u,
        maximum_mixed_exceedances=x if x>=0 else None,
        bound_at_maximum=upper(x,12000,.0125)/(1-u) if x>=0 else None,
        bound_if_one_more=upper(x+1,12000,.0125)/(1-u) if u<1 else None,
        power_if_mixed_rate_0_005=float(binom.cdf(x,12000,.005)))
def run():
    protocol='e623e9e8252f0477ac7b0094d38ae9e243d3c6a6834f1e84fc8d8010c9810075'
    raw=pinned(here.parents[1]/'repair_audit/planet_hunter/INDEPENDENT_VALIDATION_PROTOCOL_20261224.md',protocol)
    assert '70th-largest' in raw and '97.5%' in raw and '99 fails' in raw
    historical=pinned(here.parent/'terminal-calibration-criteria-20261225/REFERENCE-QUALIFICATION.md',
        'fdbfefcb6ba49890c8cb0445966e3fb98264ecc1bed9f2d5216b459c6e39147f')
    control=json.loads(pinned(here.parent/'hunter-completion-8d86/CONTROL.json',
        'c9708a292b78161ec58757d25c54c2cd5537b2e9f08d630575468a2e93f9c9cb'))
    assert control['protocol_sha256']==protocol and control['independent_qualified']==0
    assert '9,978 scoped development' in historical and '284-target' in historical
    assert sum([7,418,1598,5897,872,1208])==10000
    integrated=json.loads(pinned(here/'INTEGRATED.json','b1b27af468e0b9481458f69de40070e9a3af2a17f6f1fbd0a564028c16f3ef6a'))
    restart=json.loads(pinned(here/'RESTART_FIXED.json','9ad92ee218cee17be9b8f4cfb5cf259f0bf90fcc9b90fdb0256a2747cd95e2e9'))
    detector=json.loads(pinned(here/'DETECTOR.json','42478a9b34f3f98411261cdff13f5c53f77cf1cf19d200b38876c577fd3a59a4'))
    scale=json.loads(pinned(here/'SCALE.json','f61f9709acf5d5d3668f0d65d2df58de1c1f715e401ef9c62c31ec8a4c01fa0b'))
    full=integrated['readback']
    assert full['terminal_family_statistic'] is None and not full['full_worker']
    assert restart['terminal_family_statistic'] is None and not restart['calibration_eligible']
    assert not scale['calibration'] and detector['certified']==scale['qualified']==0
    diagnostics={}
    for length in ('90','360'):
        s=scale['summary'][length]
        diagnostics[length]={}
        for name,value in s.items():
            a,b,c=value['mean_crps']
            w,_,v=value['mean_span']
            diagnostics[length][name]=dict(outside=value['outside'],crps_change_scale_vs_last=c/a-1,
                width_ratio_scale_vs_last=v/w)
        assert s['variance']['outside']==[5,5,3] and s['variance']['mean_crps'][2]>s['variance']['mean_crps'][0]
    assert maximum_count(.01,12000,.025)==98
    for row in control['boundary_synthetic_only']:
        assert math.isclose(upper(row['exceedances'],12000,.025),row['cp_upper'],abs_tol=1e-12)
    cases=[alternative(k,500) for k in (0,5,50,250,450,499,500)]
    assert cases[-1]['maximum_mixed_exceedances'] is None
    for a,b in zip(cases,cases[1:]):
        assert a['prevalence_upper']<b['prevalence_upper']
        assert a['power_if_mixed_rate_0_005']>=b['power_if_mixed_rate_0_005']
    for args in ((1,0),(-1,500),(501,500),(True,500)):
        try:alternative(*args)
        except ValueError:continue
        raise AssertionError('bad audit admitted')
    # Under a continuous IID law the probability integral transform gives this
    # tail law for a threshold fixed at the 70th largest calibration maximum.
    return dict(protocol_sha256=protocol,reference_development=dict(n=10000,scoped_complete=9978,
            incomplete=22,priority_metadata_only=284,independently_certified=0),
        eligible_complete_calibration_maxima=0,required=10000,shortfall=10000,
        field=integrated['field_status'],endpoint=None,threshold=None,validation_exceedances=None,
        scale_transfer=diagnostics,accepted_surrogate=False,
        frozen_math_only=dict(order=70,expected_tail_if_iid_continuous=70/10001,
             probability_tail_above_cap_if_iid_continuous=float(beta.sf(.01,70,9931)),
             validation_n=12000,strictly_greater=True,at_most=98,upper98=upper(98,12000,.025),
             upper99=upper(99,12000,.025)),
        proposal_only_not_authorized=dict(assumption='IID mixed blocks, no false null audit classifications',
            counts_are_synthetic=True,cases=cases),
        gates=dict(A='incomplete',B='incomplete',C='closed',D='not_run',E='closed'),
        protected_opened=False,request_authorization=False)
if __name__=='__main__':
    if len(sys.argv)!=1:raise ValueError('No roster or arguments allowed')
    print(json.dumps(run(),allow_nan=False,indent=2))
