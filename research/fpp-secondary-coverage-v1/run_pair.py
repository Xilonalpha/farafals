"""One finite paired replay on already-public, fixed historical development input.
No astronomy provider, no new FITS, no protected data, no production modification.
Raw log evidence diagnostics only, no FPP/NFPP output or scientific calibration.
"""
import contextlib
import csv
import hashlib
import io
import json
import math
import os
import pathlib
import sys

BASE = pathlib.Path(__file__).resolve().parent
ROOT = BASE.parents[1]
ARCH = ROOT / "repair_audit/planet_hunter/hunter-sensitivity-20261222/fpp-stability"
TIC = 103633434  # first frozen row with complete archived inputs, already public
SEEDS = (93731, 93732)
N = 10000
ATOL = 1e-8  # absolute floating-point parity tolerance on original raw lnZ
EXPECTED_SHA = {
    "SHA256SUMS.txt": "e2d2c7605858c2573fdd3c143bafd1c4ebaeacf229fd8759803fb93fd455de6a",
    "PROTOCOL.md": "c7a5ef721bf4c53f4bc1f6d76fb703857164c918071bfbd6183377f7f1592040",
    "run.py": "b64943a8ef08f9a670be15c1fd137bf6e265990bd39b0821557b7eef9231f4e8",
    "dependencies.txt": "d6007c3d9b2dd92cc6f00636ff745118c11522d6f8ae2d49e4fa2372701b5956",
    "frozen.tsv": "408dbd8ae5368035acd3f690ebf8940602b6a69a266fc58d69781a0a8545637f",
    "receipts.tsv": "f009aea9a3e72bf36fd246c979a20fcdce880791ad573afe1d976b01115c3fbe",
    "embedded-checksums.tsv": "2af2aed54bfeb0c71356393e6be9dc3420ee7355232be540a5bab8d30e46bd79",
    "103633434/bins.tsv": "ab39da2c0fc861096fda9bbc32dfa03b96b06c398153aafb17ec76af116b3c4d",
    "103633434/stars.csv": "b9c519f6212ad68d2ae1d42231f634360d8da31182ccedfa62e46cf9b23e740e",
    "103633434/103633434_gaia_background.csv": "38df0906a4cf0fe83fa6fbdd53c26e224c897eca77ff4f7c0f46f7865ac6a5d8",
    "103633434/scenarios-10000-93731.csv": "47b614da9e5c3ee37aef7d932223d75fb5770f0ff839cd074276d3cc65269810",
    "103633434/scenarios-10000-93732.csv": "6a6c3b285ee8d4a4c7afb1de6c363f88df72169021c8f937df59dd72c90d2407",
    "103633434/weights-10000-93731.tsv": "33fa74dc40d7e86cd888870b56cf09ebd90b6c88cb4b610de90a7b6666753939",
    "103633434/weights-10000-93732.tsv": "2706d68746fd1adb7f4f7ce70c81fe1a3a37e6006708fcdbbb522a8a1556037d"
}
PACKAGE_PINS = {
    "likelihoods.py":"29935ef86963fa7beefac9d2c528daad0a1cc93019eafe192ae9c0da62a6b2d6",
    "marginal_likelihoods.py":"45a476ea8a17453580e9f561626c229c70920c839f6837ead4804e59c43659f9",
    "triceratops.py":"4082f9c1ccde1c7e6998744a75060203ffaecbce59d039dca4fec7ce7e33aaeb",
    "funcs.py":"234f18fa7fbd7ae122046dfbd50603e47a4a1eaba773a524bd42b04a0e7bdabf",
    "priors.py":"173b8c6a90c9bccaf02747d0cee2d7c65e8387e11613cf799394af5ee2d59722",
}
NORMAL_EB = {"EB","PEB","SEB","DEB","BEB","NEB"}

# Public failure output contains only fixed stage/label/class and aggregate counts.
# Audit events are denied before the operation; no event arguments are retained.
STAGE="ARCHIVE_VALIDATION"
DENIED={"import_socket":0,"import_child":0,"other_socket":0,"other_child":0}

def offline_counts():
    return dict(DENIED)

def require_model_offline():
    need(DENIED["other_socket"]==0 and DENIED["other_child"]==0,
         "MODEL_EXTERNAL_ATTEMPT_DENIED")

def need(ok,reason):
    if not ok: raise ValueError(reason)
