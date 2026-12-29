"""Finite archive-only paired weight-convergence experiment.
No new astronomical query, no protected data, no production changes.
"""
import ast
import contextlib
import hashlib
import io
import json
import math
import pathlib
import sys

HERE=pathlib.Path(__file__).resolve().parent
BASE=HERE.parent/"fpp-secondary-coverage-v1"
PREVIOUS=HERE.parent/"fpp-secondary-coverage-results-20261225/RESULT.json"
sys.path.insert(0,str(BASE))
import run_pair as rp

BASE_SHA="7b2a7fd79f00a02efbfbc579ebbefa7d1d76103a70d01a0c38e5f23b4a8719e8"
BASE_MANIFEST_SHA="8ca3a137c3d9361c6c6dd6f71495d137628b4cd5103dd26171be18c9653c49a2"
PREVIOUS_SHA="21a0b3749a2ddf244e2b763371e3aec5d97e85608f830cb6eb22dacb0f2fcb94"
NUMERICS_SHA="ebb567d0bf2e411605eb6462c7466a3a7e7dedad47616762a4fffc3cbe3cee0e"
OLD_SEEDS=(93731,93732)
NEW_SEEDS=(187231,187233,187237,187241)
OLD_N=10000
NEW_N=100000
PREFIXES=(10000,50000,100000)
ATOL=1e-8

def need(ok,reason):
    if not ok: raise ValueError(reason)
def sha(b): return hashlib.sha256(b).hexdigest()

def verified_fixture_factory():
    # Reuse the exact already-tested fixture validation and execute closure.
    # No source reconstruction or replacement of model code. Cut ONLY the old
    # driver tail at its unique top-level "originals={}" statement, return the
    # original closures; keep the entire function body up to that statement.
    raw=(BASE/"run_pair.py").read_bytes()
    need(sha(raw)==BASE_SHA,"BASE_SOURCE_SHA")
    need(sha((BASE/"SHA256SUMS.txt").read_bytes())==BASE_MANIFEST_SHA,"BASE_MANIFEST_SHA")
    prevraw=PREVIOUS.read_bytes()
    need(sha(prevraw)==PREVIOUS_SHA,"PREVIOUS_RESULT_SHA")
    previous=json.loads(prevraw)
    need(previous["outcome"]=="COMPLETE_UNCALIBRATED_MODEL_SENSITIVITY" and
         tuple(x["seed"] for x in previous["paired_arms"])==OLD_SEEDS and
         all(x["draws"]==OLD_N for x in previous["paired_arms"]),"PREVIOUS_RESULT_SCOPE")
    tree=ast.parse(raw.decode(),filename="pinned_run_pair")
    funcs=[n for n in tree.body if isinstance(n,ast.FunctionDef) and n.name=="complete"]
    need(len(funcs)==1,"BASE_AST_SCOPE")
    f=funcs[0]
    anchors=[i for i,n in enumerate(f.body) if isinstance(n,ast.Assign) and
             len(n.targets)==1 and isinstance(n.targets[0],ast.Name) and
             n.targets[0].id=="originals" and isinstance(n.value,ast.Dict) and not n.value.keys]
    need(len(anchors)==1,"BASE_AST_SCOPE")
    body=f.body[:anchors[0]]
    need([n.name for n in body if isinstance(n,ast.FunctionDef)]==["expected","execute","parity"],
         "BASE_AST_SCOPE")
    f.name="_convergence_fixture"
    f.body=body+[ast.Return(value=ast.Tuple(elts=[ast.Name(id=x,ctx=ast.Load()) for x in
        ("expected","execute","parity","original_manifest","package","Coverage","np","ml")],
        ctx=ast.Load()))]
    extracted=ast.fix_missing_locations(ast.Module(body=[f],type_ignores=[]))
    exec(compile(extracted,"pinned_run_pair_fixture","exec"),rp.__dict__)
    return rp._convergence_fixture,previous

