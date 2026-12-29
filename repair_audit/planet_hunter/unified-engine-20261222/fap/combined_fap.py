#!/usr/bin/env python3
"""Offline structural gate for registered combined full-worker endpoints.

No input is presumed independently adjudicated by this program. Passing a numeric
screen is CONDITIONAL ONLY; local FAP remains disabled. No surrogate controls
can enter the null denominator. See CONTRACT.md.
"""
import argparse, bisect, hashlib, json, math, sys
from fractions import Fraction
from pathlib import Path

SCHEMA="SINTESYS_COMBINED_FAP_PLAN_V1"
LABEL="NO_KNOWN_TRANSIT_OR_ECLIPSE_AFTER_INDEPENDENT_REVIEW"
ENGINEERING="ENGINEERING_ONLY"
ADJUDICATED="EXTERNALLY_ADJUDICATED_NULL"
SPLITS={"TRAIN","REFERENCE","VALIDATION","POSITIVE"}
NULL_SPLITS=SPLITS-{"POSITIVE"}

def require(ok,msg):
    if not ok: raise ValueError(msg)

def digest(b):return hashlib.sha256(b).hexdigest()

def issha(s,n=64):
    return isinstance(s,str) and len(s)==n and all(c in "0123456789abcdef" for c in s)

def text(v): return isinstance(v,str) and bool(v.strip()) and v==v.strip()
def finite(v):return type(v) in (float,int) and math.isfinite(v)
def keyset(obj,expected,msg):
    require(isinstance(obj,dict) and set(obj)==set(expected),msg)

def load_pinned(path,pin):
    b=Path(path).read_bytes()
    require(issha(pin) and digest(b)==pin,"unmatched pinned JSON")
    def unique(items):
        d={}
        for k,v in items:
            require(k not in d,"duplicate JSON key")
            d[k]=v
        return d
    def reject(s):raise ValueError("nonfinite JSON constant:"+s)
    return json.loads(b,object_pairs_hook=unique,parse_constant=reject)

def canonical(o):
    return (json.dumps(o,sort_keys=True,indent=2,allow_nan=False)+"\n").encode()

def verify_artifact(root,record):
    keyset(record,["file","sha256"],"invalid artifact reference")
    require(text(record["file"]) and issha(record["sha256"]),"invalid artifact name/digest")
    root=Path(root).resolve()
    p=(root/record["file"]).resolve()
    require(p.is_relative_to(root) and p.is_file(),"artifact outside bundle or missing")
    h=hashlib.sha256()
    with p.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""):h.update(chunk)
    require(h.hexdigest()==record["sha256"],"artifact hash mismatch")
    return record["sha256"]