def sha(b): return hashlib.sha256(b).hexdigest()

def validate_inputs():
    manifest = ARCH/"SHA256SUMS.txt"
    need(not manifest.is_symlink() and manifest.is_file(),"ARCHIVE_MANIFEST")
    raw = manifest.read_bytes()
    need(sha(raw)==EXPECTED_SHA["SHA256SUMS.txt"],"ARCHIVE_MANIFEST_SHA")
    parsed = {}
    for line in raw.decode().splitlines():
        digest,name=line.split(None,1)
        name=name.removeprefix("./")
        need(name not in parsed,"ARCHIVE_DUPLICATE")
        parsed[name]=digest
    for name,digest in EXPECTED_SHA.items():
        p=ARCH/name
        need(p.is_file() and not p.is_symlink(),"ARCHIVE_INPUT")
        need(sha(p.read_bytes())==digest,"ARCHIVE_INPUT_SHA")
        if name!="SHA256SUMS.txt":
            need(parsed.get(name)==digest,"ARCHIVE_MEMBER")
    return raw

def deny_external(event,args):
    socket_event = event.startswith("socket.")
    child_event = event in ("subprocess.Popen","os.system","os.exec",
        "os.posix_spawn","os.spawn","os.fork","os.forkpty","os.startfile")
    if socket_event or child_event:
        key=("import_" if STAGE.startswith("IMPORT_") else "other_")+(
            "socket" if socket_event else "child")
        DENIED[key]+=1
        # A normal OS permission denial allows optional import-time facilities
        # to handle unavailability. The forbidden operation is still denied.
        raise PermissionError("OFFLINE_RUN_NETWORK_OR_CHILD_DENIED")

