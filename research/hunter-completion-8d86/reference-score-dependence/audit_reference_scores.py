"""Private authorized reference-only custody read. Aggregate output only."""
from pathlib import Path
import zipfile,hashlib,csv,io,re,json,collections,sqlite3,math
import numpy as np
from scipy.stats import rankdata
ROOT=Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(ROOT/"SCOPED_DEPENDENCE_PLAN.json").read_bytes()
assert H(raw)=="c1b57613dec003b2362163c9a3177ba59d459531087ab20e5159c8bfd8a1d7cb"
plan=json.loads(raw)
# Only previously audited reference-only archive and files. No validation/holdout files.
import argparse
parser=argparse.ArgumentParser(description="Authorized reference-only score and geometry audit.")
parser.add_argument("--reference-dir",type=Path,required=True,help="Directory holding the previously verified reference-only product audit and receipt geometry database")
parser.add_argument("--archive",type=Path,default=ROOT/"SINTESYS-22k-reference-cumulative-checkpoint.zip")
args=parser.parse_args()
ref=args.reference_dir.resolve()
arc=args.archive.resolve()
assert H(arc.read_bytes())==plan["archive_sha256"]
def tsv(b):return list(csv.DictReader(io.StringIO(b.decode("utf-8-sig")),delimiter="\t"))
audit_archive=ref/"SINTESYS-reference-SPOC-product-audit-v2.zip"
assert H(audit_archive.read_bytes())=="8183178fc96b6c1f6eebec8dd305ef5c37f494b687845663757f67d3f55b3653"
assert H((ref/"reference-overlay.sqlite").read_bytes())=="0e1d511b31e720b6452565154624ffea986dfb3a0ee36e13926c5d52e55908b3"
with zipfile.ZipFile(audit_archive) as zz:
    m=dict((n.removeprefix("./"),h) for h,n in (l.split("  ",1) for l in zz.read("SHA256SUMS.txt").decode().splitlines()))
    def audited(n):
        b=zz.read(n);assert H(b)==m[n];return tsv(b)
    refrows=audited("REFERENCE-TIC-AND-EXTERNAL-TPS.tsv");productrows=audited("REFERENCE-PRODUCTS.tsv")
known={x["tic"]:x for x in refrows};assert len(known)==len(refrows)==10000
prod={(r["tic"],r["side"]):r for r in productrows};assert len(prod)==len(productrows)==20000 and all(k[0] in known for k in prod)
conn=sqlite3.connect("file:"+str(ref/"reference-overlay.sqlite")+"?mode=ro&immutable=1",uri=True)
assert conn.execute("select partition_name,count(*) from target group by partition_name").fetchall()==[("REFERENCE",10000)]
geo={}
for sha,side,sector,camera,ccd,status,start,end in conn.execute("select product_sha,side,sector,camera,ccd,status,hull_start,hull_end from receipt_geometry where product_sha is not null"):
    if sha in geo:raise ValueError("duplicate product digest")
    geo[sha]=(side,sector,camera,ccd,status,start,end)
conn.close()
A={};B={};P={};file_count=0;seal_count=0
with zipfile.ZipFile(arc) as z:
    names=z.namelist();assert len(names)==len(set(names))
    manifest={}
    for line in z.read("SHA256SUMS.txt").decode().splitlines():
        h,n=line.split("  ",1);assert re.fullmatch(r"[a-f0-9]{64}",h) and n not in manifest;manifest[n]=h
    dirs=sorted({n.rsplit("/",1)[0] for n in names if re.fullmatch(r"processing/replay-\d+-\d+/A-frozen.tsv",n)})
    assert len(dirs)==836
    for d in dirs:
        def get(f):
            global file_count
            n=d+"/"+f;x=z.read(n);assert H(x)==manifest[n];file_count+=1;return x
        a=get("A-frozen.tsv");b=get("B-fixed.tsv");p=get("PRODUCTS.tsv");seal=get("A-SEAL.sha256").decode().strip().split()
        assert seal==[H(a),"A-frozen.tsv"];seal_count+=1
        for rows,store in ((tsv(a),A),(tsv(b),B)):
            for r in rows:
                t=r["tic"];assert t in known and t not in store;store[t]=r
        for r in tsv(p):
            k=(r["tic"],r["side"]);assert k[0] in known and k not in P;P[k]=r
assert set(B)<=set(A)<=set(known)
def f(x):
    try:v=float(x);return v if math.isfinite(v) else None
    except (ValueError,TypeError):return None
