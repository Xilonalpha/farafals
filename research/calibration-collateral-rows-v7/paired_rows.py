"""One fixed prior-bounded detector-only stage; no data retention."""
import argparse, hashlib, http.client, json, math, pathlib, signal, ssl, statistics, struct, sys
HERE=pathlib.Path(__file__).resolve().parent
OLD=HERE.parent/"calibration-collateral-v4b-r2"
PIN="14f29f650e44a65d2f53e20b0d654908308ebf97e26e87eb57ad5ebdb2b55695"
if hashlib.sha256((OLD/"stage1_metadata.py").read_bytes()).hexdigest()!=PIN:raise SystemExit("V7_OLD_SOURCE_MISMATCH")
sys.path.insert(0,str(OLD))
import stage1_metadata as r2
req=r2.req
BINDING_SHA="8081ca8baede3d388e03bcb1f6ef85795458f5ad72b863e98cd7786df1121750"
START=11520; WIDTH=274308; N=18944; RAW=22858
END=5196502272; TOTAL=5196507840; BLOCK_BYTES=4*WIDTH
RANGES=tuple((START+((2*j+1)*N//16-1)*WIDTH,START+((2*j+1)*N//16+3)*WIDTH-1) for j in range(8))
EXPECTED_RANGES=((324517884,325615115),(974079228,975176459),(1623640572,1624737803),(2273201916,2274299147),(2922763260,2923860491),(3572324604,3573421835),(4221885948,4222983179),(4871447292,4872544523))
SCOPE="STORED_DOMAIN_PAIRED_DETECTOR_COMPONENT_ONLY_NOT_STELLAR_H0"

def check_binding():
    b=(HERE/"PRIOR-METADATA-BINDING.json").read_bytes();req(r2.sha(b)==BINDING_SHA,"V7_PRIOR_BINDING_SHA")
    m=json.loads(b)
    req((m["data_start"],m["row_width"],m["rows"],m["raw_repeat"],m["data_end_exclusive"],m["object_bytes"])==(START,WIDTH,N,RAW,END,TOTAL),"V7_PRIOR_BINDING_LAYOUT")
    req(m["raw_code"]=="J" and m["raw_unit"]=="count" and m["raw_null_stored"]==-1 and m["dimensions"]==[11,2078] and m["all_tscal_tzero_absent"] is True and m["cadence_code"]=="J" and m["cadence_null_declared"] is False and m["time_code"]=="D" and m["pair_declared_clock_equal"] is True and m["pair_declared_scaling_equal"] is True,"V7_PRIOR_BINDING_SCHEMA")
    req(m["absolute_time_verified"] is False and m["full_aperture_transport_verified"] is False,"V7_PRIOR_BINDING_SCOPE")
    req(RANGES==EXPECTED_RANGES and END==START+N*WIDTH and WIDTH==12+3*RAW*4 and 2*8*BLOCK_BYTES==17_555_712 and BLOCK_BYTES<=2*1024*1024,"V7_RANGE_PLAN")
    req(all(START<=a<=b<END and b-a+1==BLOCK_BYTES and (a-START)%WIDTH==0 for a,b in RANGES),"V7_RANGE_BOUNDS")

def decode_row(data):
    req(len(data)==WIDTH,"V7_ROW_LENGTH")
    tb=data[:8];t=struct.unpack(">d",tb)[0];c=struct.unpack_from(">i",data,8)[0]
    req(math.isfinite(t) and c>=0,"V7_INVALID_STORED_TIME_OR_CADENCE")
    raw=struct.unpack_from(">"+str(RAW)+"i",data,12)
    # FITS 4.0 defaults TSCAL=1/TZERO=0; raw null BEFORE applying any scale.
    req(len(raw)==RAW and -1 not in raw,"V7_RAW_STORED_TNULL")
    median=statistics.median(raw)
    req(math.isfinite(median),"V7_RAW_MEDIAN_INVALID")
    return tb,t,c,median

class PairState:
    def __init__(self):self.x=[];self.y=[];self.seen=set();self.prev_c=None;self.prev_t=None
    def add(self,a,b):
        req(len(a)==len(b)==BLOCK_BYTES,"V7_BLOCK_LENGTH")
        for i in range(4):
            xa,ya=decode_row(a[i*WIDTH:(i+1)*WIDTH]),decode_row(b[i*WIDTH:(i+1)*WIDTH])
            ta,t,ca,x=xa;tb,u,cb,y=ya
            req(ta==tb and ca==cb,"V7_STORED_PAIR_MISMATCH")
            req(ca not in self.seen and (self.prev_c is None or ca>self.prev_c) and (self.prev_t is None or t>self.prev_t),"V7_STORED_SAMPLE_ORDER_DUPLICATE")
            self.seen.add(ca);self.prev_c=ca;self.prev_t=t
            self.x.append(x);self.y.append(y)
    def finish(self):
        req(len(self.seen)==len(self.x)==len(self.y)==32,"V7_INCOMPLETE_SAMPLE")
        # Reuse original centered even/odd block model implementation unchanged.
        o=r2.centered_ols_mock(self.x,self.y)
        return {"paired_rows":32,"raw_members_per_row":RAW,"raw_members_examined_both":2*32*RAW,"training_rows":16,"holdout_rows":16,"slope":o["slope"],"holdout_block_squared_errors":[{"block":j,"affine_sse":a,"training_mean_sse":b} for j,(a,b) in zip((1,3,5,7),o["holdout_sse"])],"affine_total_sse":math.fsum(a for a,b in o["holdout_sse"]),"training_mean_total_sse":math.fsum(b for a,b in o["holdout_sse"]),"descriptive_improves":o["descriptive_improves"]}

def scan(fetch,report,source_pair=r2.FROZEN):
    req(tuple(s.kind for s in source_pair)==("lvcol","tvcol"),"V7_SOURCE_ORDER")
    state=PairState()
    for j,(a,b) in enumerate(RANGES):
        bodies=[]
        for s in source_pair:
            req(len(report["attempts"])<16 and sum(x["requested_bytes"] for x in report["attempts"])+BLOCK_BYTES<=17_555_712,"V7_REQUEST_CAP")
            receipt={"kind":s.kind,"block":j,"start":a,"end":b,"requested_bytes":BLOCK_BYTES}
            report["attempts"].append(receipt)
            t=fetch(s,a,b);n=r2.validate_http(s,a,b,t.status,t.headers)
            req(n==BLOCK_BYTES and type(t.body) is bytes and len(t.body)==n,"V7_HTTP_BODY_LENGTH")
            receipt.update(status="VERIFIED_RANGE_BYTES",sha256=r2.sha(t.body))
            bodies.append(t.body)
        state.add(*bodies)
    report["result"]=state.finish()

def live_fetch(s,a,b):
    req(s in r2.FROZEN and (a,b) in RANGES,"V7_LIVE_SCOPE")
    req(hasattr(signal,"setitimer"),"V7_LIVE_DEADLINE_UNAVAILABLE")
    def timeout(*_):raise TimeoutError()
    old=signal.signal(signal.SIGALRM,timeout);signal.setitimer(signal.ITIMER_REAL,20)
    conn=None
    try:
        conn=http.client.HTTPSConnection("archive.stsci.edu",timeout=12,context=ssl.create_default_context())
        conn.request("GET",s.path,headers={"Range":f"bytes={a}-{b}","If-Range":s.etag,"Accept-Encoding":"identity","Connection":"close","User-Agent":"SINTESYS-research-detector-rows-V7"})
        r=conn.getresponse();h=tuple(r.getheaders());n=r2.validate_http(s,a,b,r.status,h)
        req(n==BLOCK_BYTES,"V7_HTTP_BLOCK_SIZE")
        buf=bytearray()
        while len(buf)<n:
            part=r.read(min(4096,n-len(buf)));req(bool(part),"V7_HTTP_BODY_SHORT");buf.extend(part)
        req(len(buf)==n,"V7_HTTP_BODY_LENGTH")
        return r2.Response(r.status,h,bytes(buf))
    except r2.Rejected:raise
    except (TimeoutError,OSError,http.client.HTTPException,ValueError):raise r2.Rejected("V7_HTTP_TRANSPORT_FAILURE") from None
    finally:
        if conn:conn.close()
        signal.setitimer(signal.ITIMER_REAL,0);signal.signal(signal.SIGALRM,old)

def main():
    ap=argparse.ArgumentParser();ap.add_argument("--detector-only-live",action="store_true");args=ap.parse_args()
    if not args.detector_only_live:raise SystemExit("REFUSED: exact separately approved V7 detector-only rows required.")
    report={"scope":SCOPE,"scientific_H0":False,"absolute_time_verified":False,"full_data_integrity_verified":False,"full_aperture_transport_verified":False,"calibration_eligible":False,"raw_output":False,"attempts":[]}
    try:
        check_binding();r2.check_previous_receipts();scan(live_fetch,report)
        report["status"]="DESCRIPTIVE_DETECTOR_COMPONENT_RESULT_ONLY"
        print(json.dumps(report,indent=2,allow_nan=False))
    except r2.Rejected as e:
        report.update(status="NO_GO",reason=str(e));print(json.dumps(report));raise SystemExit(2)
    except (OverflowError,UnicodeError,TypeError,KeyError,ValueError,struct.error):
        report.update(status="NO_GO",reason="V7_MALFORMED_ROW_OR_BINDING");print(json.dumps(report));raise SystemExit(2)
if __name__=="__main__":main()