def complete():
    global STAGE
    STAGE="ARCHIVE_VALIDATION"
    original_manifest=validate_inputs()
    # Prevent any astronomy/network access within actual model execution.
    # Installed dependency acquisition is a separate workflow step.
    sys.addaudithook(deny_external)
    STAGE="IMPORT_CORE"
    import random
    import numpy as np
    import pandas as pd
    import importlib.metadata
    STAGE="IMPORT_TRICERATOPS_PACKAGE"
    import triceratops
    STAGE="IMPORT_LIKELIHOODS"
    import triceratops.likelihoods as ll
    STAGE="IMPORT_MARGINAL"
    import triceratops.marginal_likelihoods as ml
    STAGE="IMPORT_TARGET"
    import triceratops.triceratops as tt
    STAGE="IMPORT_SCOPE"
    from secondary_gate import Coverage,scoped_unobserved_likelihoods
    STAGE="PINNED_PACKAGE_VALIDATION"

    package=pathlib.Path(ll.__file__).parent
    need(importlib.metadata.version("triceratops")=="1.1.0","UPSTREAM_VERSION")
    for entry in (ARCH/"dependencies.txt").read_text().splitlines():
        if entry.startswith("triceratops @ "):
            continue
        name,version=entry.split("==",1)
        need(importlib.metadata.version(name)==version,"ARCHIVED_DEPENDENCY_VERSION")
    for p,h in PACKAGE_PINS.items():
        need(sha((package/p).read_bytes())==h,"UPSTREAM_SOURCE_SHA")

    STAGE="FIXTURE_METADATA"
    rows=list(csv.DictReader((ARCH/"frozen.tsv").open(),delimiter="\t"))
    need(rows and int(rows[0]["tic"])==TIC and len({r["tic"] for r in rows})==len(rows),"FIXTURE_IDENTITY")
    row=rows[0];sec=int(row["sectorA"])
    period,epoch,dur=[float(row[k]) for k in ("period","epoch","duration_days")]
    depth=float(row["depth"])
    need(all(math.isfinite(x) for x in (period,epoch,dur,depth)) and
         period>0 and dur>0 and 0<depth<1 and 4*dur<period,"PRIMARY_ONLY_SCOPE")
    receipt=list(csv.DictReader((ARCH/"receipts.tsv").open(),delimiter="\t"))
    for name in (row["fileA"],row["fileTPF"]):
        match=[r for r in receipt if r["filename"]==name]
        need(len(match)==1 and match[0]["status"]=="DOWNLOADED","HISTORICAL_PRODUCT_RECEIPT")
        if name==row["fileA"]:need(match[0]["sha_or_error"]==row["shaA"],"HISTORICAL_LC_RECEIPT")
    # These are archived DERIVED inputs with previous custody, not fresh raw
    # FITS qualification. No raw bytes are reopened or CHECKSUM relabelled.
    STAGE="FIXTURE_PHOTOMETRY"
    D=ARCH/str(TIC)
    bins=np.loadtxt(D/"bins.tsv",delimiter="\t")
    need(bins.ndim==2 and bins.shape==(100,4) and np.isfinite(bins).all(),"BIN_SHAPE")
    bx,by,be,native=bins.T
    need(np.all(np.diff(bx)>0) and np.max(np.abs(bx))<=2*dur+1e-12 and
         (be>0).all() and (native>0).all() and (native==np.floor(native)).all(),"ARCHIVED_PRIMARY_BINS")
    need(int(native.sum())==1160,"ARCHIVED_CROPPED_COUNT")
    sigma=float(np.mean(be))
    need(math.isfinite(sigma) and sigma>0,"PRIMARY_SIGMA")
    STAGE="FIXTURE_STARS"
    stars=pd.read_csv(D/"stars.csv",dtype={"ID":"int64"},float_precision="round_trip")
    fields=set(("ID","Tmag","Jmag","Hmag","Kmag","ra","dec","mass","rad","Teff","plx","fluxratio","tdepth"))
    need(fields<=set(stars.columns) and len(stars)==39 and stars.ID.is_unique and
         int(stars.ID.iloc[0])==TIC,"ARCHIVED_STAR_IDENTITY")
    need(np.isfinite(stars.fluxratio).all() and (stars.fluxratio>=0).all() and
         abs(float(stars.fluxratio.sum())-1)<1e-8 and
         float(stars.fluxratio.iloc[0])>0,"ARCHIVED_APERTURE_MODEL")
    need(np.isfinite(stars.tdepth).all() and (stars.tdepth>=0).all() and
         int((stars.tdepth>0).sum())==1 and float(stars.tdepth.iloc[0])>0,"ARCHIVED_ADMITTED_SOURCES")
    # Existing transformed original-Gaia background file; no model population
    # recalculation, query, or substitute source.
    STAGE="FIXTURE_BACKGROUND"
    bg=D/f"{TIC}_gaia_background.csv"
    bgdata=pd.read_csv(bg)
    need(len(bgdata)==354,"ARCHIVED_BACKGROUND_SCOPE")
    need(set(("Mact","logg","logTe","[M/H]","TESS","J","H","Ks"))==set(bgdata.columns),"BACKGROUND_SCHEMA")

    def expected(seed):
        old=pd.read_csv(D/f"scenarios-{N}-{seed}.csv",dtype={"ID":"int64"},
                        float_precision="round_trip")
        w=pd.read_csv(D/f"weights-{N}-{seed}.tsv",sep="\t",float_precision="round_trip")
        need(len(old)==15 and len(w)==15 and old.scenario.is_unique and
             (old.ID==TIC).all() and (w.N==N).all(),"ARCHIVED_SCENARIO_SCOPE")
        need(list(old.scenario.iloc[[0,3,9]])==["TP","PTP","DTP"],"ARCHIVED_PARTITION")
        z=old.lnZ.to_numpy(dtype=float)
        need(not np.isnan(z).any() and not np.isposinf(z).any(),"ARCHIVED_LNZ")
        need(np.array_equal(w.lnZ.to_numpy(dtype=float),z),"ARCHIVED_WEIGHT_LNZ")
        return tuple(old.scenario),z

    def execute(seed,scope=None):
        obj=tt.target.__new__(tt.target)
        obj.ID=TIC;obj.mission="TESS";obj.sectors=np.array([sec])
        obj.stars=stars.copy(deep=True)
        obj.trilegal_fname=str(bg);obj.trilegal_url=None;obj.background_population_source="gaia"
        np.random.seed(seed);random.seed(seed)
        call_records=[]
        original=ml._log_mean_exp
        # Original integrals unchanged, instrumentation only records counts and
        # raw returned log evidence. No posterior recalculation or output.
        def observed(logw,*,N_total):
            val=original(logw,N_total=N_total)
            caller=sys._getframe(1).f_code.co_name
            call_records.append((caller,N_total,int(np.isfinite(logw).sum()),
                                 int(np.isnan(logw).sum()),int(np.isposinf(logw).sum()),float(val)))
            return val
        ml._log_mean_exp=observed
        ctx=contextlib.nullcontext() if scope is None else scoped_unobserved_likelihoods(ll,ml,scope)
        try:
            with ctx:
                obj.calc_probs(time=bx.copy(),flux_0=by.copy(),flux_err_0=sigma,P_orb=period,
                  N=N,parallel=True,drop_scenario=[],flatpriors=False,exptime=120/86400,
                  nsamples=20,dilution_corrected=True,verbose=0)
        finally:
            ml._log_mean_exp=original
        require_model_offline()
        names=tuple(obj.probs.scenario)
        z=np.asarray(obj.lnZ,dtype=float)
        need(not obj.FPP_degenerate and len(z)==15 and len(call_records)==15 and
             not np.isnan(z).any() and not np.isposinf(z).any(),"MODEL_NUMERICAL_UNAVAILABLE")
        need(all(c[1]==N and c[3]==0 and c[4]==0 for c in call_records),"MODEL_WEIGHT_INTEGRITY")
        need(np.array_equal(np.array([c[5] for c in call_records]),z),"MODEL_WEIGHT_LNZ")
        state=np.random.get_state()
        state_bytes=state[1].tobytes()+repr((state[0],state[2],state[3],state[4],random.getstate())).encode()
        return names,z,tuple(call_records),sha(state_bytes)

    def parity(a,b):
        if not np.array_equal(np.isneginf(a),np.isneginf(b)):return None
        m=np.isfinite(a)&np.isfinite(b)
        if not np.array_equal(np.isfinite(a),np.isfinite(b)):return None
        return float(np.max(np.abs(a[m]-b[m]))) if m.any() else 0.

    # Both original archived seed vectors must first pass exact scenario and
    # absolute numerical parity. No treatment execution after parity failure.
    originals={}
    for seed in SEEDS:
        STAGE="ARCHIVED_BASELINE_VECTOR"
        oldnames,oldz=expected(seed)
        STAGE="ORIGINAL_MODEL"
        names,z,records,rng=execute(seed)
        STAGE="ORIGINAL_PARITY"
        err=parity(z,oldz)
        need(names==oldnames and err is not None and err<=ATOL,"ORIGINAL_BASELINE_PARITY")
        originals[seed]=(names,z.copy(),records,rng,err)

    scope=Coverage("UNOBSERVED_SECONDARY_INPUT",EXPECTED_SHA[f"{TIC}/bins.tsv"])
    out=[]
    for seed in SEEDS:
        names,z,rec,rng,err=originals[seed]
        STAGE="TREATMENT_MODEL"
        newnames,newz,newrec,newrng=execute(seed,scope)
        STAGE="TREATMENT_PARITY"
        need(names==newnames and rng==newrng and
             [(c[0],c[1]) for c in rec]==[(c[0],c[1]) for c in newrec],"PAIRED_RANDOM_OR_SCENARIO_INTEGRITY")
        changes=[]
        non_normal=np.array([name not in NORMAL_EB for name in names])
        unchanged=parity(z[non_normal],newz[non_normal])
        need(unchanged is not None and unchanged<=ATOL,"UNAFFECTED_SCENARIO_PARITY")
        for i,name in enumerate(names):
            if name not in NORMAL_EB: continue
            need(newrec[i][2]>=rec[i][2],"CENSORED_DRAW_MONOTONICITY")
            before,after=float(z[i]),float(newz[i])
            if math.isfinite(before):
                need(math.isfinite(after) and after+ATOL>=before,"EVIDENCE_MONOTONICITY")
                delta=after-before;status="FINITE_PAIR"
            elif math.isfinite(after):
                delta=None;status="NEG_INF_TO_FINITE"
            else:
                delta=None;status="NEG_INF_UNCHANGED"
            changes.append({"scenario":name,"status":status,"delta_raw_log_evidence":delta,
                "original_finite_draws":rec[i][2],"treated_finite_draws":newrec[i][2]})
        need(len(changes)==5,"NORMAL_EB_SCOPE")
        out.append({"seed":seed,"draws":N,"baseline_parity_max_abs":err,
            "non_normal_parity_max_abs":unchanged,"paired_rng_identical":True,
            "normal_eb_changes":changes})
    STAGE="POST_INTEGRITY"
    require_model_offline()
    need(validate_inputs()==original_manifest,"POST_ARCHIVE_MUTATION")
    need(all(sha((package/p).read_bytes())==h for p,h in PACKAGE_PINS.items()),"POST_PACKAGE_MUTATION")
    return {"scope":"ONE_PUBLIC_ARCHIVED_DEVELOPMENT_PRIMARY_ONLY_PAIR",
        "outcome":"COMPLETE_UNCALIBRATED_MODEL_SENSITIVITY",
        "secondary_observational_state":"NO_SEPARATE_SECONDARY_MEASUREMENT_IN_LIKELIHOOD",
        "raw_fits_reopened":False,"covered_measurement_real_tested":False,
        "actual_provider_requests":0,"target_count":1,"paired_arms":out,
        "denied_audit_events":offline_counts(),
        "calibrated_fap":None,"calibrated_fpp":None,"calibrated_nfpp":None}

