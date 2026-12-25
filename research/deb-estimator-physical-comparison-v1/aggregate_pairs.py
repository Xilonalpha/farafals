"""Complete-roster bounded physical DEB comparison summary; no model calls."""
import hashlib
import importlib.util
import itertools
import json
import math
import pathlib
import statistics
import sys

HERE=pathlib.Path(__file__).resolve().parent
ESTIMATOR_SHA="e699718c0a2c413a133eeda0339b4078c473bac35acc439031598cb39e3ce26b"
from pair_receipt import validate,METHODS,ARMS,OUTCOMES
COST_KEYS=("requested_latent_rows","evaluated_latent_rows",
    "normal_likelihood_parameter_rows_including_padding",
    "incidental_twin_likelihood_parameter_rows_including_padding",
    "actual_pytransit_forward_parameter_rows_primary_secondary",
    "wall_seconds","cpu_seconds")
DIAGNOSTICS={
    "adaptive_defensive_is":("raw_ess","relative_mcse","raw_max","raw_top10","pilot_viability",
        "pilot_ess","evaluation_viability","proposal_components","proposal_fallback","kmeans_rng_api",
        "raw_gate_pass","half_full_gate_pass","half_full_abs_log_difference"),
    "smc":("viability","incremental_min_ess","particle_ess","particle_max","particle_top10",
        "ancestry_ess","ancestry_unique","resamples","acceptance","scheduled_beta_at_half_budget"),
    "dynesty":("init_calls","init_finite","initial_logvol","estimated_dlogz_remaining","dead",
        "stop_plateau","native_calls_committed","native_calls","model_logzerr",
        "posterior_quad_ess","posterior_quad_max","posterior_quad_top10","warning_category_counts",
        "logweight_normalization_difference"),
}
def need(ok,reason):
    if not ok:raise ValueError(reason)
def sha(b):return hashlib.sha256(b).hexdigest()

def module():
    p=HERE/"estimators.py"
    need(sha(p.read_bytes())==ESTIMATOR_SHA,"AGGREGATE_ESTIMATOR_PIN")
    s=importlib.util.spec_from_file_location("verified_aggregate_estimators",p)
    m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m

def empty(method,rep,status):
    return {"method":method,"seed":[20261225,0x444542,0x5631,METHODS.index(method),rep],
            "status":status,"logz":None,"half_budget_logz":None}
def arm_record(method,rep,row):
    result=row["estimator"]
    if result is None: return empty(method,rep,row["estimator_status"])
    need(result["method"]==method and result["seed"]==empty(method,rep,"")["seed"] and
         result["status"]==row["estimator_status"] and result["logz"]==row["logz"] and
         result["half_budget_logz"]==row["half_budget_logz"],"AGGREGATE_RESULT_SCOPE")
    return result

