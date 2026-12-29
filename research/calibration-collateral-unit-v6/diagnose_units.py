"""One fixed prior-header reread, metadata-only; no data-row mode."""
import argparse, dataclasses, decimal, hashlib, json, pathlib, sys
HERE=pathlib.Path(__file__).resolve().parent
V5=HERE.parent/"calibration-collateral-hdu-v5"
PIN="beea676005060acd009aac6ab58dcbb95300b2b5b1e689651f00f83be4a06e26"
if hashlib.sha256((V5/"diagnose_hdus.py").read_bytes()).hexdigest()!=PIN:raise SystemExit("V6_OLD_SOURCE_MISMATCH")
sys.path.insert(0,str(V5))
import diagnose_hdus as v5
r2=v5.r2;req=r2.req
EXPECTED={
 "lvcol":("82384696dd45f12deddc46efe03f20b4548d1c45dba183fba4fbdac992bad54c","b913d6587fe792aa97da8caa0276bc2dd331a2ac728cbbee9543433e6da188f5"),
 "tvcol":("39507809c5970040f7dadc1b10ce18b87610afa1024c7ab6c0cb78c79e1950f6","41819289a6748ff68b69b48f2f3c13eead57ca4627c38500e4e28d544335db83")}
RANGES=((0,8639),(8640,11519))
SCOPE="FIXED_PRIOR_COLLATERAL_HEADER_UNIT_DIAGNOSIS_NOT_SCIENTIFIC"

def category(h,k,allowed,normalize=lambda x:x):
    if k not in h:return "MISSING"
    if type(h[k]) is not str:return "INVALID_TYPE"
    c=normalize(h[k]);return c if c in allowed else "OTHER"

def number(h,k):
    if k not in h:return {"status":"MISSING"}
    try:return {"status":"DECLARED","value":str(r2.dec(h[k]))}
    except r2.Rejected:return {"status":"INVALID"}

def audit(s,h,o,start):
    first=v5.first_extent(s,h,o,start)
    req(start==11520 and first[0]==274308 and first[1]==18944 and first[3]==5196504960,"V6_PRIOR_STRUCTURE_MISMATCH")
    fields={}
    cols=[("TIME","D"),("CADENCENO","J"),(s.kind.upper()+"_RAW","J"),(s.kind.upper()+"_CAL","E"),(s.kind.upper()+"_ERR","E")]
    for j,(name,code) in enumerate(cols,1):
        repeat=int(h[f"TFORM{j}"][:-1] or "1")
        dims=r2.dimensions(h.get(f"TDIM{j}"),repeat)
        units={1:{"d","day","days","jd - 2457000, days","bjd - 2457000, days"},2:{"count","counts",""},3:{"adu","count"},4:{"dn/sec","dn/s"},5:{"dn/sec","dn/s"}}[j]
        fields[name]={"storage_code":code,"repeat":repeat,"dimensions":dims,"unit":category(h,f"TUNIT{j}",units,str.lower),"scale":number(h,f"TSCAL{j}"),"zero":number(h,f"TZERO{j}"),"null":number(h,f"TNULL{j}")}
    blockers=[]
    units=[fields[name]["unit"] for name,_ in cols]
    if units[2] not in ("adu","count"):blockers.append("RAW_UNIT_NOT_DOCUMENTED_ADU_OR_COUNT")
    if units[0] in ("OTHER","MISSING","INVALID_TYPE"):blockers.append("TIME_COLUMN_UNIT_UNVERIFIED")
    if units[1] not in ("MISSING","","count","counts"):blockers.append("CADENCE_COLUMN_UNIT_UNVERIFIED")
    if any(u not in ("dn/sec","dn/s") for u in units[3:]):blockers.append("CAL_OR_ERR_UNIT_UNVERIFIED")
    times={"TIMESYS":category(h,"TIMESYS",{"TDB","UTC","TT","TAI"}),"TIMEUNIT":category(h,"TIMEUNIT",{"d","day","days","s","sec"},str.lower)}
    for k in ("TIMEZERO","TIMEOFFS","JDREFI","JDREFF","BJDREFI","BJDREFF","JDREF","BJDREF","MJDREFI","MJDREFF","MJDREF","TIMEPIXR","TIMEDEL","TSTART","TSTOP"):
        times[k]=number(h,k)
    for k in ("TIMEZERO","TIMEPIXR","TIMEDEL","TSTART","TSTOP"):
        if times[k]["status"]!="DECLARED":blockers.append("CLOCK_"+k+"_"+times[k]["status"])
    if times["TIMEUNIT"] not in ("d","day","days"):blockers.append("CLOCK_GLOBAL_TIMEUNIT_UNVERIFIED")
    if times["TIMESYS"]!="TDB":blockers.append("CLOCK_TIMESYS_NOT_TDB")
    try:r2.clock(h)
    except r2.Rejected as e:blockers.append("STRICT_R2_CLOCK:"+str(e))
    # Do not silently add an offset or alternative reference unhandled by R2.
    for k in ("TIMEOFFS","JDREF","BJDREF","MJDREFI","MJDREFF","MJDREF"):
        if k in h:blockers.append("ADDITIONAL_CLOCK_CARD_REQUIRES_REVIEW:"+k)
    geom={k:number(h,k) for k in ("LVCSA","LVCEA","TVCSA","TVCEA","SCCSA","SCCEA","SCIROWS","SCIROWE","VROWS","VROWE","SMROWS","SMROWE","BFROWS","BFROWE","GAINA","READNOIA","MEANBLCA","NREADOUT","FXDOFF","DEADC","INT_TIME","READTIME","FRAMETIM","NUM_FRM")}
    geom["SCICOLHA"]="DECLARED_TRUE" if h.get("SCICOLHA") is True else "DECLARED_FALSE" if h.get("SCICOLHA") is False else "MISSING_OR_INVALID"
    raw=fields[cols[2][0]]
    keys=("LVCSA","LVCEA") if s.kind=="lvcol" else ("TVCSA","TVCEA")
    if not (all(type(h.get(k)) is int for k in keys) and 0<h[keys[0]]<=h[keys[1]] and len(raw["dimensions"])==2 and h[keys[1]]-h[keys[0]]+1==raw["dimensions"][0]):
        blockers.append("SERIAL_COLUMN_RANGE_MEMBERSHIP_UNVERIFIED")
    if geom["SCICOLHA"]=="MISSING_OR_INVALID":blockers.append("SERIAL_READ_ORDER_UNVERIFIED")
    # Explicit alias mapping solely for old layout validation; no data/sample reads.
    mapped=dict(h)
    if units[2]=="count":mapped["TUNIT3"]="ADU"
    try:
        v=r2.layout(dataclasses.replace(s,total=first[3]),mapped,o,start)
        strict="DOCUMENTED_RAW_ALIAS_AND_R2_LAYOUT_ACCEPTED_METADATA_ONLY"
    except r2.Rejected as e:
        strict="R2_LAYOUT_REMAINS_BLOCKED";blockers.append("STRICT_R2_LAYOUT:"+str(e))
    return {"kind":s.kind,"raw_unit_mapping":"COUNT_DOCUMENTED_DIGITAL_NUMBERS_ADU_NO_RESCALE" if units[2]=="count" else "ADU_AS_DECLARED" if units[2]=="adu" else "UNVERIFIED","columns":fields,"clock":times,"geometry":geom,"strict_layout":strict,"metadata_blockers":sorted(set(blockers)),"full_aperture_transport_verified":False}