if __name__=="__main__":
    # Provider/module chatter never belongs in the public output; no raw IDs,
    # posterior values, input arrays, response rows, or exception messages.
    try:
        # Keep import chatter and model warnings private, then fixed JSON output.
        with contextlib.redirect_stdout(io.StringIO()),contextlib.redirect_stderr(io.StringIO()):
            result=complete()
        print(json.dumps(result,sort_keys=True,allow_nan=False))
    except Exception as e:
        allowed={"ARCHIVE_MANIFEST","ARCHIVE_MANIFEST_SHA","ARCHIVE_DUPLICATE",
            "ARCHIVE_INPUT","ARCHIVE_INPUT_SHA","ARCHIVE_MEMBER","UPSTREAM_VERSION",
            "ARCHIVED_DEPENDENCY_VERSION","UPSTREAM_SOURCE_SHA","FIXTURE_IDENTITY",
            "PRIMARY_ONLY_SCOPE","HISTORICAL_PRODUCT_RECEIPT","HISTORICAL_LC_RECEIPT",
            "BIN_SHAPE","ARCHIVED_PRIMARY_BINS","ARCHIVED_CROPPED_COUNT","PRIMARY_SIGMA",
            "ARCHIVED_STAR_IDENTITY","ARCHIVED_APERTURE_MODEL","ARCHIVED_ADMITTED_SOURCES",
            "ARCHIVED_BACKGROUND_SCOPE","BACKGROUND_SCHEMA","ARCHIVED_SCENARIO_SCOPE",
            "ARCHIVED_PARTITION","ARCHIVED_LNZ","ARCHIVED_WEIGHT_LNZ",
            "ORIGINAL_BASELINE_PARITY","MODEL_NUMERICAL_UNAVAILABLE","MODEL_WEIGHT_INTEGRITY",
            "MODEL_WEIGHT_LNZ","PAIRED_RANDOM_OR_SCENARIO_INTEGRITY","UNAFFECTED_SCENARIO_PARITY",
            "CENSORED_DRAW_MONOTONICITY","EVIDENCE_MONOTONICITY","NORMAL_EB_SCOPE",
            "POST_ARCHIVE_MUTATION","POST_PACKAGE_MUTATION","MODEL_EXTERNAL_ATTEMPT_DENIED",
            "OFFLINE_RUN_NETWORK_OR_CHILD_DENIED"}
        classes={"ValueError","RuntimeError","PermissionError","OSError","ImportError",
                 "ModuleNotFoundError","AttributeError","TypeError","KeyError","IndexError",
                 "FileNotFoundError","AssertionError","PackageNotFoundError","OverflowError",
                 "MemoryError","FloatingPointError","JSONDecodeError"}
        classname=type(e).__name__
        label=str(e) if type(e) in (ValueError,PermissionError) and str(e) in allowed else "LOCAL_OR_SOURCE_SCOPE_UNAVAILABLE"
        if DENIED["other_socket"] or DENIED["other_child"]:
            label="MODEL_EXTERNAL_ATTEMPT_DENIED"
        print(json.dumps({"outcome":label,"stage":STAGE,
                          "exception_class":classname if classname in classes else "OtherException",
                          "denied_audit_events":offline_counts(),"actual_provider_requests":0,
                          "calibrated_fap":None,"calibrated_fpp":None,"calibrated_nfpp":None},
                         sort_keys=True))
        raise SystemExit(1)
