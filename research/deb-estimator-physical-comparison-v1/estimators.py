"""Research-only bounded evidence estimator adapters; never invokes astronomy or network itself."""
from pathlib import Path
import base64,csv,hashlib,io,importlib.util,importlib.metadata,inspect,json,math,os,resource,sys,time,warnings,zipfile
import numpy as np
import scipy
from scipy import special as sp
from scipy.cluster.vq import kmeans2,ClusterError

BUDGET=32768
METHODS=("adaptive_defensive_is","smc","dynesty")
ARMS=("LEGACY_REFERENCE","UNOBSERVED_SECONDARY_INPUT")
WHEEL_SHA="ff7d1e13d07c86d82a98bb3f3415cc593f32e6b9eada0bbb27c8fe6e7339311b"
WHEEL_SIZE=110847
BASELINE_SHA="5898a76ef18bdeb1bb83b7c873acbb8dfa698eb5b8047faff62be52e61d44dc8"
_VERIFIED_DYNESTY=None
_WHEEL_FD=None

def replicate_seed(method,rep):
    if method not in METHODS or type(rep)!=int or not 0<=rep<4: raise ValueError("unregistered method/replicate")
    return [20261225,0x444542,0x5631,METHODS.index(method),rep]

def load_verified_dynesty_wheel(wheel_bytes):
    """Reuse the pinned verified wheel protocol, no download; keep file descriptor alive."""
    global _VERIFIED_DYNESTY,_WHEEL_FD
    if len(wheel_bytes)!=WHEEL_SIZE or hashlib.sha256(wheel_bytes).hexdigest()!=WHEEL_SHA:raise ValueError("DYNESTY_WHEEL_PIN_MISMATCH")
    if _VERIFIED_DYNESTY is not None:return _VERIFIED_DYNESTY
    if "dynesty" in sys.modules:raise ValueError("DYNESTY_ALREADY_IMPORTED_UNVERIFIED")
    with zipfile.ZipFile(io.BytesIO(wheel_bytes)) as z:
        record="dynesty-3.2.0.dist-info/RECORD"
        names=z.namelist()
        if len(set(names))!=len(names):raise ValueError("DUPLICATE_WHEEL_MEMBER")
        members={n for n in names if not n.endswith("/")}
        records=list(csv.reader(io.StringIO(z.read(record).decode())))
        if len(records)!=len(members) or {r[0] for r in records}!=members:raise ValueError("WHEEL_RECORD_INCOMPLETE")
        for path,h,size in records:
            if path==record:
                if h or size:raise ValueError("BAD_RECORD_SELF_ENTRY")
                continue
            algo,expected=h.split("=",1)
            data=z.read(path)
            if algo!="sha256" or len(data)!=int(size) or base64.urlsafe_b64encode(hashlib.sha256(data).digest()).decode().rstrip("=")!=expected:
                raise ValueError("WHEEL_MEMBER_HASH_MISMATCH")
    fd=os.memfd_create("dynesty-3.2.0.whl")
    try:
        # os.write may be partial; verify exact byte content in the anonymous file.
        view=memoryview(wheel_bytes)
        while view:
            n=os.write(fd,view)
            if n<=0:raise OSError("WHEEL_WRITE_INCOMPLETE")
            view=view[n:]
        path=f"/proc/self/fd/{fd}"
        sys.path.insert(0,path)
        try:
            if importlib.metadata.version("dynesty")!="3.2.0":raise ValueError("WRONG_DYNESTY_VERSION")
            import dynesty
            if dynesty.__version__!="3.2.0" or not str(dynesty.__file__).startswith(path+"/"):
                raise ValueError("DYNESTY_ORIGIN_MISMATCH")
        except BaseException:
            sys.path.remove(path)
            raise
        _WHEEL_FD=fd
        _VERIFIED_DYNESTY=dynesty
        return dynesty
    except BaseException:
        os.close(fd)
        raise

def _baseline():
    path=Path(__file__).resolve().parent.parent/"deb-estimator-known-integral-benchmarks-20261225"/"annealed-smc-direct-ns.py"
    if hashlib.sha256(path.read_bytes()).hexdigest()!=BASELINE_SHA:raise ValueError("SMC_BASELINE_PIN_MISMATCH")
    spec=importlib.util.spec_from_file_location("_pinned_smc_baseline",path)
    m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m);return m