def source_order_calls(package):
    # All 21 v1.1.0 integrals use an N-length indexed lnL/lnL_twin vector,
    # optionally pointwise plus companion log-prior. The nearby argsort is
    # only for separate output examples, not marginal likelihood integration.
    raw=(package/"marginal_likelihoods.py").read_bytes()
    need(sha(raw)==rp.PACKAGE_PINS["marginal_likelihoods.py"],"ORDER_SOURCE_SHA")
    tree=ast.parse(raw.decode())
    result={}
    for fn in tree.body:
        if not isinstance(fn,ast.FunctionDef): continue
        for call in ast.walk(fn):
            if not isinstance(call,ast.Call) or not isinstance(call.func,ast.Name) or call.func.id!="_log_mean_exp":
                continue
            need(len(call.args)==1 and len(call.keywords)==1 and
                 call.keywords[0].arg=="N_total" and isinstance(call.keywords[0].value,ast.Name) and
                 call.keywords[0].value.id=="N","ORDER_SOURCE_CALL")
            x=call.args[0]
            hasprior=isinstance(x,ast.BinOp)
            if hasprior:
                need(isinstance(x.op,ast.Add) and isinstance(x.right,ast.Name) and
                     x.right.id=="lnprior_companion","ORDER_SOURCE_CALL")
                x=x.left
            need(isinstance(x,ast.Name) and x.id in ("lnL","lnL_twin"),"ORDER_SOURCE_CALL")
            key=(fn.name,call.lineno)
            need(key not in result,"ORDER_SOURCE_CALL")
            result[key]=(x.id,hasprior)
    need(len(result)==21,"ORDER_SOURCE_CALL")
    return result

def validate_draw_order(np,order_calls,caller,a,n):
    key=(caller.f_code.co_name,caller.f_lineno)
    need(key in order_calls,"ORDER_RUNTIME_CALL")
    name,hasprior=order_calls[key]
    local=np.asarray(caller.f_locals[name],dtype=float)
    need(local.shape==(n,),"ORDER_RUNTIME_ARRAY")
    if hasprior:
        prior=np.asarray(caller.f_locals["lnprior_companion"],dtype=float)
        need(prior.shape==(n,),"ORDER_RUNTIME_ARRAY")
        local=local+prior
    need(np.asarray(a).shape==(n,) and np.array_equal(a,local),"ORDER_RUNTIME_ARRAY")

def capture(execute,ml,np,metrics,order_calls,seed,n,scope):
    rp.N=n
    rp.STAGE="ORIGINAL_MODEL" if scope is None else "TREATMENT_MODEL"
    vectors=[]
    original=ml._log_mean_exp
    def capture_integrand(logw,*,N_total):
        # Called by original run_pair's wrapper, which still checks its own
        # exact ordered raw lnZ records. No change to integrand or returned value.
        val=original(logw,N_total=N_total)
        a=np.asarray(logw,dtype=float)
        need(N_total==n and a.shape==(n,) and not np.isnan(a).any() and
             not np.isposinf(a).any(),"CAPTURE_WEIGHT_SCOPE")
        # Runtime proof of prefix order at every actual integral invocation:
        # compare the full raw argument against its upstream caller's original
        # N-indexed local likelihood (+ pointwise N-indexed prior) before any
        # downstream summary. Compression/permutation fails rather than
        # inventing a prefix from finite or sorted values.
        validate_draw_order(np,order_calls,sys._getframe(2),a,n)
        vectors.append(a.copy())
        return val
    ml._log_mean_exp=capture_integrand
    try:
        names,z,records,rng=execute(seed,scope)
    finally:
        ml._log_mean_exp=original
    rp.require_model_offline()
    need(len(vectors)==len(names)==len(records)==15,"CAPTURE_COUNT")
    budgets=(OLD_N,) if n==OLD_N else PREFIXES
    ds=[tuple(metrics.calculate(a[:m]) for m in budgets) for a in vectors]
    for i,series in enumerate(ds):
        v=series[-1][0]
        if v is None:
            need(np.isneginf(z[i]),"CAPTURE_LNZ_PARITY")
        else:
            need(np.isfinite(z[i]) and abs(v-z[i])<=ATOL,"CAPTURE_LNZ_PARITY")
        need(series[-1][1]==records[i][2],"CAPTURE_FINITE_PARITY")
    return names,z,records,rng,vectors,ds

