"""Bounded physical DEB ordinary-kernel estimator comparison.
Only the exact previously parity-proven public archived input is permitted.
No posterior, other scenario estimation, astronomy access or production changes.
"""
import contextlib
import hashlib
import importlib.util
import io
import json
import math
import pathlib
import re
import sys
import time

HERE=pathlib.Path(__file__).resolve().parent
REPO=HERE.parents[1]
PARITY=HERE.parent/"fpp-deb-unit-parity-v1"
CONVERGENCE=HERE.parent/"fpp-evidence-convergence-v1"
BASE=HERE.parent/"fpp-secondary-coverage-v1"
for folder in (BASE,CONVERGENCE,PARITY):
    sys.path.insert(0,str(folder))
import run_pair as rp
import run_deb_parity as parity

PARITY_RESULT=HERE.parent/"fpp-deb-unit-parity-results-20261225/RESULT.json"
PARITY_RESULT_SHA="dbdf70ee0f0eac7b1e27ddc54220a69595536259db20dbbba0736a5d0a9d3073"
PARITY_MANIFEST_SHA="9b2ea3c75f3e39fc5c79f3cde208c6befd75f841f7ac3946dfaf34f0540a93e6"
PARITY_SOURCE_SHA="1c303961656d4defa4a5fcdc05f19556b6c83d2a95047d2bac3d481111695c81"
TRANSFORM_SHA="1b7d26243548c629542db910110cc0e899383b3711f070bd36041e070ac0ccb5"
CONVERGENCE_MANIFEST_SHA="14a7309c3d345857ab43e1a65e28f617840d499d36437701cf749221009bfe45"
MODEL_ROW_BUDGET=32768
ARM_WALL_LIMIT=240.0
METHODS=("adaptive_defensive_is","smc","dynesty")
ARMS=("LEGACY_REFERENCE","UNOBSERVED_SECONDARY_INPUT")

def need(ok,reason):
    if not ok: raise ValueError(reason)
def sha(b): return hashlib.sha256(b).hexdigest()

def verified_parity():
    for path,h in ((PARITY_RESULT,PARITY_RESULT_SHA),(PARITY/"SHA256SUMS.txt",PARITY_MANIFEST_SHA),
        (PARITY/"run_deb_parity.py",PARITY_SOURCE_SHA),(PARITY/"deb_transform.py",TRANSFORM_SHA),
        (CONVERGENCE/"SHA256SUMS.txt",CONVERGENCE_MANIFEST_SHA)):
        need(path.is_file() and not path.is_symlink() and sha(path.read_bytes())==h,"PHYSICAL_PARITY_PIN")
    x=json.loads(PARITY_RESULT.read_bytes())
    need(x["outcome"]=="COMPLETE_RAW_INTEGRAND_PARITY_ONLY" and
      x["scope"]=="ONE_PUBLIC_ARCHIVED_DEB_FIXED_PERIOD_INPUT" and
      x["unit_dimension"]==5 and x["seed"]==70413 and x["original_N_each_arm"]==4096 and
      x["original_filtered_companions"]==353 and x["original_uniform_discrete_support_count"]==352 and
      x["occurrence_factor_original_population_count"]==353 and
      x["bound_original_archive_metadata_and_dilution_exact"] is True and
      x["same_unit_cube_both_arms"] is True and x["twin_raw_weights_exact_both_arms"] is True and
      x["legacy_retained_normal_weights_same"] is True and
      x["new_evidence_estimator_executed"] is False and x["original_physical_model_parity_executed"] is True and
      x["actual_provider_requests"]==0 and x["raw_fits_reopened"] is False and
      x["raw_weights_serialized"] is False and x["calibrated_fap"] is None and
      x["calibrated_fpp"] is None and x["calibrated_nfpp"] is None and
      x["total_requested_latent_rows_including_zero_geometry"]==24582 and
      x["total_likelihood_parameter_rows_including_shape_padding"]==2648 and
      x["total_pytransit_forward_parameter_rows_including_primary_secondary"]==5296 and
      x["denied_audit_events"]["other_socket"]==x["denied_audit_events"]["other_child"]==0,"PHYSICAL_PARITY_RECEIPT")
    need([a["arm"] for a in x["arms"]]==list(ARMS),"PHYSICAL_PARITY_RECEIPT")
    for a,finite in zip(x["arms"],([6,92],[348,92])):
        need(a["finite_normal_twin"]==finite and a["continuous_latents_exact"] is True and
           a["discrete_indices_exact"] is True and a["target_limb_darkening_exact"] is True and
           a["original_companion_logprior_exact"] is True and a["rng_replay_exact"] is True and
           a["empty_geometry_negative_infinity"] is True and
           a["max_all_draw_log_weight_difference"]==[0,0] and
           a["max_reverse_partition_log_weight_difference"]==[0,0] and
           a["singleton_max_abs_differences"]==[[0,0],[0,0]],"PHYSICAL_PARITY_RECEIPT")
    return x