def validate_plan(p):
    keyset(p,["schema","purpose","source_commit","policy_sha256","worker_entry","mode",
              "cap","tail_error","operating_rank","external_plan_reference",
              "population_reference","dependence_reference","adjudication_reference","prior_stage",
              "counts","channels","targets"],"invalid plan fields")
    require(p["schema"]==SCHEMA and p["purpose"] in {ENGINEERING,ADJUDICATED},"plan schema/purpose")
    require(issha(p["source_commit"],40) and issha(p["policy_sha256"]),"unfrozen source/policy")
    require(all(text(p[k]) for k in ["worker_entry","external_plan_reference","population_reference",
          "dependence_reference","adjudication_reference"]),"missing external design references")
    require(p["mode"] in {"FIXED_UNION","TRAINED_RANK_MAX"},"unknown mode")
    require(p["cap"] in (.01,.001) and finite(p["tail_error"]) and 0<p["tail_error"]<=.05,
            "acceptance cap/error")
    require(finite(p["operating_rank"]) and 0<p["operating_rank"]<=p["cap"],"rank design")
    if p["cap"]==.001 and p["purpose"]==ADJUDICATED:
        keyset(p["prior_stage"],["artifact","external_approval_reference"],"0.1% requires separately approved 1% stage")
        require(text(p["prior_stage"]["external_approval_reference"]),"missing external 1% approval reference")
    else:
        require(p["prior_stage"] is None,"prior stage unexpected")
    keyset(p["counts"],SPLITS,"split counts must be frozen")
    require(all(type(n) is int and n>=0 for n in p["counts"].values()),"invalid planned count")
    require(p["counts"]["VALIDATION"]>0,"empty validation")
    if p["mode"]=="FIXED_UNION":
        require(not p["counts"]["TRAIN"] and not p["counts"]["REFERENCE"],"union is fixed before data")
    else:
        require(p["counts"]["TRAIN"]>0 and p["counts"]["REFERENCE"]>0,"need separate train/reference")
        require((p["counts"]["REFERENCE"]+1)*p["operating_rank"]>=1,"reference resolution too low")
        if p["purpose"]==ADJUDICATED:
            strict=(10000,12000) if p["cap"]==.01 else (100000,120000)
            require((p["counts"]["REFERENCE"],p["counts"]["VALIDATION"])==strict and
                    p["tail_error"]<=.025 and Fraction(str(p["operating_rank"]))==Fraction(7,10)*Fraction(str(p["cap"])),"existing strict design not met")
    channels={}
    for c in p["channels"]:
        keyset(c,["id","role","statistic","slots"],"invalid channel")
        require(text(c["id"]) and c["id"] not in channels and text(c["statistic"]) and
                c["role"] in {"ACTIVE","SHADOW"},"channel identity/role")
        slots={}
        for s in c["slots"]:
            keyset(s,["id","fixed_scopes","terminal_reasons","skip_reasons"],"invalid slot")
            require(text(s["id"]) and s["id"] not in slots,"duplicate slot")
            for name in ["fixed_scopes","terminal_reasons","skip_reasons"]:
                g=s[name]
                require(isinstance(g,list) and all(text(x) for x in g) and len(g)==len(set(g)),"invalid scope/reason")
            require(bool(s["terminal_reasons"]),"empty terminal policy")
            require(set(s["skip_reasons"])<={"REGISTERED_BRANCH_NOT_REACHED","REGISTERED_POLICY_CONDITION_FALSE"},
                    "technical errors are not skips")
            slots[s["id"]]=s
        require(bool(slots),"channel missing planned invocations")
        channels[c["id"]]=(c,slots)
    require(any(c["role"]=="ACTIVE" for c,_ in channels.values()),"no active methods")
    targets={};blocks=set();reviews=set();products=set();product_ids=set()
    for t in p["targets"]:
        keyset(t,["tic","split","block","label","review_reference","review_record","A","B"],"invalid target")
        tic=t["tic"]; block=t["block"]
        require(type(tic) is int and tic>0 and tic not in targets and t["split"] in SPLITS,"duplicate/invalid TIC")
        require(text(block) and block.casefold() not in blocks,"shared/invalid dependence block")
        blocks.add(block.casefold())
        require(text(t["review_reference"]),"missing review citation")
        keyset(t["review_record"],["file","sha256"],"review record")
        h=t["review_record"]["sha256"]
        require(issha(h) and h not in reviews,"shared/missing review evidence")
        reviews.add(h)
        expected="KNOWN_PLANET_CONTROL" if t["split"]=="POSITIVE" else LABEL
        if p["purpose"]==ADJUDICATED:require(t["label"]==expected,"nonadjudicated or surrogate target")
        else:require(t["label"]=="SYNTHETIC_TEST_ONLY","engineering fixtures only in this gate")
        # A/B raw products are SHA-pinned and unique across every unit. A/B must
        # be disjoint; target/reduction equivalence and epoch separation need review.
        for side in ["A","B"]:
            require(isinstance(t[side],list) and t[side],"missing raw discovery/holdout product")
            for row in t[side]:
                keyset(row,["product_id","sha256"],"invalid raw product")
                require(text(row["product_id"]) and issha(row["sha256"]) and row["sha256"] not in products and row["product_id"].casefold() not in product_ids,
                        "shared/missing product")
                products.add(row["sha256"]);product_ids.add(row["product_id"].casefold())
        targets[tic]=t
    require(all(sum(t["split"]==k for t in targets.values())==n for k,n in p["counts"].items()),
            "roster count not frozen")
    return channels,targets

