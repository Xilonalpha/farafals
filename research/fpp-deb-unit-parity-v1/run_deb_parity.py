"""One finite DEB all-draw parity proof on the exact archived public input.
No new physical estimation, astronomy access, posterior or protected data.
"""
import ast
import contextlib
import hashlib
import inspect
import io
import json
import pathlib
import sys
import time

HERE=pathlib.Path(__file__).resolve().parent
CONVERGENCE=HERE.parent/"fpp-evidence-convergence-v1"
BASE=HERE.parent/"fpp-secondary-coverage-v1"
sys.path.insert(0,str(CONVERGENCE))
sys.path.insert(0,str(BASE))
import run_pair as rp
import run_convergence as cv

CONVERGENCE_SOURCE_SHA="947d730406b20e4638ec9d2620a8b03e0cd05c1fb86d1c46f43026184886000e"
N=4096
SEED=70413
EXPECTED_FILTERED=353
EXPECTED_ARG_ORDER=("time","flux","sigma","P_orb","M_s","R_s","Teff","Z","Tmag",
                    "Jmag","Hmag","Kmag","trilegal_fname","contrast_curve_file",
                    "filt","N","parallel","mission","flatpriors","exptime","nsamples")
OTHER_BASE_SCENARIOS=("TP","EB","PTP","PEB","STP","SEB","DTP","BTP","BEB")

def need(ok,reason):
    if not ok: raise ValueError(reason)
def sha(b): return hashlib.sha256(b).hexdigest()

class CapturedArguments(Exception): pass

def bind_archived_call(execute,ml,np):
    # Reuse EXACT original fixture execute() target object construction and
    # calc_probs() input path. Drop all other base scenarios solely to capture
    # original DEB function arguments, abort BEFORE any likelihood or posterior.
    raw=(BASE/"run_pair.py").read_bytes()
    need(sha(raw)==cv.BASE_SHA,"BASE_SOURCE_SHA")
    root=ast.parse(raw.decode())
    complete=[f for f in root.body if isinstance(f,ast.FunctionDef) and f.name=="complete"]
    need(len(complete)==1,"BIND_AST_SCOPE")
    inner=[f for f in complete[0].body if isinstance(f,ast.FunctionDef) and f.name=="execute"]
    need(len(inner)==1,"BIND_AST_SCOPE")
    f=inner[0];f.name="_bind_arguments"
    keywords=[k for n in ast.walk(f) if isinstance(n,ast.Call)
          and isinstance(n.func,ast.Attribute) and n.func.attr=="calc_probs"
          for k in n.keywords if k.arg=="drop_scenario"]
    need(len(keywords)==1 and isinstance(keywords[0].value,ast.List)
         and not keywords[0].value.elts,"BIND_AST_SCOPE")
    keywords[0].value=ast.List(elts=[ast.Constant(x) for x in OTHER_BASE_SCENARIOS],ctx=ast.Load())
    namespace=dict(execute.__globals__)
    closure=inspect.getclosurevars(execute)
    namespace.update(closure.nonlocals);namespace["N"]=N
    need("tt" in namespace and namespace["ml"] is ml,"BIND_CLOSURE")
    tt=namespace["tt"]
    need(tt.lnZ_DEB is ml.lnZ_DEB,"BIND_ORIGINAL_FUNCTION")
    original=tt.lnZ_DEB;orig_integral=ml._log_mean_exp
    got=[]
    def capture(*args,**kwargs):
        sig=inspect.signature(original)
        need(tuple(sig.parameters)==EXPECTED_ARG_ORDER,"BIND_ARG_ORDER")
        b=sig.bind(*args,**kwargs);b.apply_defaults()
        got.append(dict(b.arguments))
        raise CapturedArguments
    def forbid(*args,**kwargs):raise ValueError("UNEXPECTED_OTHER_MODEL")
    tt.lnZ_DEB=capture;ml._log_mean_exp=forbid
    try:
        exec(compile(ast.fix_missing_locations(ast.Module(body=[f],type_ignores=[])),
                     "pinned_original_fixture_bind","exec"),namespace)
        try:namespace["_bind_arguments"](SEED)
        except CapturedArguments:pass
    finally:
        tt.lnZ_DEB=original;ml._log_mean_exp=orig_integral
    need(len(got)==1,"BIND_DEB_COUNT")
    p=got[0]
    need(type(p["P_orb"]) is float and p["P_orb"]==3.4448860671227415 and
        p["M_s"]==0.611578 and p["R_s"]==0.629575 and p["Teff"]==3912.0 and
        p["Z"]==0.0 and p["N"]==N and p["parallel"] is True and p["mission"]=="TESS" and
        p["contrast_curve_file"] is None and p["flatpriors"] is False and
        p["exptime"]==120/86400 and p["nsamples"]==20 and
        len(p["time"])==len(p["flux"])==100 and np.isfinite(p["sigma"]) and p["sigma"]>0,
        "BIND_FROZEN_SCOPE")
    # Prove binding against the actual validated archive closure, including
    # target-only dilution transformation performed by calc_probs itself.
    stars=namespace["stars"];target=stars.iloc[0];sec=namespace["sec"]
    need(int(target["ID"])==rp.TIC and int(sec)==20 and
         str(namespace["bg"])==p["trilegal_fname"] and
         all(p[key]==target[key] for key in ("Tmag","Jmag","Hmag","Kmag")) and
         p["M_s"]==target["mass"] and p["R_s"]==target["rad"] and p["Teff"]==target["Teff"],"BIND_ARCHIVE_METADATA")
    fr=stars["fluxratio"].values[0]
    need(np.array_equal(p["time"],namespace["bx"]) and
         np.array_equal(p["flux"],1.0+(fr/fr)*(namespace["by"]-1.0)) and
         p["sigma"]==namespace["sigma"]*fr/fr,"BIND_ARCHIVE_DILUTION")
    return p

