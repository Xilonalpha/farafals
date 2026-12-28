"""Public DR25 derived detection-metric reader. No LightCurve data or protected input."""
from KEPLER_PDM_PLAN import *
import numpy as np
import ctypes as C, ctypes.util
from collections import defaultdict
import math
from statistics import median
assert __debug__
PDM=root/"pdm"
lib=C.CDLL(ctypes.util.find_library("cfitsio"))
I=C.c_int; Q=C.c_longlong; V=C.c_void_p; D=C.c_double; PP=C.POINTER(I); S=C.c_char_p
specs={"ffopen":[C.POINTER(V),S,I,PP],"ffthdu":[V,PP,PP],"ffmahd":[V,I,PP,PP],"ffgnrwll":[V,C.POINTER(Q),PP],"ffgncl":[V,PP,PP],"ffgkyd":[V,S,C.POINTER(D),V,PP],"ffvcks":[V,PP,PP,PP],"ffgcv":[V,I,I,Q,Q,Q,V,V,PP,PP],"ffclos":[V,PP]}
for name,sig in specs.items():
    f=getattr(lib,name);f.argtypes=sig;f.restype=I
def cf(path):
    ptr=V();st=I()
    def call(name,*a):
        r=getattr(lib,name)(*a,C.byref(st))
        if r or st.value:raise RuntimeError(name,st.value)
    call("ffopen",C.byref(ptr),str(path).encode(),0)
    out={}
    try:
        n=I();call("ffthdu",ptr,C.byref(n));assert n.value==15
        for e in range(2,16):
            t=I();rows=Q();cols=I();d=D();a=I();b=I();anynul=I()
            call("ffmahd",ptr,e,C.byref(t));call("ffgnrwll",ptr,C.byref(rows));call("ffgncl",ptr,C.byref(cols));call("ffgkyd",ptr,b"TDUR",C.byref(d),None)
            assert t.value==2 and cols.value==2 and 0<rows.value<=250000 and d.value not in out
            call("ffvcks",ptr,C.byref(a),C.byref(b));assert a.value>=0 and b.value>=0
            values=np.empty((2,rows.value),dtype=np.float32)
            for i in range(2):call("ffgcv",ptr,42,i+1,1,1,rows.value,None,values[i].ctypes.data,C.byref(anynul))
            out[d.value]=(values.T,a.value,b.value)
        return out
    finally:
        st.value=0;call("ffclos",ptr)