def check_prior_stage(p,targets,root):
    prior=p["prior_stage"]
    if prior is None:return
    art=prior["artifact"]
    verify_artifact(root,art)
    r=load_pinned(Path(root)/art["file"],art["sha256"])
    require(r.get("schema")=="SINTESYS_COMBINED_FAP_ASSESSMENT_V1" and r.get("cap")==.01 and
            r.get("source_commit")==p["source_commit"] and r.get("policy_sha256")==p["policy_sha256"] and
            r.get("worker_entry")==p["worker_entry"] and r.get("conditional_numeric_screen_pass") is True,
            "prior 1% assessment missing or different pipeline")
    require(isinstance(r.get("roster_tics"),list) and isinstance(r.get("roster_blocks"),list) and
            isinstance(r.get("roster_product_hashes"),list),"prior 1% roster identity absent")
    require(not set(targets)&set(r["roster_tics"]) and
            not {t["block"].casefold() for t in targets.values()}&set(r["roster_blocks"]) and
            not {v["sha256"] for t in targets.values() for side in ["A","B"] for v in t[side]}&set(r["roster_product_hashes"]),
            "0.1% reuses a prior 1% target/block/product")
    # External approval reference is required but program cannot authenticate scientific approval.

def verify_ledger(p,plan_sha,ledger,root,phase):
    channels,targets=validate_plan(p)
    check_prior_stage(p,targets,root)
    keyset(ledger,["schema","plan_sha256","phase","rule_sha256","assembly_reference","entries","decisions"],"invalid ledger")
    require(ledger["schema"]=="SINTESYS_COMBINED_FAP_LEDGER_V1" and ledger["plan_sha256"]==plan_sha
            and ledger["phase"]==phase and text(ledger["assembly_reference"]),"ledger plan/phase")
    if phase=="DEVELOPMENT":
        require(ledger["rule_sha256"] is None and ledger["decisions"]==[],"development used validation or rule")
        permitted={"TRAIN","REFERENCE"}
    elif phase=="VALIDATION":
        require(issha(ledger["rule_sha256"]),"validation missing frozen rule")
        permitted={"VALIDATION","POSITIVE"}
    else: raise ValueError("bad phase")
    for t in targets.values():
        if t["split"] in permitted: verify_artifact(root,t["review_record"])
    slots={}
    for r in ledger["entries"]:
        keyset(r,["tic","channel","slot","source_commit","policy_sha256","worker_entry",
                  "A","B","status","reason","scope_trace","score","alarm","raw_receipt","selection_receipt"],
               "invalid terminal entry")
        tic=r["tic"];ch=r["channel"];slot=r["slot"]
        require(tic in targets and targets[tic]["split"] in permitted and ch in channels and slot in channels[ch][1],
                "unregistered invocation or split leakage")
        require(type(tic) is int and (tic,ch,slot) not in slots,"duplicate invocation")
        t=targets[tic]; c,s=channels[ch][0],channels[ch][1][slot]
        require(r["source_commit"]==p["source_commit"] and r["policy_sha256"]==p["policy_sha256"] and
                r["worker_entry"]==p["worker_entry"] and r["A"]==t["A"] and r["B"]==t["B"],"source/input mismatch")
        verify_artifact(root,r["raw_receipt"])
        require(r["status"] in {"COMPLETE","POLICY_SKIP","UNRESOLVED"} and text(r["reason"]),"bad terminal state")
        traces=r["scope_trace"]
        require(isinstance(traces,list),"missing execution trace")
        ids=set()
        for tr in traces:
            keyset(tr,["scope","state","expected","executed"],"invalid scope trace")
            require(text(tr["scope"]) and tr["scope"] not in ids and tr["state"] in {"COMPLETE","UNRESOLVED"},
                    "duplicated/invalid scope")
            require(type(tr["expected"]) is int and type(tr["executed"]) is int and
                    0<=tr["executed"]<=tr["expected"],"invalid scope counts")
            ids.add(tr["scope"])
        if r["status"]=="COMPLETE":
            require(r["reason"] in s["terminal_reasons"] and bool(traces) and set(s["fixed_scopes"])<=ids and
                    all(tr["state"]=="COMPLETE" and tr["expected"]==tr["executed"] and tr["expected"]>0 for tr in traces),
                    "claimed complete with missing/unexecuted search scope")
            require(r["score"] is None or finite(r["score"]) and r["score"]>=0,"invalid score")
            require(type(r["alarm"]) is bool,"missing observed final decision")
            require(not (r["alarm"] and r["score"] is None) or p["mode"]=="FIXED_UNION","ranked alarm without eligible score")
            # Must be available if any selection was scored. A pinned pre-B
            # discovery receipt is necessary, not proof it was created first.
            if r["score"] is not None or r["alarm"]:verify_artifact(root,r["selection_receipt"])
            else:require(r["selection_receipt"] is None,"absent score has selection receipt")
        else:
            require(r["score"] is None and r["alarm"] is None and r["selection_receipt"] is None,"noncomplete decision/score")
            if r["status"]=="POLICY_SKIP":
                require(r["reason"] in s["skip_reasons"] and not traces,"unregistered skip")
        if c["role"]=="SHADOW":require(r["alarm"] is not True,"shadow channel promoted")
        slots[tic,ch,slot]=r
    decisions={}
    for d in ledger["decisions"]:
        keyset(d,["tic","status","alarm","worker_decision_receipt"],"invalid combined disposition")
        tic=d["tic"]
        require(type(tic) is int and tic in targets and targets[tic]["split"] in permitted and tic not in decisions,
                "duplicate or unregistered combined disposition")
        require(d["status"] in {"COMPLETE","UNRESOLVED"} and
                (type(d["alarm"]) is bool if d["status"]=="COMPLETE" else d["alarm"] is None),"decision state mismatch")
        verify_artifact(root,d["worker_decision_receipt"])
        decisions[tic]=d
    return channels,targets,slots,decisions