def scan(s,fetch,expected=None):
    if expected is None:expected=EXPECTED[s.kind]
    bodies=[];receipts=[]
    for (a,b),sha in zip(RANGES,expected):
        t=fetch(s,a,b);n=r2.validate_http(s,a,b,t.status,t.headers)
        req(type(t.body) is bytes and len(t.body)==n,"V6_HTTP_BODY")
        req(r2.sha(t.body)==sha,"V6_PREVIOUS_HEADER_SHA_MISMATCH")
        bodies.append(t.body);receipts.append({"start":a,"end":b,"sha256":sha})
    buf=b"".join(bodies)
    try:
        ph,po,pe=r2.header(buf,0);r2.require_primary(s,ph,po)
        h,o,start=r2.header(buf,pe)
    except r2.NeedHeader:raise r2.Rejected("V6_HEADER_INCOMPLETE") from None
    req(start==len(buf),"V6_NOT_EXACT_HEADER_EXTENT")
    out=audit(s,h,o,start);out["metadata_ranges"]=receipts
    return out

def main():
    ap=argparse.ArgumentParser();ap.add_argument("--metadata-only-live",action="store_true");args=ap.parse_args()
    if not args.metadata_only_live:raise SystemExit("REFUSED: V6 metadata-only requires explicit independent approval; no data-row mode exists.")
    report={"scope":SCOPE,"targeted_row_range_requests":0,"stage2_authorized":False,"scientific_H0":False,"full_data_integrity_verified":False,"objects":[],"attempted_metadata_ranges":[]}
    def fetch(s,a,b):
        req(s in r2.FROZEN and (a,b) in RANGES and len(report["attempted_metadata_ranges"])<4,"V6_LIVE_BUDGET")
        req(not any(x["kind"]==s.kind and x["start"]==a for x in report["attempted_metadata_ranges"]),"V6_LIVE_REPEAT")
        report["attempted_metadata_ranges"].append({"kind":s.kind,"start":a,"end":b,"requested_bytes":b-a+1})
        return v5.live_fetch(s,a,b)
    try:
        r2.check_previous_receipts()
        for s in r2.FROZEN:report["objects"].append(scan(s,fetch))
        a,b=report["objects"]
        report["pair_declared_clock_equal"]=a["clock"]==b["clock"]
        report["pair_declared_time_and_cadence_scaling_equal"]=all(a["columns"][k][f]==b["columns"][k][f] for k in ("TIME","CADENCENO") for f in ("scale","zero","null"))
        report["pair_cadence_alignment_verified"]=False
        report["status"]="DECLARED_METADATA_DIAGNOSED_NO_ROW_AUTHORIZATION"
        print(json.dumps(report,indent=2,allow_nan=False))
    except r2.Rejected as e:
        report.update(status="NO_GO",reason=str(e));print(json.dumps(report));raise SystemExit(2)
    except (decimal.DecimalException,OverflowError,UnicodeError,TypeError,KeyError,ValueError):
        report.update(status="NO_GO",reason="V6_MALFORMED_METADATA");print(json.dumps(report));raise SystemExit(2)
if __name__=="__main__":main()