def read_header(b,offset):
    h={}
    assert offset%2880==0
    for pos in range(offset,len(b),80):
        rec=b[pos:pos+80].decode("ascii"); key=rec[:8].strip()
        if key=="END":
            end=((pos+80+2879)//2880)*2880
            assert end<=len(b)
            return h,end
        if rec[8:10]=="= ":
            assert key not in h
            raw=rec[10:].strip()
            if raw.startswith("'"):
                h[key]=raw[1:raw[1:].index("'")+1].strip()
            else:h[key]=raw.split("/",1)[0].strip()
    raise ValueError("missing END")
def parse(path,k,kind):
    b=path.read_bytes();assert 0<len(b)<=plan["max_bytes_per_product"] and len(b)%2880==0
    h,pos=read_header(b,0)
    assert h["SIMPLE"]=="T" and h["NAXIS"]=="0" and h["TELESCOP"]=="Kepler" and int(h["KEPLERID"])==k and float(h["DATA_REL"])==25 and h["SOCVER"]=="9.3"
    other=cf(path); tables={};checksums=0;nan_rows=0;total=0
    while pos<len(b):
        h,pos=read_header(b,pos)
        assert h["XTENSION"]=="BINTABLE" and [h[c] for c in ("BITPIX","NAXIS","NAXIS1","PCOUNT","GCOUNT","TFIELDS")]==["8","2","8","0","1","2"]
        assert h["TTYPE1"]=="PERIOD" and h["TUNIT1"]=="Days" and h["TFORM1"]==h["TFORM2"]=="1E"
        assert (h["TTYPE2"],h["TUNIT2"])==({"window":("WINFUNC","Fraction"),"onesigdepth":("ONESIGDEP","PPM")}[kind])
        assert not any(c.startswith(("TSCAL","TZERO","TNULL")) for c in h)
        n=int(h["NAXIS2"]);d=float(h["TDUR"]);assert 0<n<=250000 and pos+n*8<=len(b) and d not in tables
        x=np.frombuffer(b,dtype=">f4",count=n*2,offset=pos).reshape(n,2)
        assert np.array_equal(x,other[d][0],equal_nan=True), "CFITSIO mismatch"
        checksums+=sum(v==1 for v in other[d][1:])
        assert np.isfinite(x[:,0]).all() and (x[:,0]>0).all() and (np.diff(x[:,0])>0).all()
        assert not np.isinf(x[:,1]).any()
        v=x[np.isfinite(x[:,1]),1];assert ((v>=0)&(v<=1)).all() if kind=="window" else (v>0).all()
        nan_rows+=int(np.isnan(x[:,1]).sum());total+=len(x)
        tables[d]=x;pos=((pos+n*8+2879)//2880)*2880
    assert pos==len(b) and set(tables)=={1.5,2,2.5,3,3.5,4.5,5,6,7.5,9,10.5,12,12.5,15}
    return tables,{"sha256":H(b),"bytes":len(b),"extensions":len(tables),"rows":total,"nan_rows":nan_rows,"verified_embedded_checksums":checksums}
def lookup(x,p):
    if not float(x[0,0])<=p<=float(x[-1,0]):return None
    j=int(np.argmin(abs(x[:,0].astype(float)-p)))
    v=float(x[j,1])
    return {"period":float(x[j,0]),"value":v} if math.isfinite(v) else None
def summary(xs):
    return {"n":len(xs),"min":min(xs),"median":median(xs),"max":max(xs)} if xs else {"n":0}
records=[]; buckets=defaultdict(list);counts=defaultdict(lambda:{"valid":0,"above_historical_MES_threshold":0})
for idx,k in enumerate(g):
    w,wr=parse(PDM/f"{idx}-window.fits",k,"window");o,orr=parse(PDM/f"{idx}-onesigdepth.fits",k,"onesigdepth")
    records.extend([wr,orr])
    for durh in plan["duration_hours"]:
        assert np.array_equal(w[durh][:,0],o[durh][:,0])
        for p in plan["period_days"]:
            v=lookup(w[durh],p);z=lookup(o[durh],p)
            if v is None or z is None:continue
            assert v["period"]==z["period"]
            buckets[(durh,p)].append((v["value"],z["value"],abs(v["period"]-p)/p))
            for delta in plan["depth_ppm"]:
                key=str(delta); counts[key]["valid"]+=1
                counts[key]["above_historical_MES_threshold"]+=int(delta/z["value"]>=7.1)
out={"scope":plan["scope"],"plan_sha256":H((root/"KEPLER_PDM_PLAN.json").read_bytes()),"verified_files":len(records),"verified_extensions":sum(r["extensions"] for r in records),"verified_rows":sum(r["rows"] for r in records),"verified_field_values":2*sum(r["rows"] for r in records),"nan_metric_rows":sum(r["nan_rows"] for r in records),"embedded_checksums_verified":sum(r["verified_embedded_checksums"] for r in records),"cfitsio_all_values_equal":True,"products_sha256_sorted":sorted(r["sha256"] for r in records),"total_bytes":sum(r["bytes"] for r in records),"diagnostic_grid_points":3*len(plan["period_days"])*len(plan["duration_hours"]),"jointly_valid_points":sum(map(len,buckets.values())),"maximum_period_relative_error":max(q[2] for v in buckets.values() for q in v),"by_duration_period":[{"duration_hours":d,"period_days":p,"window":summary([t[0] for t in v]),"one_sigma_depth_ppm":summary([t[1] for t in v]),"depth_at_nominal_7p1_ppm":summary([7.1*t[1] for t in v])} for (d,p),v in sorted(buckets.items())],"nominal_mes_by_depth":dict(counts),"certified_independent_nulls":0,"fap":None,"protected_access":False}
(root/"KEPLER_PDM_RESULT.json").write_text(json.dumps(out,sort_keys=True,indent=2,allow_nan=False)+"\n")
print({k:v for k,v in out.items() if k not in ("by_duration_period","products_sha256_sorted")})