def counts(rows,key):return dict(collections.Counter(r.get(key,"<absent>") for r in rows.values()))
statusA=counts(A,"stateA");statusB=counts(B,"BblindState")
# These are observed values, not assumed noise. A uncensored SDE is explicitly retained.
# B blind state and missingness are reported, even if numerical values exist only for a subset.
diags={"A_rows":len(A),"B_rows":len(B),"paired_rows":len(set(A)&set(B)),"products_in_replay":len(P),"files_manifest_verified":file_count,"A_seals_verified":seal_count,"A_states":statusA,"Bblind_states":statusB,"A_qualifies":counts(A,"qualifiesA"),"B_repeat":counts(B,"Brepeat"),"numeric_gate_pass":counts(B,"numericGatePass"),"B_first_failure":counts(B,"firstFailure"),"reference_audit_scoped_status":counts(known,"hunter_scoped_status")}
for side,d,key,state in [("A",A,"uncensoredSdeA","stateA"),("B",B,"BblindSDE","BblindState")]:
    diags[side+"_score_availability_by_state"]={k:{"finite":sum(f(r[key]) is not None for r in d.values() if r[state]==k),"missing":sum(f(r[key]) is None for r in d.values() if r[state]==k)} for k in sorted(set(r[state] for r in d.values()))}
# Fail if products have not been exactly matched to reference receipt.
rows=[];mismatches=collections.Counter()
for side,d,scorecol in [("A",A,"uncensoredSdeA"),("B",B,"BblindSDE")]:
    for tic,r in d.items():
        val=f(r[scorecol])
        if val is None:mismatches[(side,"score_missing")]+=1;continue
        k=tic,side;rp=P.get(k);ap=prod.get(k)
        if rp is None or ap is None:mismatches[(side,"no_product")]+=1;continue
        if rp["sha256"]!=ap["admitted_sha256"] or rp["sector"]!=ap["sector"] or rp["filename"]!=ap["filename"]:
            mismatches[(side,"product_receipt_mismatch")]+=1;continue
        g=geo.get(rp["sha256"])
        if g is None:mismatches[(side,"missing_geometry_receipt")]+=1;continue
        gs,sec,cam,ccd,st,start,end=g
        if gs!=side or str(sec)!=ap["sector"] or str(cam)!=ap["camera"] or str(ccd)!=ap["ccd"] or start is None or end is None or not(start<end):
            mismatches[(side,"geometry_mismatch")]+=1;continue
        ar=A[tic];accepted=f(ar["accepted"+side]);span=f(ar["span"+side])
        rows.append(dict(tic=tic,side=side,sector=sec,det=(cam,ccd),start=start,end=end,score=val,accepted=accepted,span=span))
diags["score_geometry_exclusions"]={f"{k[0]}:{k[1]}":v for k,v in sorted(mismatches.items())}
diags["score_geometry_join_by_side"]=dict(collections.Counter(r["side"] for r in rows))
# All output uses aggregates, not target identifiers.
def summary(x):
    return {"n":len(x),"min":float(min(x)),"median":float(np.median(x)),"max":float(max(x))} if len(x) else {"n":0}
diags["score_range"]={s:summary([r["score"] for r in rows if r["side"]==s]) for s in ("A","B")}
print(json.dumps(diags,indent=2,sort_keys=True,allow_nan=False))

# Complete deterministic analysis; B zeros are stored state codes, not measured scores.
note=(ROOT/"SCOPED_DEPENDENCE_STORAGE_NOTE.json").read_bytes()
assert json.loads(note)["original_plan_sha256"]==H(raw)
zB=collections.Counter(r["BblindState"] for r in B.values() if f(r["BblindSDE"])==0)
posB=collections.Counter(r["BblindState"] for r in B.values() if f(r["BblindSDE"])>0)
assert dict(zB)=={"NO_SIGNIFICANT_TRANSIT":4685,"SINGLE_EVENT_ONLY":2309} and dict(posB)=={"SIGNIFICANT_TRANSIT":2984}
diags["B_zero_stored_code_by_state"]=dict(zB);diags["B_positive_stored_by_state"]=dict(posB)
assert all(f(r["uncensoredSdeA"])>0 for r in A.values())
def standard(v):
    v=np.asarray(v,dtype=float);v=v-v.mean();sd=float(np.sqrt(np.mean(v*v)))
    return v/sd if sd>0 else None