class TimeCensored(RuntimeError): pass
class RowCapExceeded(RuntimeError): pass

class PhysicalCounter:
    """One exact arm; charge every requested unit row, including zeros."""
    def __init__(self,np,transform,code,ml,bound,wall=ARM_WALL_LIMIT,budget=MODEL_ROW_BUDGET):
        self.np=np;self.transform=transform;self.code=code;self.ml=ml;self.bound=bound
        self.start_wall=time.perf_counter();self.start_cpu=time.process_time()
        self.wall=wall;self.budget=budget
        self.requested=0;self.evaluated=0;self.callbacks=0
        self.finite=0;self.zero=0;self.twin_finite=0
        self.geometric_rows=[0,0];self.singleton_calls=0;self.max_batch=0
        self.denied_time_rows=0;self.over_budget_request_rows=0
        self.timedout=False;self.rowcap=False;self.model_failed=False

    def observe(self,original,i):
        def wrapped(*args,**kwargs):
            # Includes extra identical singleton shape padding. Every original
            # normal/twin likelihood parameter row computes primary + secondary.
            self.geometric_rows[i]+=len(args[3])
            return original(*args,**kwargs)
        return wrapped

    def expired(self): return time.perf_counter()-self.start_wall>self.wall

    def __call__(self,u):
        np=self.np
        a=np.asarray(u,dtype=float)
        if a.ndim!=2 or a.shape[1]!=5 or len(a)==0:
            self.model_failed=True
            raise ValueError("PHYSICAL_CALLBACK_SHAPE")
        n=len(a)
        if self.requested+n>self.budget:
            self.rowcap=True;self.over_budget_request_rows+=n
            raise RowCapExceeded("PHYSICAL_CALLBACK_ROW_CAP")
        self.requested+=n;self.callbacks+=1
        self.max_batch=max(self.max_batch,n)
        self.singleton_calls+=int(n==1)
        if self.expired():
            self.timedout=True;self.denied_time_rows+=n
            raise TimeCensored("PHYSICAL_CALLBACK_TIME_CAP")
        try:
            # transform validates the unit domain and deterministic RNG. No
            # nonfinite values except genuine -inf support are permitted.
            result=self.transform.evaluate(self.code,self.ml,self.bound,a)
            normal,twin=result[0],result[1]
            need(normal.shape==twin.shape==(n,) and
              not np.isnan(normal).any() and not np.isposinf(normal).any() and
              not np.isnan(twin).any() and not np.isposinf(twin).any(),"PHYSICAL_RAW_WEIGHT_INVALID")
            self.evaluated+=n
            f=int(np.isfinite(normal).sum())
            z=int(np.isneginf(normal).sum())
            need(f+z==n,"PHYSICAL_RAW_WEIGHT_INVALID")
            self.finite+=f;self.zero+=z;self.twin_finite+=int(np.isfinite(twin).sum())
            rp.require_model_offline()
        except Exception:
            self.model_failed=True
            raise
        if self.expired():
            self.timedout=True
            raise TimeCensored("PHYSICAL_CALLBACK_TIME_CAP")
        # Never pass incidental twin weights to the estimator.
        return normal

    def summary(self):
        return {"requested_latent_rows":self.requested,
          "evaluated_latent_rows":self.evaluated,"callback_calls":self.callbacks,
          "finite_normal_rows":self.finite,"negative_infinity_normal_rows":self.zero,
          "incidental_twin_finite_rows":self.twin_finite,
          "normal_likelihood_parameter_rows_including_padding":self.geometric_rows[0],
          "incidental_twin_likelihood_parameter_rows_including_padding":self.geometric_rows[1],
          "total_likelihood_parameter_rows_including_padding":sum(self.geometric_rows),
          "actual_pytransit_forward_parameter_rows_primary_secondary":2*sum(self.geometric_rows),
          "singleton_callbacks":self.singleton_calls,"largest_callback_batch":self.max_batch,
          "rows_requested_after_deadline":self.denied_time_rows,
          "over_budget_request_rows_not_evaluated":self.over_budget_request_rows,
          "wall_seconds":time.perf_counter()-self.start_wall,
          "cpu_seconds":time.process_time()-self.start_cpu}