def unit_summary(channels,slots,tic):
    scores={};alarm=False;complete=True;missing=[]
    for cid,(c,cs) in channels.items():
        # Shadow failures cannot secretly alter combined active decisions: a
        # required shadow slot remains required for complete endpoint audit.
        eligible=[]
        for sid in cs:
            entry=slots.get((tic,cid,sid))
            if entry is None or entry["status"]=="UNRESOLVED":
                complete=False;missing.append(f"{cid}/{sid}");continue
            if entry["status"]=="COMPLETE" and c["role"]=="ACTIVE":
                if entry["score"] is not None:eligible.append(entry["score"])
                alarm |= entry["alarm"]
        if c["role"]=="ACTIVE":
            scores[cid]=max(eligible,default=-1) # -1 = no eligible hypothesis; not a physical or measured score.
    return complete,alarm,scores,missing

def rank_score(s,train):
    # Ties count against evidence, exact rational across channels.
    return max(Fraction(bisect.bisect_left(train[c],v),len(train[c])+1) for c,v in s.items())

def derive(p,plan_sha,ledger,ledger_sha,root):
    channels,targets,slots,_=verify_ledger(p,plan_sha,ledger,root,"DEVELOPMENT")
    train={cid:[] for cid,(c,_) in channels.items() if c["role"]=="ACTIVE"}
    reference=[]
    if p["mode"]=="TRAINED_RANK_MAX":
        for tic,t in targets.items():
            if t["split"] not in {"TRAIN","REFERENCE"}:continue
            complete,_,scores,_=unit_summary(channels,slots,tic)
            require(complete,"incomplete training/reference: no boundary can be chosen")
            if t["split"]=="TRAIN":
                for c,v in scores.items():train[c].append(v)
            else:reference.append(scores)
        for v in train.values():v.sort()
        ranks=sorted(rank_score(s,train) for s in reference)
        q=(len(reference)+1)*Fraction(str(p["operating_rank"]))
        q=q.numerator//q.denominator
        require(1<=q<=len(ranks),"reference rank resolution")
        boundary=ranks[-q]
    else: train={};boundary=None
    return dict(schema="SINTESYS_COMBINED_FAP_RULE_V1",plan_sha256=plan_sha,development_ledger_sha256=ledger_sha,
                mode=p["mode"],training_scores=train,boundary=str(boundary) if boundary is not None else None,
                scope="CANDIDATE_COMBINED_RULE_NOT_CALIBRATED")

