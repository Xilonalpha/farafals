"""One fixed public join on nominal KIC metadata; no protected registry or photometry."""
import pathlib, json, subprocess, hashlib, collections, math
root=pathlib.Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest()
raw=(root/"TIC_PILOT_RESPONSE.json").read_bytes()
result=json.loads((root/"NATIVE_METADATA_PILOT_RESULT.json").read_bytes())
assert H(raw)==result["response_sha256"]
counts=collections.Counter(int(v["KIC"]) for v in json.loads(raw)["data"] if str(v.get("KIC")).isdigit() and int(v["KIC"])>0)
ids=sorted(k for k,v in counts.items() if v==1); assert len(ids)==result["unique_nominal_kic"]
dur=("01p5","02p0","02p5","03p0","03p5","04p5","05p0","06p0","07p5","09p0","10p5","12p0","12p5","15p0")
cols=["kepid","ra","dec","kepmag","dataspan","dutycycle","timeoutsumry","nkoi","ntce"]+[p+d for p in ("mesthres","rrmscdpp","timeout") for d in dur]
inlist=",".join(map(str,ids))
queries={"DR25_STELLAR":f"select {','.join(cols)} from q1_q17_dr25_ks where kepid in ({inlist})",
         "CUMULATIVE_KOI":f"select distinct kepid from cumulative where kepid in ({inlist})"}
# Freeze before first NASA request. Queries contain only public nominal pilot KICs,
# not any protected registry. Keep raw query/identity list local; publish aggregate only.
plan={"scope":"NOMINAL_PUBLIC_METADATA_NOT_NULL","TIC_response_sha":H(raw),"query_sha256":{k:H(v.encode()) for k,v in queries.items()},
      "expected_kic_count":len(ids),"maxrec":1000,"policy":"no reattempt on error; missing is unresolved; all 14 searched durations and positive finite thresholds/noise required for historical search metadata"}
planfile=root/"KEPLER_JOIN_PLAN.json"; planfile.write_text(json.dumps(plan,sort_keys=True,indent=2)+"\n")
print("FROZEN NASA PLAN",H(planfile.read_bytes()),flush=True)
rows={}
for name,query in queries.items():
    f=root/(name+"_RESPONSE.json")
    if not f.exists():
        r=subprocess.run(["curl","--fail","--silent","--show-error","--proto","=https","--connect-timeout","10","--max-time","60","--max-filesize","5000000","--get","https://exoplanetarchive.ipac.caltech.edu/TAP/sync","--data-urlencode","query="+query,"--data-urlencode","format=json","--data-urlencode","MAXREC=1000"],capture_output=True)
        if r.returncode: print(name,"UNAVAILABLE",r.returncode,flush=True); raise SystemExit(2)
        f.write_bytes(r.stdout)
    b=f.read_bytes(); j=json.loads(b); assert isinstance(j,list) and len(j)<1000
    assert all(int(x["kepid"]) in ids for x in j)
    rows[name]=j; print(name,"ROWS",len(j),"SHA",H(b),flush=True)
group=collections.defaultdict(list)
for row in rows["DR25_STELLAR"]:group[int(row["kepid"])].append(row)
withkoi={int(r["kepid"]) for r in rows["CUMULATIVE_KOI"]}
good={k:v[0] for k,v in group.items() if len(v)==1}
def pos(x):
    return isinstance(x,(int,float)) and math.isfinite(x) and x>0
complete={k for k,r in good.items() if pos(r.get("dataspan")) and pos(r.get("dutycycle")) and r["dutycycle"]<=1 and r.get("timeoutsumry")==1 and all(r.get("timeout"+d)==0 and pos(r.get("mesthres"+d)) and pos(r.get("rrmscdpp"+d)) for d in dur)}
out={"scope":plan["scope"],"nominal_kic":len(ids),"DR25_distinct":len(group),"DR25_unique":len(good),
     "all_14_search_durations_metadata_complete":len(complete),"cumulative_KOI_hosts":len(withkoi),
     "complete_without_cumulative_KOI":len(complete-withkoi),
     "complete_without_cumulative_KOI_and_zero_DR25_ntce":sum(good[k].get("ntce")==0 for k in complete-withkoi),
     "observed_eligible_independent_nulls":0,
     "response_sha256":{n:H((root/(n+"_RESPONSE.json")).read_bytes()) for n in rows}}
(root/"KEPLER_JOIN_RESULT.json").write_text(json.dumps(out,indent=2,sort_keys=True)+"\n")
print("JOIN_RESULT",json.dumps(out,sort_keys=True),flush=True)