class BudgetExhausted(BaseException):pass
class Counter:
    def __init__(self,evaluator,method,budget):
        self.evaluator=evaluator;self.method=method;self.budget=budget
        self.n=0;self.finite=0;self.zeros=0;self.completed=0;self.callback_calls=0
        self.stage="initial";self.stage_calls={};self.invalid_input_rows=0;self.invalid_output_rows=0
        self.blocked_requests=0
    def __call__(self,u):
        x=np.asarray(u,dtype=np.float64)
        if x.ndim!=2 or x.shape[1]!=5 or len(x)==0:raise ValueError("INVALID_UNIT_CUBE_SHAPE")
        n=len(x)
        if self.n+n>self.budget:
            self.blocked_requests+=n;raise BudgetExhausted()
        if not np.all(np.isfinite(x)) or np.any(x<0) or np.any(x>=1):
            self.invalid_input_rows+=int(np.sum(~np.all(np.isfinite(x)&(x>=0)&(x<1),axis=1)))
            raise ValueError("INVALID_UNIT_CUBE_INPUT")
        stage=("initial" if self.n==0 else "mutation") if self.method=="smc" else self.stage
        self.n+=n;self.callback_calls+=1;self.stage_calls[stage]=self.stage_calls.get(stage,0)+n
        # Count every issued physical-integrand row, even if evaluator throws or returns invalid.
        y=np.asarray(self.evaluator(x),dtype=np.float64)
        if y.shape!=(n,):raise ValueError("INVALID_LOG_KERNEL_SHAPE")
        valid=np.isfinite(y)|np.isneginf(y)
        self.invalid_output_rows+=int(np.sum(~valid))
        if not np.all(valid):raise ValueError("INVALID_LOG_KERNEL_VALUE")
        self.completed+=n;self.finite+=int(np.isfinite(y).sum());self.zeros+=int(np.isneginf(y).sum())
        return y
    def batched(self,x):
        return np.concatenate([self(x[i:i+512]) for i in range(0,len(x),512)])

def _metrics(logw):
    if not np.any(np.isfinite(logw)):return None
    w=np.exp(logw-sp.logsumexp(logw));ess=float(1/np.sum(w*w));n=len(w)
    return dict(raw_ess=ess,relative_mcse=math.sqrt(max(0,(n/ess-1)/(n-1))),
        raw_max=float(w.max()),raw_top10=float(np.sort(w)[-10:].sum()))
def _logmean(logw):
    if not np.any(np.isfinite(logw)):return None
    return float(sp.logsumexp(logw)-math.log(len(logw)))