def capture_original(ml,np,random,transform,bound):
    # Capture actual original DEB and DEBx2P arrays without replacing sampling,
    # likelihood or priors. Log kernels remain raw; output res dictionaries are
    # deliberately discarded and never serialized.
    np.random.seed(SEED);random.seed(SEED)
    initial=np.random.get_state();initial_py=random.getstate()
    original=ml._log_mean_exp;records=[];draws=[]
    def capture(logw,*,N_total):
        caller=sys._getframe(1)
        need(caller.f_code is ml.lnZ_DEB.__code__ and
             caller.f_lineno in (1861,1882),"ORIGINAL_INTEGRAL_SCOPE")
        d=caller.f_locals
        key="lnL" if caller.f_lineno==1861 else "lnL_twin"
        raw=np.asarray(logw,dtype=float)
        need(N_total==N and raw.shape==(N,) and
             np.array_equal(raw,d[key]+d["lnprior_companion"]) and
             not np.isnan(raw).any() and not np.isposinf(raw).any(),"ORIGINAL_RAW_INTEGRAND")
        records.append((caller.f_lineno,raw.copy()))
        draws.append(tuple(np.asarray(d[k]).copy() for k in
            ("incs","qs","eccs","argps","idxs","lnprior_companion"))+
            (int(d["N_comp"]),float(d["u1"]),float(d["u2"])))
        return original(logw,N_total=N_total)
    ml._log_mean_exp=capture
    try:
        ml.lnZ_DEB(**bound)
    finally:
        ml._log_mean_exp=original
    need(len(records)==2 and [k for k,_ in records]==[1861,1882] and
        len(draws)==2 and all(np.array_equal(draws[0][i],draws[1][i]) for i in range(9)),
        "ORIGINAL_DRAW_PARITY")
    actual=draws[0]
    need(actual[6]==EXPECTED_FILTERED,"ORIGINAL_COMPANION_COUNT")
    unit,j,end,dummy_n=transform.replay_actual_draws(initial,N,actual[6])
    need(transform.state_equal(end,np.random.get_state()) and random.getstate()==initial_py and
         np.array_equal(j,actual[4]) and dummy_n==N,"ORIGINAL_RNG_REPLAY")
    # Verify actual binary eccentricities against the hidden true U, not the
    # discarded sample_ecc argument. All four continuous physical coordinates
    # are checked against the actual arrays, no distribution fitted to samples.
    inc=ml.sample_inc(unit[:,0].copy())
    q=ml.sample_q(unit[:,1].copy(),bound["M_s"])
    e=transform.eccentricity_from_uniform(unit[:,2],bound["P_orb"])
    arg=ml.sample_w(unit[:,3].copy())
    need(all(np.array_equal(a,b) for a,b in zip((inc,q,e,arg,j),actual[:5])),
        "ORIGINAL_LATENT_TRANSFORM_PARITY")
    need(transform.state_equal(end,np.random.get_state()),"TRANSFORM_RNG_CHANGED")
    return unit,(records[0][1],records[1][1]),actual

