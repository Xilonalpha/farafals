"""Validate and preserve one safe public physical-comparison process receipt."""
import hashlib
import json
import pathlib
import re
import sys

METHODS=("adaptive_defensive_is","smc","dynesty")
ARMS=("LEGACY_REFERENCE","UNOBSERVED_SECONDARY_INPUT")
OUTCOMES=("COMPLETE_BOUNDED_PHYSICAL_DEB_DIAGNOSTIC",
          "BOUNDED_PHYSICAL_DEB_PAIR_INCOMPLETE_OR_CENSORED")
def need(ok): 
    if not ok: raise ValueError("PHYSICAL_PAIR_RECEIPT_INVALID")
def sha(b):return hashlib.sha256(b).hexdigest()

def validate(x,method,rep,rc):
    need(isinstance(x,dict) and x.get("actual_provider_requests")==0 and
         x.get("calibrated_fap") is None and x.get("calibrated_fpp") is None and
         x.get("calibrated_nfpp") is None)
    if rc!=0:
        need(x["outcome"] not in OUTCOMES)
        need(set(x)<= {"outcome","stage","exception_class","denied_audit_events",
            "actual_provider_requests","calibrated_fap","calibrated_fpp","calibrated_nfpp"})
        return
    need(x["outcome"] in OUTCOMES and x["scope"]=="ONE_PUBLIC_ARCHIVED_DEB_ORDINARY_RAW_EVIDENCE_ONLY"
        and x["method"]==method and x["replicate"]==rep and
        x["seed"]==[20261225,0x444542,0x5631,METHODS.index(method),rep] and
        x["unit_dimension"]==5 and x["max_requested_rows_per_arm"]==32768 and
        x["wall_limit_seconds_per_arm"]==240.0 and
        x["raw_fits_reopened"] is False and x["raw_weights_serialized"] is False and
        x["incidental_twin_estimated"] is False and
        x["physical_probability_status"]=="NOT_COMPUTED" and
        x["denied_audit_events"]["other_socket"]==x["denied_audit_events"]["other_child"]==0 and
        [a["arm"] for a in x["arms"]]==list(ARMS))
    for a in x["arms"]:
        cost=a["physical_cost"]
        need(cost["requested_latent_rows"]<=32768 and
             cost["evaluated_latent_rows"]<=cost["requested_latent_rows"] and
             cost["actual_pytransit_forward_parameter_rows_primary_secondary"]==
                 2*cost["total_likelihood_parameter_rows_including_padding"] and
             cost["total_likelihood_parameter_rows_including_padding"]==
                 cost["normal_likelihood_parameter_rows_including_padding"]+
                 cost["incidental_twin_likelihood_parameter_rows_including_padding"])
        if a["estimator_status"] not in ("COMPLETE","DLOGZ_STOP"):
            need(a["logz"] is None and a["half_budget_logz"] is None)

def main():
    method=sys.argv[1];rep=int(sys.argv[2]);head=sys.argv[3];rc=int(sys.argv[4])
    raw=pathlib.Path(sys.argv[5]);out=pathlib.Path(sys.argv[6])
    need(method in METHODS and 0<=rep<4 and re.fullmatch(r"[a-f0-9]{40}",head) is not None)
    need(out.is_dir())
    record={"method":method,"replicate":rep,"head_sha":head,"process_exit_code":rc,
            "result_sha256":None,"result_bytes":None,"status":"PROCESS_TIMEOUT" if rc==124 else "MISSING_OR_INVALID_RESULT"}
    if rc!=124 and raw.is_file() and 0<raw.stat().st_size<=65536:
        b=raw.read_bytes()
        try:x=json.loads(b);validate(x,method,rep,rc)
        except (ValueError,TypeError,KeyError,IndexError):x=None
        if x is not None:
            (out/"RESULT.json").write_bytes(b)
            record.update(result_sha256=sha(b),result_bytes=len(b),
                          status="MODEL_RESULT" if rc==0 else "MODEL_PROCESS_FAILURE")
            print(json.dumps(x,sort_keys=True,allow_nan=False))
    (out/"RECEIPT.json").write_text(json.dumps(record,sort_keys=True,allow_nan=False)+"\n")
    print("PAIR_RECEIPT",json.dumps(record,sort_keys=True))
    if rc!=0 or record["status"]!="MODEL_RESULT":raise SystemExit(1)

if __name__=="__main__":main()