def paired(execute,ml,np,metrics,order_calls,parity,seed,n,scope,expected=None,reference=None):
    a=capture(execute,ml,np,metrics,order_calls,seed,n,None)
    names,z,rec,rng,oldw,oldmetrics=a
    err=None
    if expected is not None:
        oldnames,oldz=expected(seed)
        err=parity(z,oldz)
        need(names==oldnames and err is not None and err<=ATOL,"ORIGINAL_BASELINE_PARITY")
    b=capture(execute,ml,np,metrics,order_calls,seed,n,scope)
    newnames,newz,newrec,newrng,neww,newmetrics=b
    rp.STAGE="PAIR_INTEGRITY"
    need(names==newnames and rng==newrng and
        [(c[0],c[1]) for c in rec]==[(c[0],c[1]) for c in newrec],"PAIRED_RANDOM_OR_SCENARIO_INTEGRITY")
    deltas={}
    for i,name in enumerate(names):
        x,y=oldw[i],neww[i]
        finite=np.isfinite(x)
        if name not in rp.NORMAL_EB:
            need(np.array_equal(x,y),"UNAFFECTED_DRAW_PARITY")
        else:
            need(np.all(np.isfinite(y[finite])) and
                 np.all(np.abs(x[finite]-y[finite])<=ATOL),"AFFECTED_RETAINED_DRAW_PARITY")
            need(newrec[i][2]>=rec[i][2],"CENSORED_DRAW_MONOTONICITY")
            if np.isfinite(z[i]):
                need(np.isfinite(newz[i]) and newz[i]+ATOL>=z[i],"EVIDENCE_MONOTONICITY")
            deltas[name]=float(newz[i]-z[i]) if np.isfinite(z[i]) and np.isfinite(newz[i]) else None
    need(len(deltas)==5,"NORMAL_EB_SCOPE")
    if reference is not None:
        old={r["scenario"]:r for r in reference["normal_eb_changes"]}
        need(set(old)==set(deltas),"PREVIOUS_PAIR_PARITY")
        for i,name in enumerate(names):
            if name in deltas:
                prev=old[name]
                need(deltas[name] is not None and prev["status"]=="FINITE_PAIR" and
                     abs(deltas[name]-prev["delta_raw_log_evidence"])<=ATOL and
                     oldmetrics[i][-1][1]==prev["original_finite_draws"] and
                     newmetrics[i][-1][1]==prev["treated_finite_draws"],"PREVIOUS_PAIR_PARITY")
    # Only numerical aggregates survive. Raw log weights and RNG states are
    # released on return and are never serialized.
    return {"seed":seed,"N":n,"prefixes":[n] if n==OLD_N else list(PREFIXES),
        "scenario_order":list(names),"legacy":oldmetrics,"unobserved":newmetrics,
        "affected_delta_log_evidence":deltas,"paired_rng_identical":True,
        "all_raw_integrals_verified_draw_order":True,
        "unaffected_raw_weights_identical":True,"affected_retained_weights_identical_atol":ATOL,
        "archived_baseline_max_abs":err}

def summarize(metrics,new_runs):
    names=new_runs[0]["scenario_order"]
    result={}
    for label in ("legacy","unobserved"):
        group=[]
        for i,name in enumerate(names):
            rows=[r[label][i] for r in new_runs]
            gate=[metrics.numerical_scope_pass(s[-2],s[-1]) for s in rows]
            vals=[s[-1][0] for s in rows]
            stat=metrics.replicate_summary(vals)
            # Complete missing-evidence cases remain unresolved, not zero.
            group.append({"scenario":name,"passes_shape_seed_prefix":sum(gate),
                **stat,"numerically_stable_under_prespecified_diagnostics":
                  bool(all(gate) and stat["within_factor_two"])})
        result[label]=group
    shifts=[]
    for name in sorted(new_runs[0]["affected_delta_log_evidence"]):
        vals=[r["affected_delta_log_evidence"][name] for r in new_runs]
        stat=metrics.contrast_range(vals)
        parent_checks=[next(x for x in result[k] if x["scenario"]==name)[
            "numerically_stable_under_prespecified_diagnostics"] for k in ("legacy","unobserved")]
        shifts.append({"scenario":name,"delta_values":vals,**stat,
            "both_evidences_and_contrast_stable_under_prespecified_diagnostics":
                bool(all(parent_checks) and stat["within_factor_two"])})
    result["paired_affected"]=shifts
    result["stable_counts"]={k:sum(r["numerically_stable_under_prespecified_diagnostics"] for r in result[k]) for k in ("legacy","unobserved")}
    result["stable_counts"]["paired_affected"]=sum(r["both_evidences_and_contrast_stable_under_prespecified_diagnostics"] for r in shifts)
    result["whole_model_numerical_prerequisite_met"]=bool(result["stable_counts"]=={"legacy":15,"unobserved":15,"paired_affected":5})
    return result