def assess(p,plan_sha,development,dev_sha,rule,rule_sha,validation,validation_sha,root):
    # Re-derive the exact frozen rule from reference bytes; never refit on validation.
    require(derive(p,plan_sha,development,dev_sha,root)==rule,"rule changed or inconsistent with reference")
    require(digest(canonical(rule))==rule_sha and validation["rule_sha256"]==rule_sha,"rule digest mismatch")
    channels,targets,slots,decisions=verify_ledger(p,plan_sha,validation,root,"VALIDATION")
    counts={k:dict(n=0,alarm=0,unresolved=0,quiet=0) for k in ["VALIDATION","POSITIVE"]}
    outcomes=[]
    for tic,t in targets.items():
        split=t["split"]
        if split not in counts:continue
        co=counts[split];co["n"]+=1
        complete,union,scores,missing=unit_summary(channels,slots,tic)
        score=rank_score(scores,rule["training_scores"]) if p["mode"]=="TRAINED_RANK_MAX" and complete else None
        expected=union if p["mode"]=="FIXED_UNION" else (score>Fraction(rule["boundary"]) if score is not None else None)
        observed=decisions.get(tic)
        decision_ok=observed is not None and observed["status"]=="COMPLETE" and observed["alarm"]==expected
        if not complete or not decision_ok:
            status="UNRESOLVED";co["unresolved"]+=1
        elif expected:
            status="ALARM";co["alarm"]+=1
        else:status="QUIET";co["quiet"]+=1
        outcomes.append(dict(tic=tic,split=split,status=status,missing=missing,
                             worker_decision_consistent=decision_ok,rank_score=str(score) if score is not None else None))
    v=counts["VALIDATION"]
    # Reuse pre-existing exact upper implementation; caller provides module.
    from fap_marginal_gate import upper_iid
    hypothetical=upper_iid(v["alarm"],v["n"],v["unresolved"],alpha=p["tail_error"],valid_design=True)
    eligible=p["purpose"]==ADJUDICATED
    return dict(schema="SINTESYS_COMBINED_FAP_ASSESSMENT_V1",plan_sha256=plan_sha,rule_sha256=rule_sha,
           validation_ledger_sha256=validation_sha,source_commit=p["source_commit"],policy_sha256=p["policy_sha256"],
           worker_entry=p["worker_entry"],cap=p["cap"],tail_error=p["tail_error"],
           roster_tics=sorted(targets),roster_blocks=sorted(t["block"].casefold() for t in targets.values()),
           roster_product_hashes=sorted(v["sha256"] for t in targets.values() for side in ["A","B"] for v in t[side]),
           counts=counts,outcomes=outcomes,positive_control_scope="ANY_ALARM_NOT_EPHEMERIS_MATCHED_RECOVERY",
           valid_null_labels_declared=eligible,mathematical_upper_if_iid_and_adjudication=hypothetical if eligible else None,
           engineering_hypothetical_upper=hypothetical if not eligible else None,
           conditional_numeric_screen_pass=eligible and hypothetical<=p["cap"],
           external_scientific_validation_required=True,operational_fap=None,production_release_authorized=False,
           status=("EXPLORATORY_CONDITIONAL_ONLY" if p["cap"]==.001 else "CONDITIONAL_ONLY") if eligible else "ENGINEERING_FIXTURE_NOT_AN_ADJUDICATED_CONTROL")

def main(argv=None):
    a=argparse.ArgumentParser(description=__doc__)
    a.add_argument("--prior-audit-dir",required=True)
    a.add_argument("--root",required=True)
    a.add_argument("--plan",required=True);a.add_argument("--plan-sha",required=True)
    a.add_argument("--development",required=True);a.add_argument("--development-sha",required=True)
    a.add_argument("--rule",required=True)
    a.add_argument("--rule-sha");a.add_argument("--validation");a.add_argument("--validation-sha")
    a.add_argument("--out")
    x=a.parse_args(argv);sys.path.insert(0,x.prior_audit_dir)
    p=load_pinned(x.plan,x.plan_sha);d=load_pinned(x.development,x.development_sha)
    if x.validation is None:
        rule=derive(p,x.plan_sha,d,x.development_sha,x.root)
        path=Path(x.rule);require(not path.exists(),"rule already exists; never overwrite")
        path.write_bytes(canonical(rule));print(digest(path.read_bytes()))
    else:
        require(x.validation_sha and x.rule_sha and x.out,"validation requires frozen rule/digest/output")
        rule=load_pinned(x.rule,x.rule_sha);v=load_pinned(x.validation,x.validation_sha)
        result=assess(p,x.plan_sha,d,x.development_sha,rule,x.rule_sha,v,x.validation_sha,x.root)
        Path(x.out).write_bytes(canonical(result))
        print(result["status"],"operational FAP unavailable")
if __name__=="__main__":main()
