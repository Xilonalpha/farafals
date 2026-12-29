"""Public metadata only. Never run download scripts or read protected registries."""
import hashlib, json, pathlib, re, subprocess, collections
root=pathlib.Path(__file__).parent
H=lambda b:hashlib.sha256(b).hexdigest()
SECTORS=(14,15,16,26)
p=re.compile(rb'tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-s_lc[.]fits')
maps={}; receipt={}
for s in SECTORS:
    b=(root/f's{s}-native-index.sh').read_bytes()
    rows=b.splitlines(); assert rows[0]==b'#!/bin/sh'
    names=collections.defaultdict(set)
    for row in rows[1:]:
        hits=p.findall(row); assert len(hits)==2 and hits[0]==hits[1] and int(hits[0][0])==s
        t=int(hits[0][1]); assert t>0
        names[t].update(m.group(0) for m in p.finditer(row))
    maps[s]={t for t,fs in names.items() if len(fs)==1}
    receipt[str(s)]={"sha256":H(b),"bytes":len(b),"rows":len(rows)-1,"distinct":len(names),"unique_product":len(maps[s]),"ambiguous":len(names)-len(maps[s])}
pairs={f'{a}-{b}':len(maps[a]&maps[b]) for i,a in enumerate(SECTORS) for b in SECTORS[i+1:]}
all_counts=collections.Counter(t for v in maps.values() for t in v)
frame=sorted(maps[14]&maps[15],key=lambda t:(H(b'sintesys-exovetter-metadata-pilot-v1|'+str(t).encode()),t))
sample=frame[:256]; assert len(sample)==256
plan={"scope":"PUBLIC_METADATA_ONLY_NOT_ELIGIBLE_NULL_OR_PHOTOMETRY","index_receipts":receipt,
      "pair_counts":pairs,"native_unique_hosts":len(all_counts),"native_hosts_by_sector_count":dict(collections.Counter(all_counts.values())),
      "sample_size":256,"sample_rule":"first 256 ascending SHA256 of utf8 sintesys-exovetter-metadata-pilot-v1|TIC over unique-product S14/S15 intersection",
      "sample_sha256":H(("\n".join(map(str,sample))+"\n").encode()),
      "max_mast_calls":1,"max_nasa_tap_calls":2,"failure_policy":"stop on network/invalid/incomplete response; never substitute absence",
      "protected_access":False}
def freeze(name,value):
    raw=(json.dumps(value,indent=2,sort_keys=True)+"\n").encode()
    file=root/name
    if file.exists(): assert file.read_bytes()==raw
    else: file.write_bytes(raw)
    return H(raw)
phash=freeze("NATIVE_METADATA_PLAN.json",plan)
print("PLAN",phash, "PUBLIC_INDEXES",json.dumps(receipt), "PAIRS",json.dumps(pairs),"MULTI",sum(v>=2 for v in all_counts.values()),flush=True)
q={"service":"Mast.Catalogs.Filtered.Tic","params":{"columns":"ID,KIC,GAIA,ra,dec,Tmag,pmRA,pmDEC,disposition,duplicate_id","filters":[{"paramName":"ID","values":[str(t) for t in sample]}]},"format":"json","pagesize":1000,"page":1}
if not (root/"TIC_PILOT_RESPONSE.json").exists():
    r=subprocess.run(["curl","--fail","--silent","--show-error","--proto","=https","--connect-timeout","10","--max-time","60","--max-filesize","5000000","--data-urlencode","request="+json.dumps(q,separators=(',',':')),"https://mast.stsci.edu/api/v0/invoke"],capture_output=True)
    if r.returncode:
        print("MAST_UNAVAILABLE",r.returncode,flush=True); raise SystemExit(2)
    (root/"TIC_PILOT_RESPONSE.json").write_bytes(r.stdout)
raw=(root/"TIC_PILOT_RESPONSE.json").read_bytes()
j=json.loads(raw); data=j.get("data"); print("MAST",j.get("status"),"ROWS",len(data) if isinstance(data,list) else None,"SHA",H(raw),flush=True)
if j.get("status")!="COMPLETE" or not isinstance(data,list): raise SystemExit(3)
def integral(x):
    return int(str(x)) if re.fullmatch(r"[1-9][0-9]*",str(x)) else None
groups=collections.defaultdict(list)
for row in data:
    t=integral(row.get("ID"))
    if t not in sample: raise ValueError("outside requested roster")
    groups[t].append(row)
out={"scope":plan["scope"],"plan_sha256":phash,"response_sha256":H(raw),"returned_distinct":len(groups),
     "missing":len(sample)-len(groups),"duplicate_response_tics":sum(len(v)!=1 for v in groups.values())}
single={t:v[0] for t,v in groups.items() if len(v)==1}
if single and not all({"ID","KIC","GAIA"}<=r.keys() for r in single.values()):raise ValueError("schema missing")
kic=collections.Counter(integral(r.get("KIC")) for r in single.values())
gaia=collections.Counter(integral(r.get("GAIA")) for r in single.values())
out["positive_kic"]=sum(v for k,v in kic.items() if k is not None)
out["positive_gaia_dr2"]=sum(v for k,v in gaia.items() if k is not None)
out["nonunique_kic_rows"]=sum(v for k,v in kic.items() if k is not None and v>1)
out["nonunique_gaia_rows"]=sum(v for k,v in gaia.items() if k is not None and v>1)
ids=sorted(k for k,v in kic.items() if k is not None and v==1)
out["unique_nominal_kic"]=len(ids)
# Explicitly not a source-level or null certification. NASA metadata needed.
out["actual_new_eligible_independent_nulls"]=0
freeze("NATIVE_METADATA_PILOT_RESULT.json",out)
print("METADATA_RESULT",json.dumps(out,sort_keys=True),flush=True)