def _adaptive(f,seed):
    # Same frozen proposal recipe as known-integral adaptive benchmark.
    p=8192;n=24576
    tr=np.random.default_rng(np.random.SeedSequence(seed+[0]))
    ev=np.random.default_rng(np.random.SeedSequence(seed+[1]))
    f.stage="pilot";x=tr.random((p,5));ll=f.batched(x);pm=_metrics(ll);vf=float(np.isfinite(ll).mean())
    means=[];scales=[];mass=[];fallback="NONE";kmeans_rng_api="NOT_USED"
    if pm is None:
        fallback="PILOT_NO_SUPPORT_UNIFORM"
    else:
        w=np.exp(ll-sp.logsumexp(ll));cdf=np.cumsum(w);cdf[-1]=1.
        idx=np.searchsorted(cdf,(tr.random()+np.arange(4096))/4096,side="right")
        # SciPy 1.13.1 accepts Generator via seed=, newer SPEC-007 via rng=.
        # API/dependency errors are failures, never hidden one-component fallback.
        pilot=x[idx]; params=inspect.signature(kmeans2).parameters
        if "rng" in params:rng_kw={"rng":tr};kmeans_rng_api="rng"
        elif "seed" in params:rng_kw={"seed":tr};kmeans_rng_api="seed"
        else:raise ValueError("UNSUPPORTED_KMEANS_RNG_API")
        if len(np.unique(pilot,axis=0))<4:
            label=np.zeros(p,dtype=int);fallback="KMEANS_INSUFFICIENT_DISTINCT_RESAMPLED_PILOT"
        else:
            try:
                cent,_=kmeans2(pilot,4,iter=10,minit="++",missing="raise",**rng_kw)
            except ClusterError:
                label=np.zeros(p,dtype=int);fallback="KMEANS_EMPTY_CLUSTER_SINGLE_COMPONENT"
            else:
                if not np.all(np.isfinite(cent)):raise ValueError("NONFINITE_KMEANS_CENTROID")
                label=np.argmin(np.sum((x[:,None,:]-cent[None,:,:])**2,axis=2),axis=1)
        for j in np.unique(label):
            s=label==j;ww=w[s];mj=float(ww.sum())
            if mj<=0:continue
            ww=ww/mj;xx=x[s];mu=np.sum(ww[:,None]*xx,axis=0)
            sd=np.maximum(np.sqrt(np.sum(ww[:,None]*(xx-mu)**2,axis=0)),.02)
            if not np.all(np.isfinite(mu)) or not np.all(np.isfinite(sd)):raise ValueError("NONFINITE_PROPOSAL_FIT")
            means.append(mu);scales.append(sd);mass.append(mj)
    if not mass:
        y=ev.random((n,5));logq=np.zeros(n)
    else:
        means=np.array(means);scales=np.array(scales);mass=np.array(mass);mass/=mass.sum()
        probs=np.r_[.2,.8*mass];probs/=probs.sum()
        label=ev.choice(len(probs),size=n,p=probs);y=np.empty((n,5))
        s=label==0;y[s]=ev.random((int(s.sum()),5))
        lo=sp.ndtr(-means/scales);hi=sp.ndtr((1-means)/scales);z=hi-lo
        if np.any(z<=0) or not np.all(np.isfinite(z)):raise ValueError("INVALID_PROPOSAL_NORMALIZER")
        for j in range(len(mass)):
            s=label==j+1;u=lo[j]+ev.random((int(s.sum()),5))*z[j]
            y[s]=means[j]+scales[j]*sp.ndtri(u)
        if not np.all(np.isfinite(y)) or np.any(y<0) or np.any(y>=1):raise ValueError("NONREPRESENTABLE_PROPOSAL_DRAW")
        logcomp=np.stack([math.log(.8*mass[j])+np.sum(-.5*((y-means[j])/scales[j])**2
            -np.log(scales[j])-.5*math.log(2*math.pi)-np.log(z[j]),axis=1) for j in range(len(mass))],axis=1)
        logq=sp.logsumexp(np.c_[np.full(n,math.log(.2)),logcomp],axis=1)
        if not np.all(np.isfinite(logq)) or np.any(logq<math.log(.2)-1e-12):raise ValueError("INVALID_DEFENSIVE_DENSITY")
    # Freeze proposal and common evaluation draws before evaluating either prefix.
    f.stage="evaluation_half";a=f.batched(y[:8192])-logq[:8192]
    half=_logmean(a);assert f.n==BUDGET//2
    f.stage="evaluation_remaining";b=f.batched(y[8192:])-logq[8192:]
    lw=np.r_[a,b];m=_metrics(lw);lz=_logmean(lw)
    out=dict(status="COMPLETE" if lz is not None else "NO_EVAL_SUPPORT",logz=lz,
        half_budget_logz=half,half_budget_status="ESTIMATED" if half is not None else "NO_HALF_EVAL_SUPPORT",
        pilot_viability=vf,pilot_ess=pm["raw_ess"] if pm else None,
        evaluation_viability=float(np.isfinite(lw).mean()),proposal_components=len(mass),
        proposal_fallback=fallback,kmeans_rng_api=kmeans_rng_api,pilot_calls=p,evaluation_calls=n,
        raw_gate_eligible=m is not None,raw_gate_pass=None,half_full_gate_pass=None)
    if m is not None:
        out.update(m)
        out["raw_gate_pass"]=bool(m["raw_ess"]>=100 and m["relative_mcse"]<=.10 and m["raw_max"]<=.05 and m["raw_top10"]<=.25)
        out["half_full_abs_log_difference"]=abs(half-lz) if half is not None else None
        out["half_full_gate_pass"]=bool(half is not None and abs(half-lz)<=math.log(1.25))
    return out

def _smc(f,seed):
    # Import exact immutable synthetic benchmark helper; no C/truth used in anneal().
    baseline=_baseline()
    if baseline.N!=512 or baseline.K!=63 or baseline.BUDGET!=BUDGET:raise ValueError("SMC_BUDGET_PIN_MISMATCH")
    out=baseline.anneal(0,1,np.random.default_rng(np.random.SeedSequence(seed)),f)
    out.update(half_budget_logz=None,half_budget_status="ANNEALING_NOT_AT_FINAL_TARGET_AT_HALF",
        scheduled_beta_at_half_budget=(31/63)**3,raw_gate_eligible=False,raw_gate_pass=None,half_full_gate_pass=None)
    if out["status"]!="COMPLETE":out["logz"]=None
    return out