def complete():
    factory,previous=verified_fixture_factory()
    expected,execute,parity,original_manifest,package,Coverage,np,ml=factory()
    rp.STAGE="PINNED_PACKAGE_VALIDATION"
    need(sha((package/"_numerics.py").read_bytes())==NUMERICS_SHA,"NUMERICS_SOURCE_SHA")
    # Independent estimator is a diagnostic only, never a replacement of lnZ.
    import weight_diagnostics as metrics
    order_calls=source_order_calls(package)
    scope=Coverage("UNOBSERVED_SECONDARY_INPUT",rp.EXPECTED_SHA[f"{rp.TIC}/bins.tsv"])
    old=[]
    for seed,ref in zip(OLD_SEEDS,previous["paired_arms"]):
        old.append(paired(execute,ml,np,metrics,order_calls,parity,seed,OLD_N,scope,expected,ref))
    new=[]
    for seed in NEW_SEEDS:
        new.append(paired(execute,ml,np,metrics,order_calls,parity,seed,NEW_N,scope))
    rp.STAGE="POST_INTEGRITY"
    rp.require_model_offline()
    need(rp.validate_inputs()==original_manifest,"POST_ARCHIVE_MUTATION")
    need(all(sha((package/p).read_bytes())==h for p,h in rp.PACKAGE_PINS.items()) and
         sha((package/"_numerics.py").read_bytes())==NUMERICS_SHA,"POST_PACKAGE_MUTATION")
    need(sha((BASE/"run_pair.py").read_bytes())==BASE_SHA and
         sha(PREVIOUS.read_bytes())==PREVIOUS_SHA,"POST_SOURCE_MUTATION")
    need(all(r["scenario_order"]==old[0]["scenario_order"] for r in old+new),"SCENARIO_ORDER")
    return {"scope":"ONE_PUBLIC_ARCHIVED_PRIMARY_ONLY_INPUT_WEIGHT_DIAGNOSTICS",
        "outcome":"COMPLETE_UNCALIBRATED_EVIDENCE_CONVERGENCE_DIAGNOSTIC",
        "metric_order":list(metrics.FIELDS),"historical_pairs":old,"independent_seed_pairs":new,
        "summary":summarize(metrics,new),"total_draws_per_scenario_all_arms":840000,
        "denied_audit_events":rp.offline_counts(),"actual_provider_requests":0,
        "target_count":1,"raw_fits_reopened":False,"raw_weights_serialized":False,
        "calibrated_fap":None,"calibrated_fpp":None,"calibrated_nfpp":None}

if __name__=="__main__":
    try:
        with contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
            result=complete()
        print(json.dumps(result,sort_keys=True,allow_nan=False,separators=(",",":")))
    except Exception as e:
        allowed={"BASE_SOURCE_SHA","BASE_MANIFEST_SHA","PREVIOUS_RESULT_SHA","PREVIOUS_RESULT_SCOPE",
            "BASE_AST_SCOPE","NUMERICS_SOURCE_SHA","CAPTURE_WEIGHT_SCOPE","CAPTURE_COUNT",
            "ORDER_SOURCE_SHA","ORDER_SOURCE_CALL","ORDER_RUNTIME_CALL","ORDER_RUNTIME_ARRAY",
            "CAPTURE_LNZ_PARITY","CAPTURE_FINITE_PARITY","ORIGINAL_BASELINE_PARITY",
            "PAIRED_RANDOM_OR_SCENARIO_INTEGRITY","UNAFFECTED_DRAW_PARITY",
            "AFFECTED_RETAINED_DRAW_PARITY","CENSORED_DRAW_MONOTONICITY","EVIDENCE_MONOTONICITY",
            "NORMAL_EB_SCOPE","PREVIOUS_PAIR_PARITY","POST_ARCHIVE_MUTATION","POST_PACKAGE_MUTATION",
            "POST_SOURCE_MUTATION","SCENARIO_ORDER","INVALID_LOG_WEIGHTS","INVALID_WEIGHT_ESS",
            "MODEL_EXTERNAL_ATTEMPT_DENIED","OFFLINE_RUN_NETWORK_OR_CHILD_DENIED",
            "MODEL_NUMERICAL_UNAVAILABLE","MODEL_WEIGHT_INTEGRITY","MODEL_WEIGHT_LNZ"}
        classes={"RuntimeError","ValueError","PermissionError","OSError","ImportError",
            "ModuleNotFoundError","AttributeError","TypeError","KeyError","IndexError",
            "FileNotFoundError","AssertionError","PackageNotFoundError","OverflowError",
            "MemoryError","FloatingPointError","JSONDecodeError"}
        label=str(e) if type(e) in (ValueError,PermissionError) and str(e) in allowed else "LOCAL_OR_SOURCE_SCOPE_UNAVAILABLE"
        if rp.DENIED["other_socket"] or rp.DENIED["other_child"]:
            label="MODEL_EXTERNAL_ATTEMPT_DENIED"
        cls=type(e).__name__
        print(json.dumps({"outcome":label,"stage":rp.STAGE,
            "exception_class":cls if cls in classes else "OtherException",
            "denied_audit_events":rp.offline_counts(),"actual_provider_requests":0,
            "calibrated_fap":None,"calibrated_fpp":None,"calibrated_nfpp":None},sort_keys=True))
        raise SystemExit(1)