def ranked(v):return standard(rankdata(v,method="average"))
def calc_scan(rr,arm):
    sub=[r for r in rr if r["side"]=="A" or r["score"]>0]
    if arm=="CADENCE_SPAN_ADJUSTED":
        sub=[r for r in sub if r["accepted"] is not None and r["span"] is not None and r["accepted"]>0 and r["span"]>0]
    strata=collections.defaultdict(list)
    for r in sub:strata[(r["side"],r["sector"])].append(r)
    results=[];n_used=collections.Counter();n_const=collections.Counter()
    for (side,sec),ss in sorted(strata.items()):
        z=ranked([r["score"] for r in ss])
        if z is None:n_const[side]+=len(ss);continue
        if arm=="CADENCE_SPAN_ADJUSTED":
            X=np.column_stack([np.ones(len(ss)),np.log([r["accepted"] for r in ss]),np.log([r["span"] for r in ss])])
            z=standard(z-X@np.linalg.lstsq(X,z,rcond=None)[0])
            if z is None:n_const[side]+=len(ss);continue
        # Stable group encoding within stratum. Each target has one product in this side.
        assert len({r["tic"] for r in ss})==len(ss)
        dets={k:i for i,k in enumerate(sorted(set(r["det"] for r in ss)))}
        det=np.array([dets[r["det"]] for r in ss]);starts=np.array([r["start"] for r in ss]);ends=np.array([r["end"] for r in ss])
        totals=[0,0];sums=[0.,0.]
        # Exact inclusive hull overlap. Limit temporary matrices to 256 rows.
        for start in range(0,len(ss),256):
            I=np.arange(start,min(start+256,len(ss)))[:,None];J=np.arange(len(ss))[None,:]
            v=(I<J)&(starts[I]<=ends[J])&(starts[J]<=ends[I])
            same=det[I]==det[J];cross=z[I]*z[J]
            for i,mask in enumerate((v&same,v&~same)):
                totals[i]+=int(mask.sum());sums[i]+=float(cross[mask].sum())
        # Descriptive detector mean variation; no variance component inference.
        between=sum(np.count_nonzero(det==j)*float(z[det==j].mean())**2 for j in np.unique(det))
        n_used[side]+=len(ss)
        results.append(dict(side=side,sector=int(sec),n=len(ss),detectors=len(dets),
          same_pairs=totals[0],different_pairs=totals[1],same_rank_product_sum=sums[0],different_rank_product_sum=sums[1],
          same_mean_product=sums[0]/totals[0] if totals[0] else None,different_mean_product=sums[1]/totals[1] if totals[1] else None,
          between_detector_sumsq=between,rank_residual_sumsq=float(z@z)))
    aggregate={}
    for side in ("A","B"):
        r=[x for x in results if x["side"]==side];joint=[x for x in r if x["same_pairs"] and x["different_pairs"]]
        ns=sum(x["same_pairs"] for x in r);nd=sum(x["different_pairs"] for x in r)
        a=sum(x["same_rank_product_sum"] for x in r)/ns if ns else None
        b=sum(x["different_rank_product_sum"] for x in r)/nd if nd else None
        ss=sum(x["rank_residual_sumsq"] for x in r)
        aggregate[side]={"hosts_used":n_used[side],"constant_or_nonestimable_stratum_hosts":n_const[side],"strata":len(r),"strata_with_both_pair_types":len(joint),"same_detector_overlap_pairs":ns,"different_detector_overlap_pairs":nd,
         "same_pair_weighted_mean_rank_product":a,"different_pair_weighted_mean_rank_product":b,
         "pair_weighted_difference":a-b if a is not None and b is not None else None,
         "equal_stratum_mean_difference":float(np.mean([x["same_mean_product"]-x["different_mean_product"] for x in joint])) if joint else None,
         "descriptive_between_detector_fraction":sum(x["between_detector_sumsq"] for x in r)/ss if ss else None,
         "stratum_difference_signs":{"positive":sum(x["same_mean_product"]>x["different_mean_product"] for x in joint),"zero":sum(x["same_mean_product"]==x["different_mean_product"] for x in joint),"negative":sum(x["same_mean_product"]<x["different_mean_product"] for x in joint)}}
    return {"arm":arm,"aggregate":aggregate,"by_side_sector":results}
