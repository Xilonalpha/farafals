"""Post-query descriptive checks; no new query, no protected access."""
import pathlib,json,math,statistics,collections,hashlib
root=pathlib.Path(__file__).parent
read=lambda n:json.loads((root/n).read_bytes())
tic=read("TIC_PILOT_RESPONSE.json")["data"]; ks=read("DR25_STELLAR_RESPONSE.json"); koi={int(x["kepid"]) for x in read("CUMULATIVE_KOI_RESPONSE.json")}
dur=("01p5","02p0","02p5","03p0","03p5","04p5","05p0","06p0","07p5","09p0","10p5","12p0","12p5","15p0")
d={int(r["KIC"]):r for r in tic if str(r.get("KIC")).isdigit() and int(r["KIC"])>0}
sep=[]
for r in ks:
    a=d[int(r["kepid"])]
    ar,ad,br,bd=map(math.radians,(a["ra"],a["dec"],r["ra"],r["dec"]))
    h=math.sin((ad-bd)/2)**2+math.cos(ad)*math.cos(bd)*math.sin((ar-br)/2)**2
    sep.append(math.degrees(2*math.asin(math.sqrt(max(0,min(1,h)))))*3600)
g=[r for r in ks if int(r["kepid"]) not in koi and r.get("ntce")==0 and r.get("timeoutsumry")==1
   and all(r.get("timeout"+s)==0 and r.get("mesthres"+s)==7.1 and isinstance(r.get("rrmscdpp"+s),(int,float)) and r["rrmscdpp"+s]>0 for s in dur)]
def summary(xs):return {"min":min(xs),"median":statistics.median(xs),"max":max(xs)}
o={"scope":"DESCRIPTIVE_NOMINAL_METADATA_NOT_SOURCE_CERTIFICATION",
   "TIC_dispositions":dict(collections.Counter(str(r.get("disposition")) for r in tic)),
   "TIC_duplicate_id_nonempty":sum(r.get("duplicate_id") not in (None,"",0,"0") for r in tic),
   "DR25_nominal_coordinate_differences_arcsec":summary(sep),
   "DR25_noKOI_noTCE_full_14_duration_prior":len(g),
   "DR25_prior_TIC_nonnull_dispositions":sum(d[int(r["kepid"])].get("disposition") is not None for r in g),
   "historical_duration_noise_summary":{f:summary([r[f] for r in g]) for f in ("dataspan","dutycycle","rrmscdpp01p5","rrmscdpp03p0","rrmscdpp06p0")},
   "certified_nulls":0,
   "protected_access":False}
(root/"KEPLER_METADATA_DIAGNOSTICS.json").write_text(json.dumps(o,indent=2,sort_keys=True)+"\n")
print(json.dumps(o,sort_keys=True))