def _dynesty(f,seed,module):
    if module is None or module is not _VERIFIED_DYNESTY:raise ValueError("VERIFIED_PINNED_DYNESTY_REQUIRED")
    rng=np.random.default_rng(np.random.SeedSequence(seed));sampler=None;last=None
    out=dict(status="UNKNOWN",logz=None,half_budget_logz=None,
        half_budget_status="NO_COMPARABLE_COMPLETED_HALF_NESTED_RUN",raw_gate_eligible=False,
        raw_gate_pass=None,half_full_gate_pass=None)
    def scalar(u):return float(f(np.asarray(u,dtype=np.float64).reshape(1,5))[0])
    def prior(u):return u
    try:
        with warnings.catch_warnings(record=True) as captured:
            warnings.simplefilter("always")
            f.stage="initial_live"
            sampler=module.NestedSampler(scalar,prior,5,nlive=128,bound="multi",sample="unif",rstate=rng,queue_size=1)
            initial_logvol=float(sampler.logvol_init)
            if not math.isfinite(initial_logvol):raise ValueError("NONFINITE_INITIAL_LOGVOL")
            out.update(init_calls=f.n,init_finite=f.finite,initial_logvol=initial_logvol)
            f.stage="constrained_proposals"
            for step in sampler.sample(dlogz=.01,save_bounds=False):last=step
            if last is None:raise ValueError("ZERO_DEAD_ITERATIONS")
            delta=float(np.logaddexp(0.,max(sampler.live_logl)+last.logvol-last.logz))
            out.update(estimated_dlogz_remaining=delta if math.isfinite(delta) else None,dead=int(sampler.it-1),stop_plateau=bool(np.ptp(sampler.live_logl)==0))
            out["warnings"]=[type(w.message).__name__ for w in captured]
            # Do not publish even a finite terminal evidence estimate from an incomplete stop.
            if not math.isfinite(delta) or delta>=.01:
                out["status"]="PLATEAU_STOP_CENSORED" if out["stop_plateau"] else "STOP_UNCLASSIFIED_CENSORED"
                return out
            sampler.add_final_live(print_progress=False);res=sampler.results
            lz=float(res.logz[-1]);err=float(res.logzerr[-1]);lw=np.asarray(res.logwt,dtype=float)
            if not math.isfinite(lz) or not math.isfinite(err) or not np.any(np.isfinite(lw)) or int(sampler.ncall)!=f.n:
                raise ValueError("INVALID_NESTED_EVIDENCE_OR_CALL_ACCOUNTING")
            norm=float(sp.logsumexp(lw));w=np.exp(lw-norm)
            if not math.isfinite(norm) or abs(norm-lz)>128*np.finfo(float).eps*max(1,abs(norm),abs(lz)):
                raise ValueError("NESTED_EVIDENCE_WEIGHT_NORMALIZATION_MISMATCH")
            out.update(status="DLOGZ_STOP",logz=lz,model_logzerr=err,
                posterior_quad_ess=float(1/np.sum(w*w)),posterior_quad_max=float(w.max()),
                posterior_quad_top10=float(np.sort(w)[-10:].sum()),native_calls=int(sampler.ncall),
                logweight_normalization_difference=norm-lz)
            return out
    except BudgetExhausted:
        out["status"]="CAP_REACHED_CENSORED"
        if sampler is not None:out.update(native_calls_committed=int(sampler.ncall),dead=int(sampler.it-1))
        return out