arms=[calc_scan(rows,a) for a in ("UNADJUSTED","CADENCE_SPAN_ADJUSTED")]
# Independent sweep-line cross-check on all 96 side-sector/arm strata.
# Active intervals end >= current start; count/sum same detector and remainder.
import heapq
def sweep_check(rr,arm,expected):
    sub=[r for r in rr if r["side"]=="A" or r["score"]>0]
    if arm=="CADENCE_SPAN_ADJUSTED":
        sub=[r for r in sub if r["accepted"] is not None and r["span"] is not None and r["accepted"]>0 and r["span"]>0]
    bins=collections.defaultdict(list)
    for r in sub:bins[(r["side"],r["sector"])].append(r)
    table={(r["side"],r["sector"]):r for r in expected}
    checks=0;worst=0.
    for key,ss in sorted(bins.items()):
        z=ranked([r["score"] for r in ss])
        if z is None:continue
        if arm=="CADENCE_SPAN_ADJUSTED":
            X=np.column_stack([np.ones(len(ss)),np.log([r["accepted"] for r in ss]),np.log([r["span"] for r in ss])])
            z=standard(z-X@np.linalg.lstsq(X,z,rcond=None)[0])
            if z is None:continue
        ordered=sorted(range(len(ss)),key=lambda i:(ss[i]["start"],i))
        heap=[];active=0;total_z=0.;bydet=collections.Counter();zdet=collections.defaultdict(float)
        ns=nd=0; ps=pd=0.
        for i in ordered:
            r=ss[i];q=r["det"]
            while heap and heap[0][0]<r["start"]:
                _,j=heapq.heappop(heap);k=ss[j]["det"];active-=1;total_z-=z[j];bydet[k]-=1;zdet[k]-=z[j]
            n=bydet[q]
            ns+=n;nd+=active-n
            ps+=z[i]*zdet[q];pd+=z[i]*(total_z-zdet[q])
            heapq.heappush(heap,(r["end"],i));active+=1;total_z+=z[i];bydet[q]+=1;zdet[q]+=z[i]
        e=table[key]
        assert ns==e["same_pairs"] and nd==e["different_pairs"]
        diff=max(abs(ps-e["same_rank_product_sum"]),abs(pd-e["different_rank_product_sum"]))
        assert diff<1e-8
        checks+=1;worst=max(worst,diff)
    assert checks==len(expected)
    return {"arm":arm,"strata_exact_pair_count_checks":checks,"maximum_absolute_rank_product_sum_difference":worst}
sweep=[sweep_check(rows,a["arm"],a["by_side_sector"]) for a in arms]

# Paired same host, no assumption of independence. Only positive selected B scores
# measure a stored numeric detection score. Separately report B detection state.
per={(r["tic"],r["side"]):r for r in rows}
assert len(per)==len(rows)
def host_assoc(binary):
    groups=collections.defaultdict(list)
    for tic in A:
        a=per.get((tic,"A"));b=per.get((tic,"B"))
        if a is None or b is None:continue
        bv=float(b["score"]>0) if binary else b["score"]
        if not binary and bv<=0:continue
        groups[(a["sector"],b["sector"])].append((a["score"],bv))
    n=0;s=0.;used=0;skipped=0;rv=[]
    for k,g in sorted(groups.items()):
        x=ranked([a for a,b in g]);y=ranked([b for a,b in g])
        if x is None or y is None:skipped+=len(g);continue
        n+=len(g);z=float(x@y);s+=z;used+=1;rv.append(z/len(g))
    return {"available_hosts":sum(map(len,groups.values())),"sector_pairs":len(groups),"nonconstant_sector_pairs":used,"hosts_used":n,"constant_excluded_hosts":skipped,"host_weighted_within_sector_pair_rank_association":s/n if n else None,"equal_sector_pair_rank_association":float(np.mean(rv)) if rv else None}
# Actual scoped binary outcomes are not calibrated truths. Describe heterogeneity.
binary_count={}
for key,test in (("A_qualified",lambda t:A[t]["qualifiesA"]=="true"),("B_repeated",lambda t:B[t]["Brepeat"]=="true"),("numericGatePass",lambda t:B[t]["numericGatePass"]=="true")):
    rc=collections.Counter();den=collections.Counter()
    for tic in A:
        a=per[(tic,"A")];b=per[(tic,"B")];block=(a["sector"],a["det"],b["sector"],b["det"])
        den[block]+=1;rc[block]+=bool(test(tic))
    binary_count[key]={"target_count":len(A),"observed_positive":sum(rc.values()),"detector_pair_blocks":len(den),"blocks_with_observed_positive":sum(bool(v) for v in rc.values()),"maximum_positive_count_in_any_block":max(rc.values()),"maximum_block_size":max(den.values())}
result={"scope":plan["scope"],"plan_sha256":H(raw),"storage_note_sha256":H(note),"reference_archive_sha256":H(arc.read_bytes()),"reference_product_audit_archive_sha256":H((ref/"SINTESYS-reference-SPOC-product-audit-v2.zip").read_bytes()),"geometry_database_sha256":H((ref/"reference-overlay.sqlite").read_bytes()),"custody":diags,"score_association":arms,"pair_sweep_crosscheck":sweep,"conditional_positive_B_same_host":host_assoc(False),"stored_B_detection_state_same_host":host_assoc(True),"scoped_binary_block_summary":binary_count,"scientific_independence_demonstrated":False,"certified_independent_nulls":0,"fap":None,"protected_access":False}
(ROOT/"SCOPED_DEPENDENCE_RESULT.json").write_text(json.dumps(result,sort_keys=True,indent=2,allow_nan=False)+"\n")
print("AGGREGATE",json.dumps({k:v for k,v in result.items() if k not in ("score_association","custody")},sort_keys=True))
for arm in arms:print(arm["arm"],json.dumps(arm["aggregate"],sort_keys=True))