def physical_arm(np,transform,code,ml,bound,estimator,dynesty_module,method,seed,arm,ctx):
    with ctx:
        counter=PhysicalCounter(np,transform,code,ml,bound)
        originals=(ml.lnL_EB_p,ml.lnL_EB_twin_p)
        ml.lnL_EB_p=counter.observe(originals[0],0)
        ml.lnL_EB_twin_p=counter.observe(originals[1],1)
        try:
            result=estimator.run_estimator(method,counter,seed,budget=MODEL_ROW_BUDGET,
                                             dynesty_module=dynesty_module)
        except (TimeCensored,RowCapExceeded):
            result=None
        finally:
            ml.lnL_EB_p,ml.lnL_EB_twin_p=originals
    rp.require_model_offline()
    need(not counter.model_failed,"PHYSICAL_MODEL_FAILED")
    cost=counter.summary()
    need(cost["requested_latent_rows"]<=MODEL_ROW_BUDGET and
         cost["evaluated_latent_rows"]<=cost["requested_latent_rows"] and
         cost["finite_normal_rows"]+cost["negative_infinity_normal_rows"]==
         cost["evaluated_latent_rows"],"PHYSICAL_COST_ACCOUNTING")
    if counter.rowcap:
        # A proposed row larger than the fixed remaining budget is not run.
        # Treat this as a method budget failure, not a valid partial evidence.
        return {"arm":arm,"physical_cost":cost,"estimator_status":"ROW_BUDGET_CENSORED",
                "logz":None,"half_budget_logz":None,"estimator":None}
    if counter.timedout or counter.expired():
        return {"arm":arm,"physical_cost":cost,"estimator_status":"TIME_BUDGET_CENSORED",
                "logz":None,"half_budget_logz":None,"estimator":None}
    need(isinstance(result,dict),"PHYSICAL_ESTIMATOR_RESULT")
    need(result.get("method")==method and list(result.get("seed",[]))==list(seed) and
         result.get("calls")==cost["requested_latent_rows"] and
         result.get("callback_calls")==cost["callback_calls"] and
         result.get("completed_calls")==cost["evaluated_latent_rows"] and
         result.get("finite_calls")==cost["finite_normal_rows"] and
         result.get("zero_calls")==cost["negative_infinity_normal_rows"] and
         result.get("invalid_input_rows")==result.get("invalid_output_rows")==0,
         "PHYSICAL_COST_ACCOUNTING")
    # The final result is passed through a schema-specific aggregate filter
    # supplied below; no raw unit rows, log vectors or estimator particles.
    safe=safe_estimator_result(result)
    return {"arm":arm,"physical_cost":cost,"estimator_status":safe["status"],
            "logz":safe["logz"],"half_budget_logz":safe["half_budget_logz"],"estimator":safe}

STANDARD_FIELDS={"status","logz","half_budget_logz","half_budget_status","raw_gate_eligible",
    "raw_gate_pass","half_full_gate_pass","method","seed","budget","calls","callback_calls",
    "completed_calls","finite_calls","zero_calls","stage_calls","invalid_input_rows",
    "invalid_output_rows","blocked_budget_requests","wall_seconds","cpu_seconds",
    "process_peak_rss_kib","process_peak_rss_scope","numpy_version","scipy_version"}
METHOD_FIELDS={
    "adaptive_defensive_is":{"raw_ess","relative_mcse","raw_max","raw_top10","pilot_viability",
        "pilot_ess","evaluation_viability","proposal_components","proposal_fallback","pilot_calls",
        "evaluation_calls","half_full_abs_log_difference","kmeans_rng_api"},
    "smc":{"viability","incremental_min_ess","particle_ess","particle_max","particle_top10",
        "ancestry_ess","ancestry_unique","resamples","acceptance","scheduled_beta_at_half_budget"},
    "dynesty":{"init_calls","init_finite","initial_logvol","estimated_dlogz_remaining","dead",
        "stop_plateau","warnings","native_calls_committed","native_calls","model_logzerr",
        "posterior_quad_ess","posterior_quad_max","posterior_quad_top10","logweight_normalization_difference"},
}
STAGES={"initial","mutation","pilot","evaluation_half","evaluation_remaining",
        "initial_live","constrained_proposals"}