def complete(root,expected_head):
    est=module()
    expected={(m,r) for m in METHODS for r in range(4)}
    actual=set()
    pairs={}
    for path in root.glob("deb-physical-*"):
        if not path.is_dir():continue
        name=path.name.removeprefix("deb-physical-")
        method,rep=name.rsplit("-",1);rep=int(rep)
        key=(method,rep)
        need(key in expected and key not in actual,"AGGREGATE_ARTIFACT_ROSTER");actual.add(key)
        raw=(path/"RECEIPT.json").read_bytes()
        receipt=json.loads(raw)
        need(receipt["method"]==method and receipt["replicate"]==rep and
             receipt["head_sha"]==expected_head,"AGGREGATE_RECEIPT_SCOPE")
        status=receipt["status"]
        x=None
        if receipt["result_sha256"] is not None:
            data=(path/"RESULT.json").read_bytes()
            need(sha(data)==receipt["result_sha256"] and len(data)==receipt["result_bytes"],
                 "AGGREGATE_PAYLOAD_SHA")
            x=json.loads(data)
            validate(x,method,rep,receipt["process_exit_code"])
        if status=="MODEL_RESULT":
            need(receipt["process_exit_code"]==0 and x is not None and x["outcome"] in OUTCOMES,
                 "AGGREGATE_RESULT_SCOPE")
            both=all(a["estimator_status"] in ("COMPLETE","DLOGZ_STOP") for a in x["arms"])
            want=x["arms"][1]["logz"]-x["arms"][0]["logz"] if both else None
            need(x["paired_delta_raw_logz"]==want,"AGGREGATE_PAIR_DELTA")
        else:
            need(status in ("PROCESS_TIMEOUT","MISSING_OR_INVALID_RESULT","MODEL_PROCESS_FAILURE"),
                 "AGGREGATE_RECEIPT_SCOPE")
            x=None
        pairs[key]=(receipt,x,sha(raw))
    result={"scope":"ONE_PUBLIC_ARCHIVED_DEB_ORDINARY_RAW_EVIDENCE_ONLY",
      "outcome":"COMPLETE_ROSTER_WITH_EXPLICIT_MISSING_OR_CENSORED",
      "head_sha":expected_head,"expected_pairs":12,"artifact_receipts":len(actual),
      "missing_pair_artifacts":12-len(actual),"method_results":{},
      "pair_custody":[],"calibrated_fap":None,"calibrated_fpp":None,"calibrated_nfpp":None,
      "physical_probability_status":"NOT_COMPUTED","method_selection":"NONE_AUTOMATIC_REVIEW_REQUIRED"}
    for m in METHODS:
        rows={a:[] for a in ARMS};costs={a:[] for a in ARMS}
        for rep in range(4):
            receipt,x,digest=pairs.get((m,rep),(None,None,None))
            status=receipt["status"] if receipt else "MISSING_RUN_ARTIFACT"
            result["pair_custody"].append({"method":m,"replicate":rep,"status":status,
                "receipt_sha256":digest,"result_sha256":receipt["result_sha256"] if receipt else None})
            if x is not None:
                for a,row in zip(ARMS,x["arms"]):
                    rows[a].append(arm_record(m,rep,row));costs[a].append(row["physical_cost"])
            else:
                for a in ARMS:rows[a].append(empty(m,rep,status));costs[a].append(None)
        summary=est.summarize_paired(m,rows)
        cost_summary={}
        diagnostics={}
        for a in ARMS:
            rr=rows[a];cc=costs[a];known=[c for c in cc if c is not None]
            counts={s:sum(r["status"]==s for r in rr) for s in sorted({r["status"] for r in rr})}
            cost_summary[a]={"status_counts":counts,"known_arm_costs":len(known),
                "missing_arm_costs":4-len(known),
                "known_cost_subtotals_not_imputed":{k:sum(c[k] for c in known) for k in COST_KEYS},
                "per_replicate_costs":cc}
            diagnostics[a]=[{"replicate":i,"status":r["status"],"logz":r["logz"],
                "half_budget_logz":r.get("half_budget_logz"),"charged_rows":r.get("calls"),
                **{k:r.get(k) for k in DIAGNOSTICS[m]}} for i,r in enumerate(rr)]
        gate=all(summary["arms"][a]["logz_range_gate_pass"] is True for a in ARMS) and summary["paired_delta_range_gate_pass"] is True
        result["method_results"][m]={"four_seed_and_paired_range_checks_pass":gate,
           "frozen_protocol_summary":summary,"cost_summary":cost_summary,"per_replicate_diagnostics":diagnostics}
    # Agreement comparisons are made only when BOTH methods have all four
    # completed replicate estimates in that arm; no complete-case mean.
    result["cross_method_evidence_agreement"]=[]
    for a in ARMS:
        for x,y in itertools.combinations(METHODS,2):
            r1=result["method_results"][x]["frozen_protocol_summary"]["arms"][a]
            r2=result["method_results"][y]["frozen_protocol_summary"]["arms"][a]
            eligible=r1["complete"]==r2["complete"]==4
            result["cross_method_evidence_agreement"].append({"arm":a,"method_a":x,"method_b":y,
              "all_four_replicates_both_complete":eligible,
              "difference_log_mean_evidence":r1["log_mean_evidence"]-r2["log_mean_evidence"] if eligible else None})
    return result

if __name__=="__main__":
    try:
        x=complete(pathlib.Path(sys.argv[1]),sys.argv[2])
        out=pathlib.Path(sys.argv[3]);out.write_text(json.dumps(x,sort_keys=True,allow_nan=False)+"\n")
        print(json.dumps({k:v for k,v in x.items() if k not in ("pair_custody","method_results")},sort_keys=True,allow_nan=False))
        for key,value in x["method_results"].items():
            print(key,json.dumps(value,sort_keys=True,allow_nan=False))
    except Exception as e:
        allowed={"AGGREGATE_ESTIMATOR_PIN","AGGREGATE_ARTIFACT_ROSTER","AGGREGATE_RECEIPT_SCOPE",
                 "AGGREGATE_PAYLOAD_SHA","AGGREGATE_RESULT_SCOPE","AGGREGATE_PAIR_DELTA"}
        print(json.dumps({"outcome":str(e) if type(e) is ValueError and str(e) in allowed else
                          "AGGREGATE_INTEGRITY_FAILURE","physical_probability_status":"NOT_COMPUTED",
                          "calibrated_fap":None,"calibrated_fpp":None,"calibrated_nfpp":None},sort_keys=True))
        raise SystemExit(1)