def compare(np,a,b):
    need(a.shape==b.shape and np.array_equal(np.isfinite(a),np.isfinite(b)) and
         np.array_equal(np.isneginf(a),np.isneginf(b)),"RAW_SUPPORT_PARITY")
    m=np.isfinite(a)
    err=float(np.max(np.abs(a[m]-b[m]))) if m.any() else 0.0
    need(err<=1e-8,"RAW_ALL_DRAW_PARITY")
    return err,int(m.sum())

def verify_arm(ml,np,random,transform,code,bound,scope_name,ctx):
    start_wall=time.perf_counter();start_cpu=time.process_time()
    with ctx:
        # Count actual likelihood parameter rows rather than all geometric
        # draw slots. A duplicated singleton is counted twice computationally,
        # but contributes only one requested coordinate/weight.
        original_functions=(ml.lnL_EB_p,ml.lnL_EB_twin_p)
        count=[0,0]
        def observe(original,i):
            def wrapped(*args,**kwargs):
                count[i]+=len(args[3])
                return original(*args,**kwargs)
            return wrapped
        def snapshot():
            old=tuple(count);count[:]=[0,0];return list(old)
        ml.lnL_EB_p=observe(original_functions[0],0)
        ml.lnL_EB_twin_p=observe(original_functions[1],1)
        try:
            rp.STAGE="ORIGINAL_MODEL"
            unit,raw,actual=capture_original(ml,np,random,transform,bound)
            original_rows=snapshot()
            rp.STAGE="DETERMINISTIC_MODEL"
            full=transform.evaluate(code,ml,bound,unit)
            full_rows=snapshot()
            need(full[8]==actual[6] and full[9]==actual[7] and full[10]==actual[8] and
                 all(np.array_equal(a,b) for a,b in zip(full[2:8],actual[:6])),
                 "DETERMINISTIC_LATENT_AND_PRIOR_PARITY")
            pr=[compare(np,a,b) for a,b in zip(raw,full[:2])]
            need(all(c>0 for _,c in pr),"INSUFFICIENT_FINITE_PARITY_SCOPE")
            # Same coordinates, reversed order and two 2048-row batches.
            rev=unit[::-1].copy()
            a=transform.evaluate(code,ml,bound,rev[:N//2])
            b=transform.evaluate(code,ml,bound,rev[N//2:])
            partition_rows=snapshot()
            partitions=[compare(np,raw[i],np.concatenate((a[i],b[i]))[::-1]) for i in range(2)]
            need(original_rows==full_rows==partition_rows,"GEOMETRY_LIKELIHOOD_COUNT_PARITY")
            # First finite draw of each branch exercises singleton-geometry and
            # the opposite empty mask. Fixed nontransiting coordinate tests
            # both empty masks. These are witnesses, not new samples.
            singles=[]
            for i in range(2):
                ix=int(np.flatnonzero(np.isfinite(raw[i]))[0])
                p=transform.evaluate(code,ml,bound,unit[ix:ix+1])
                single_err=[compare(np,raw[k][ix:ix+1],p[k])[0] for k in range(2)]
                singles.append(single_err)
            singleton_rows=snapshot()
            zero=transform.evaluate(code,ml,bound,np.array([[0.,0.5,0.5,0.5,0.5]]))
            zero_rows=snapshot()
            need(np.isneginf(zero[0]).all() and np.isneginf(zero[1]).all() and
                singleton_rows==[2,2] and zero_rows==[0,0],"EMPTY_SUPPORT")
        finally:
            ml.lnL_EB_p,ml.lnL_EB_twin_p=original_functions
    rp.require_model_offline()
    return {"arm":scope_name,"original_draws":N,"finite_normal_twin":[x[1] for x in pr],
        "max_all_draw_log_weight_difference":[x[0] for x in pr],
        "max_reverse_partition_log_weight_difference":[x[0] for x in partitions],
        "singleton_max_abs_differences":singles,
        "likelihood_rows_normal_twin":{"original":original_rows,"full":full_rows,
            "partition":partition_rows,"singletons_including_shape_padding":singleton_rows,
            "empty_geometry":zero_rows},
        "total_requested_latent_rows_including_zero_geometry":3*N+3,
        "total_likelihood_parameter_rows_including_shape_padding":
            sum(original_rows+full_rows+partition_rows+singleton_rows+zero_rows),
        "total_pytransit_forward_parameter_rows_including_primary_secondary":
            2*sum(original_rows+full_rows+partition_rows+singleton_rows+zero_rows),
        "wall_seconds":time.perf_counter()-start_wall,"cpu_seconds":time.process_time()-start_cpu,
        "continuous_latents_exact":True,"discrete_indices_exact":True,
        "target_limb_darkening_exact":True,
        "original_companion_logprior_exact":True,"rng_replay_exact":True,
        "empty_geometry_negative_infinity":True},unit,raw

def complete():
    need(sha((CONVERGENCE/"run_convergence.py").read_bytes())==CONVERGENCE_SOURCE_SHA,
         "CONVERGENCE_SOURCE_SHA")
    factory,_=cv.verified_fixture_factory()
    _,execute,_,archive_manifest,package,Coverage,np,ml=factory()
    rp.STAGE="IMPORT_DEB_PARITY"
    import random
    import triceratops.likelihoods as ll
    from secondary_gate import scoped_unobserved_likelihoods
    import deb_transform as transform
    rp.STAGE="PINNED_PACKAGE_VALIDATION"
    need(sha((package/"_numerics.py").read_bytes())==cv.NUMERICS_SHA,"NUMERICS_SOURCE_SHA")
    code=transform.extracted_code(package/"marginal_likelihoods.py")
    rp.STAGE="BIND_ARCHIVED_ARGUMENTS"
    bound=bind_archived_call(execute,ml,np)
    scope=Coverage("UNOBSERVED_SECONDARY_INPUT",rp.EXPECTED_SHA[f"{rp.TIC}/bins.tsv"])
    legacy,unit0,raw0=verify_arm(ml,np,random,transform,code,bound,
                               "LEGACY_REFERENCE",contextlib.nullcontext())
    treated,unit1,raw1=verify_arm(ml,np,random,transform,code,bound,
                               "UNOBSERVED_SECONDARY_INPUT",scoped_unobserved_likelihoods(ll,ml,scope))
    rp.STAGE="PAIRED_SCOPE_INTEGRITY"
    need(np.array_equal(unit0,unit1) and np.array_equal(raw0[1],raw1[1]),
         "PAIRED_TWIN_PARITY")
    finite=np.isfinite(raw0[0])
    need(np.all(np.isfinite(raw1[0][finite])) and
         np.all(np.abs(raw0[0][finite]-raw1[0][finite])<=1e-8),"PAIRED_NORMAL_SUPPORT")
    rp.STAGE="POST_INTEGRITY"
    rp.require_model_offline()
    need(rp.validate_inputs()==archive_manifest,"POST_ARCHIVE_MUTATION")
    need(all(sha((package/p).read_bytes())==h for p,h in rp.PACKAGE_PINS.items()) and
         sha((package/"_numerics.py").read_bytes())==cv.NUMERICS_SHA,"POST_PACKAGE_MUTATION")
    return {"outcome":"COMPLETE_RAW_INTEGRAND_PARITY_ONLY",
        "scope":"ONE_PUBLIC_ARCHIVED_DEB_FIXED_PERIOD_INPUT",
        "unit_dimension":5,"seed":SEED,"original_N_each_arm":N,
        "original_filtered_companions":EXPECTED_FILTERED,
        "original_uniform_discrete_support_count":EXPECTED_FILTERED-1,
        "occurrence_factor_original_population_count":EXPECTED_FILTERED,
        "bound_original_archive_metadata_and_dilution_exact":True,
        "total_requested_latent_rows_including_zero_geometry":6*N+6,
        "total_likelihood_parameter_rows_including_shape_padding":
            sum(a["total_likelihood_parameter_rows_including_shape_padding"] for a in (legacy,treated)),
        "total_pytransit_forward_parameter_rows_including_primary_secondary":
            sum(a["total_pytransit_forward_parameter_rows_including_primary_secondary"] for a in (legacy,treated)),
        "same_unit_cube_both_arms":True,"twin_raw_weights_exact_both_arms":True,
        "legacy_retained_normal_weights_same":True,
        "arms":[legacy,treated],"raw_weights_serialized":False,
        "new_evidence_estimator_executed":False,"original_physical_model_parity_executed":True,
        "actual_provider_requests":0,
        "raw_fits_reopened":False,"denied_audit_events":rp.offline_counts(),
        "calibrated_fap":None,"calibrated_fpp":None,"calibrated_nfpp":None}

if __name__=="__main__":
    try:
        with contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
            result=complete()
        print(json.dumps(result,sort_keys=True,allow_nan=False))
    except Exception as e:
        allowed={"CONVERGENCE_SOURCE_SHA","NUMERICS_SOURCE_SHA","BASE_SOURCE_SHA",
            "BIND_AST_SCOPE","BIND_CLOSURE","BIND_ORIGINAL_FUNCTION","BIND_ARG_ORDER",
            "UNEXPECTED_OTHER_MODEL","BIND_DEB_COUNT","BIND_FROZEN_SCOPE",
            "BIND_ARCHIVE_METADATA","BIND_ARCHIVE_DILUTION",
            "DEB_SOURCE_SHA","DEB_AST_FUNCTION","DEB_AST_DRAW","DEB_AST_MASK",
            "DEB_AST_INTEGRAND","DEB_AST_OUTPUT","INVALID_UNIT_DOMAIN","INVALID_PERIOD",
            "SCIPY_POWERLAW_RVS","COMPANION_SUPPORT","COMPANION_REPLAY",
            "UNSUPPORTED_DEB_SCOPE","DETERMINISTIC_RNG_CHANGED","DEB_OUTPUT_SHAPE",
            "DEB_INVALID_INTEGRAND","ORIGINAL_INTEGRAL_SCOPE","ORIGINAL_RAW_INTEGRAND",
            "ORIGINAL_DRAW_PARITY","ORIGINAL_COMPANION_COUNT","ORIGINAL_RNG_REPLAY",
            "ORIGINAL_LATENT_TRANSFORM_PARITY","TRANSFORM_RNG_CHANGED",
            "RAW_SUPPORT_PARITY","RAW_ALL_DRAW_PARITY","DETERMINISTIC_LATENT_AND_PRIOR_PARITY",
            "INSUFFICIENT_FINITE_PARITY_SCOPE","GEOMETRY_LIKELIHOOD_COUNT_PARITY",
            "EMPTY_SUPPORT","PAIRED_TWIN_PARITY",
            "PAIRED_NORMAL_SUPPORT","SINGLETON_INPUT_SCOPE","SINGLETON_MODEL_PARITY",
            "POST_ARCHIVE_MUTATION","POST_PACKAGE_MUTATION","MODEL_EXTERNAL_ATTEMPT_DENIED",
            "OFFLINE_RUN_NETWORK_OR_CHILD_DENIED"}
        label=str(e) if type(e) in (ValueError,PermissionError) and str(e) in allowed else "LOCAL_OR_SOURCE_SCOPE_UNAVAILABLE"
        if rp.DENIED["other_socket"] or rp.DENIED["other_child"]:
            label="MODEL_EXTERNAL_ATTEMPT_DENIED"
        classes={"RuntimeError","ValueError","PermissionError","OSError","ImportError",
            "ModuleNotFoundError","AttributeError","TypeError","KeyError","IndexError",
            "FileNotFoundError","AssertionError","PackageNotFoundError","OverflowError",
            "MemoryError","FloatingPointError","JSONDecodeError"}
        cls=type(e).__name__
        print(json.dumps({"outcome":label,"stage":rp.STAGE,
            "exception_class":cls if cls in classes else "OtherException",
            "denied_audit_events":rp.offline_counts(),"actual_provider_requests":0,
            "calibrated_fap":None,"calibrated_fpp":None,"calibrated_nfpp":None},sort_keys=True))
        raise SystemExit(1)