def safe_scalar(v):
    import numpy as np
    if v is None or isinstance(v,(bool,np.bool_)):return None if v is None else bool(v)
    if type(v) is int or isinstance(v,np.integer):return int(v)
    if isinstance(v,(float,np.floating)):
        need(math.isfinite(v),"PHYSICAL_AGGREGATE_NONFINITE")
        return float(v)
    if isinstance(v,str):
        need(re.fullmatch(r"[A-Za-z0-9_]{1,100}",v) is not None,"PHYSICAL_AGGREGATE_STRING")
        return v
    raise ValueError("PHYSICAL_AGGREGATE_TYPE")

def safe_estimator_result(result):
    method=result.get("method")
    need(method in METHODS and STANDARD_FIELDS<=set(result) and
         set(result)<=STANDARD_FIELDS|METHOD_FIELDS[method],"PHYSICAL_AGGREGATE_SCHEMA")
    need(isinstance(result["stage_calls"],dict) and set(result["stage_calls"])<=STAGES and
         all(type(x) is int and x>=0 for x in result["stage_calls"].values()) and
         sum(result["stage_calls"].values())==result["calls"],"PHYSICAL_STAGE_ACCOUNTING")
    need(type(result["budget"]) is int and result["budget"]==MODEL_ROW_BUDGET and
         type(result["seed"]) is list and len(result["seed"])==5 and
         all(type(x) is int and 0<=x<2**32 for x in result["seed"]),"PHYSICAL_AGGREGATE_SCHEMA")
    finished=result["status"] in ("COMPLETE","DLOGZ_STOP")
    if finished:
        need(isinstance(result["logz"],(int,float)) and math.isfinite(result["logz"]) and
             result["completed_calls"]==result["calls"] and
             (method=="dynesty" or result["calls"]==MODEL_ROW_BUDGET),"PHYSICAL_AGGREGATE_EVIDENCE")
    else:
        need(result["logz"] is None and result["half_budget_logz"] is None,
             "PHYSICAL_AGGREGATE_EVIDENCE")
    out={}
    for k,v in result.items():
        if k=="seed":out[k]=list(v)
        elif k=="stage_calls":out[k]=dict(v)
        elif k in ("numpy_version","scipy_version"):
            wanted="1.26.4" if k=="numpy_version" else "1.13.1"
            need(v==wanted,"PHYSICAL_DEPENDENCY_VERSION")
            out[k]=v
        elif k=="warnings":
            # Only category counts retained; never warning messages or data.
            need(isinstance(v,list),"PHYSICAL_AGGREGATE_TYPE")
            counts={}
            for category in v:
                c=safe_scalar(category)
                need(isinstance(c,str),"PHYSICAL_AGGREGATE_TYPE")
                counts[c]=counts.get(c,0)+1
            out["warning_category_counts"]=counts
        else:out[k]=safe_scalar(v)
    return out