def run_estimator(method,evaluator,seed,budget=BUDGET,dynesty_module=None):
    """Only explicit evaluator U Nx5 -> raw log kernel is invoked; no model/network imports."""
    if method not in METHODS or type(budget)!=int or budget!=BUDGET:raise ValueError("UNREGISTERED_METHOD_OR_BUDGET")
    seed=list(seed)
    if seed not in [replicate_seed(method,r) for r in range(4)]:raise ValueError("UNREGISTERED_REPLICATE_SEED")
    f=Counter(evaluator,method,budget);t=time.perf_counter();cpu=time.process_time()
    try:
        out=_adaptive(f,seed) if method==METHODS[0] else _smc(f,seed) if method==METHODS[1] else _dynesty(f,seed,dynesty_module)
        if out.get("status") in ("COMPLETE","DLOGZ_STOP"):
            if f.completed!=f.n or f.invalid_output_rows or f.invalid_input_rows or not math.isfinite(out["logz"]):
                raise ValueError("COMPLETED_RUN_INVALID_CUSTODY")
            if method!=METHODS[2] and f.n!=budget:raise ValueError("INCOMPLETE_FIXED_SCHEDULE")
    except BudgetExhausted:
        out=dict(status="CAP_REACHED_CENSORED",logz=None)
    except Exception as e:
        out=dict(status="ERROR_"+type(e).__name__,logz=None)
    if out["status"] not in ("COMPLETE","DLOGZ_STOP"):
        out["logz"]=None;out["half_budget_logz"]=None
        out["raw_gate_pass"]=None;out["half_full_gate_pass"]=None
    out.setdefault("half_budget_logz",None);out.setdefault("half_budget_status","UNAVAILABLE")
    out.setdefault("raw_gate_eligible",False);out.setdefault("raw_gate_pass",None);out.setdefault("half_full_gate_pass",None)
    out.update(method=method,seed=seed,budget=budget,numpy_version=np.__version__,scipy_version=scipy.__version__,calls=f.n,callback_calls=f.callback_calls,
        completed_calls=f.completed,finite_calls=f.finite,zero_calls=f.zeros,stage_calls=f.stage_calls,
        invalid_input_rows=f.invalid_input_rows,invalid_output_rows=f.invalid_output_rows,
        blocked_budget_requests=f.blocked_requests,wall_seconds=time.perf_counter()-t,
        cpu_seconds=time.process_time()-cpu,process_peak_rss_kib=resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,
        process_peak_rss_scope="PROCESS_CUMULATIVE_NOT_PER_ARM")
    return out

def summarize_paired(method,arms):
    """Evidence-scale moment summaries only on four complete paired registered runs."""
    if method not in METHODS or set(arms)!=set(ARMS):raise ValueError("UNREGISTERED_ARM_ROSTER")
    seeds=[tuple(replicate_seed(method,r)) for r in range(4)]
    values={};out=dict(method=method,arms={},paired_delta_logz=None,paired_delta_range=None,paired_delta_range_gate_pass=None)
    for arm in ARMS:
        rows=arms[arm]
        if len(rows)!=4 or {tuple(r["seed"]) for r in rows}!=set(seeds) or any(r["method"]!=method for r in rows):
            raise ValueError("MISSING_DUPLICATE_OR_WRONG_SEED")
        rows=sorted(rows,key=lambda r:seeds.index(tuple(r["seed"])))
        ok=[r for r in rows if r.get("status") in ("COMPLETE","DLOGZ_STOP") and isinstance(r.get("logz"),(float,int)) and math.isfinite(r["logz"])]
        rec=dict(complete=len(ok),expected=4,logz_range=None,logz_range_gate_pass=None,
            log_mean_evidence=None,relative_mcse_of_four_seed_mean=None,raw_all_four_pass=None,half_full_all_four_pass=None)
        if len(ok)==4:
            z=np.array([r["logz"] for r in rows],dtype=float);values[arm]=z
            scale=float(z.max());v=np.exp(z-scale)
            spread=float(z.max()-z.min())
            rec.update(logz_range=spread,logz_range_gate_pass=bool(spread<=math.log(2)),
                log_mean_evidence=scale+math.log(float(v.mean())),
                relative_mcse_of_four_seed_mean=float(v.std(ddof=1)/(2*v.mean())))
            if method==METHODS[0]:
                rec["raw_all_four_pass"]=all(r.get("raw_gate_pass") is True for r in rows)
                rec["half_full_all_four_pass"]=all(r.get("half_full_gate_pass") is True for r in rows)
        out["arms"][arm]=rec
    if len(values)==2:
        delta=values[ARMS[1]]-values[ARMS[0]];spread=float(delta.max()-delta.min())
        out.update(paired_delta_logz=delta.tolist(),paired_delta_range=spread,paired_delta_range_gate_pass=bool(spread<=math.log(2)))
    # No automatic scientific convergence/product promotion. Non-IID methods cannot satisfy IID path-weight criteria.
    out["existing_raw_weight_protocol_fully_passed"]=(
        all(out["arms"][a]["raw_all_four_pass"] is True and out["arms"][a]["half_full_all_four_pass"] is True
            and out["arms"][a]["logz_range_gate_pass"] is True for a in ARMS)
        and out["paired_delta_range_gate_pass"] is True) if method==METHODS[0] else None
    out["physical_probability_status"]="NOT_COMPUTED"
    return out