ESTIMATOR_SHA="e699718c0a2c413a133eeda0339b4078c473bac35acc439031598cb39e3ce26b"
DYNESTY_WHEEL_SHA="ff7d1e13d07c86d82a98bb3f3415cc593f32e6b9eada0bbb27c8fe6e7339311b"
DYNESTY_WHEEL_SIZE=110847
KNOWN_MANIFESTS={
    "deb-estimator-known-integral-benchmarks-20261225":"e0cbaf1fe2324b8e7f5f2fe278233ceeeba7737dff6733455c664a77714bb60b",
    "deb-estimator-dynesty-known-integral-20261225":"300cabd659ecf2383562b240202971f24a08a6f0a5ebbc40088cf9bc2ebd5ad6",
}
def verified_known_integrals():
    for directory,h in KNOWN_MANIFESTS.items():
        d=HERE.parent/directory
        manifest=d/"SHA256SUMS.txt"
        need(manifest.is_file() and not manifest.is_symlink() and sha(manifest.read_bytes())==h,
             "KNOWN_INTEGRAL_PIN")
        seen=set()
        for line in manifest.read_text().splitlines():
            digest,name=line.split(None,1)
            need(pathlib.Path(name).name==name and name not in seen,"KNOWN_INTEGRAL_PIN")
            seen.add(name)
            item=d/name
            need(item.is_file() and not item.is_symlink() and sha(item.read_bytes())==digest,
                 "KNOWN_INTEGRAL_PIN")
        need(seen,"KNOWN_INTEGRAL_PIN")
    # These synthetic numerical comparisons included failures. Custody and
    # review permit a bounded real diagnostic, not claiming method validation.
    r=HERE.parent/"deb-estimator-dynesty-known-integral-20261225/results.json"
    need(sha(r.read_bytes())=="7be41c740e21d28c075114e41a676602d4558b41e4eb06d2f6820adf0acda8bf","KNOWN_INTEGRAL_PIN")
    x=json.loads(r.read_bytes())
    need({z["case"]:(z["n"],z["fail"]) for z in x["sums"]}==
         {"narrow":(12,0),"multimodal":(4,8),"hard":(12,0)},"KNOWN_INTEGRAL_SCOPE")

def verified_estimator():
    source=HERE/"estimators.py"
    need(source.is_file() and not source.is_symlink() and sha(source.read_bytes())==ESTIMATOR_SHA,
         "ESTIMATOR_SOURCE_PIN")
    spec=importlib.util.spec_from_file_location("verified_physical_estimators",source)
    need(spec is not None and spec.loader is not None,"ESTIMATOR_SOURCE_PIN")
    module=importlib.util.module_from_spec(spec);spec.loader.exec_module(module)
    need(tuple(module.METHODS)==METHODS and tuple(module.ARMS)==ARMS and
         module.BUDGET==MODEL_ROW_BUDGET and module.WHEEL_SHA==DYNESTY_WHEEL_SHA,
         "ESTIMATOR_SCOPE")
    return module

def complete(method,rep,wheel_path):
    need(method in METHODS and type(rep) is int and 0<=rep<4,"PHYSICAL_METHOD_SCOPE")
    verified_parity()
    verified_known_integrals()
    need(sha((HERE/"estimators.py").read_bytes())==ESTIMATOR_SHA,"ESTIMATOR_SOURCE_PIN")
    # Reuse the earlier exact fixture binding and installed original model.
    # Factory installs the same offline guard. No real parity/model rerun here.
    import run_convergence as cv
    need(sha((CONVERGENCE/"run_convergence.py").read_bytes())==parity.CONVERGENCE_SOURCE_SHA,
         "PHYSICAL_PARITY_PIN")
    factory,_=cv.verified_fixture_factory()
    _,execute,_,archive_manifest,package,Coverage,np,ml=factory()
    rp.STAGE="IMPORT_PHYSICAL_ESTIMATOR"
    import deb_transform as transform
    import triceratops.likelihoods as ll
    from secondary_gate import scoped_unobserved_likelihoods
    estimator=verified_estimator()
    dynesty_module=None
    if method=="dynesty":
        raw=pathlib.Path(wheel_path).read_bytes()
        need(len(raw)==DYNESTY_WHEEL_SIZE and sha(raw)==DYNESTY_WHEEL_SHA,"DYNESTY_WHEEL_PIN")
        dynesty_module=estimator.load_verified_dynesty_wheel(raw)
    rp.STAGE="PINNED_PACKAGE_VALIDATION"
    need(sha((package/"_numerics.py").read_bytes())==cv.NUMERICS_SHA,"NUMERICS_SOURCE_SHA")
    code=transform.extracted_code(package/"marginal_likelihoods.py")
    rp.STAGE="BIND_ARCHIVED_ARGUMENTS"
    bound=parity.bind_archived_call(execute,ml,np)
    seed=estimator.replicate_seed(method,rep)
    need(seed==[20261225,0x444542,0x5631,METHODS.index(method),rep],"ESTIMATOR_SEED")
    rp.STAGE="PHYSICAL_COMPARISON"
    scope=Coverage("UNOBSERVED_SECONDARY_INPUT",rp.EXPECTED_SHA[f"{rp.TIC}/bins.tsv"])
    legacy=physical_arm(np,transform,code,ml,bound,estimator,dynesty_module,method,seed,
                        ARMS[0],contextlib.nullcontext())
    treated=physical_arm(np,transform,code,ml,bound,estimator,dynesty_module,method,seed,
                         ARMS[1],scoped_unobserved_likelihoods(ll,ml,scope))
    rp.STAGE="POST_INTEGRITY"
    rp.require_model_offline()
    need(rp.validate_inputs()==archive_manifest,"POST_ARCHIVE_MUTATION")
    need(all(sha((package/p).read_bytes())==h for p,h in rp.PACKAGE_PINS.items()) and
         sha((package/"_numerics.py").read_bytes())==cv.NUMERICS_SHA,"POST_PACKAGE_MUTATION")
    verified_parity();verified_known_integrals()
    need(sha((HERE/"estimators.py").read_bytes())==ESTIMATOR_SHA,"ESTIMATOR_SOURCE_PIN")
    finished=all(a["estimator_status"] in ("COMPLETE","DLOGZ_STOP") and
        isinstance(a["logz"],(int,float)) and math.isfinite(a["logz"]) for a in (legacy,treated))
    return {"outcome":"COMPLETE_BOUNDED_PHYSICAL_DEB_DIAGNOSTIC" if finished else
                     "BOUNDED_PHYSICAL_DEB_PAIR_INCOMPLETE_OR_CENSORED",
        "scope":"ONE_PUBLIC_ARCHIVED_DEB_ORDINARY_RAW_EVIDENCE_ONLY",
        "method":method,"replicate":rep,"seed":seed,"unit_dimension":5,
        "max_requested_rows_per_arm":MODEL_ROW_BUDGET,"wall_limit_seconds_per_arm":ARM_WALL_LIMIT,
        "paired_initial_seed_equal":True,"paired_rng_trajectory_claimed":False,
        "paired_delta_raw_logz":treated["logz"]-legacy["logz"] if finished else None,
        "arms":[legacy,treated],"physical_probability_status":"NOT_COMPUTED",
        "incidental_twin_estimated":False,"actual_provider_requests":0,
        "raw_fits_reopened":False,"raw_weights_serialized":False,
        "denied_audit_events":rp.offline_counts(),"calibrated_fap":None,
        "calibrated_fpp":None,"calibrated_nfpp":None}

if __name__=="__main__":
    try:
        need(len(sys.argv)==4,"PHYSICAL_METHOD_SCOPE")
        with contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
            result=complete(sys.argv[1],int(sys.argv[2]),sys.argv[3])
        print(json.dumps(result,sort_keys=True,allow_nan=False))
    except Exception as e:
        allowed={"PHYSICAL_METHOD_SCOPE","PHYSICAL_PARITY_PIN","PHYSICAL_PARITY_RECEIPT",
            "KNOWN_INTEGRAL_PIN","KNOWN_INTEGRAL_SCOPE","PHYSICAL_CALLBACK_SHAPE",
            "PHYSICAL_CALLBACK_ROW_CAP","PHYSICAL_CALLBACK_TIME_CAP","PHYSICAL_RAW_WEIGHT_INVALID",
            "PHYSICAL_MODEL_FAILED","PHYSICAL_COST_ACCOUNTING","PHYSICAL_ESTIMATOR_RESULT",
            "PHYSICAL_AGGREGATE_SCHEMA","PHYSICAL_AGGREGATE_NONFINITE","PHYSICAL_AGGREGATE_STRING",
            "PHYSICAL_AGGREGATE_TYPE","PHYSICAL_STAGE_ACCOUNTING","PHYSICAL_AGGREGATE_EVIDENCE",
            "PHYSICAL_DEPENDENCY_VERSION","ESTIMATOR_SOURCE_PIN","ESTIMATOR_SCOPE","DYNESTY_WHEEL_PIN",
            "NUMERICS_SOURCE_SHA","ESTIMATOR_SEED","POST_ARCHIVE_MUTATION","POST_PACKAGE_MUTATION",
            "MODEL_EXTERNAL_ATTEMPT_DENIED","OFFLINE_RUN_NETWORK_OR_CHILD_DENIED",
            "BIND_AST_SCOPE","BIND_CLOSURE","BIND_ARG_ORDER","BIND_FROZEN_SCOPE",
            "BIND_ARCHIVE_METADATA","BIND_ARCHIVE_DILUTION"}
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
