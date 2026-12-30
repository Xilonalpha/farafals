import csv,hashlib,collections,decimal,itertools,math,json,statistics, pathlib
D=decimal.Decimal
p=pathlib.Path(__file__).parent
def read(n,sha):
    b=(p/n).read_bytes(); assert hashlib.sha1(b'blob '+str(len(b)).encode()+b'\0'+b).hexdigest()==sha
    return list(csv.DictReader(b.decode().splitlines())),hashlib.sha256(b).hexdigest()
near,nh=read('public-nearby.csv','84433bed6419e8e34f625320d5aba0ac6af671b4')
allsky,ah=read('public-allsky.csv','41e411458894a1e3a3fe13179fe44485c81d6a62')
def key(r):
    return int(r['tic']),D(r['P']),D(r['depth_ppm']),int(r['n_in'])
def yes(r,c):
    assert r[c] in {'True','False'}
    return r[c]=='True'
def describe(rows):
    assert all(not yes(r,'detected') or yes(r,'hit') for r in rows)
    return dict(n=len(rows),hits=sum(yes(r,'hit')for r in rows),detected=sum(yes(r,'detected')for r in rows),median_runtime_seconds=statistics.median(float(r['runtime'])for r in rows))
g=collections.defaultdict(dict)
for r in near:
    k=key(r);assert r['method']not in g[k];g[k][r['method']]=r
methods=sorted({r['method']for r in near});assert len(g)==300 and len(near)==900 and all(sorted(v)==methods for v in g.values())
assert len({k[0]for k in g})==len(g)
def paired(a,b,k):
    n01=sum(not yes(v[a],k)and yes(v[b],k)for v in g.values());n10=sum(yes(v[a],k)and not yes(v[b],k)for v in g.values());n=n01+n10
    p=min(1.,2*sum(math.comb(n,i)for i in range(min(n01,n10)+1))/2**n) if n else 1.
    # independent computation from paired binary vectors
    z=[int(yes(v[b],k))-int(yes(v[a],k))for v in g.values()];assert z.count(1)==n01 and z.count(-1)==n10
    assert sum(z)==n01-n10
    return dict(a_only=n10,b_only=n01,net_b_minus_a=n01-n10,descriptive_exact_two_sided_p_if_independent=p)
bins={n:[]for n in ('lt100','100_lt300','300_lt800','ge800')}
for k,v in g.items():
    d=k[2];n='lt100'if d<100 else '100_lt300'if d<300 else '300_lt800'if d<800 else 'ge800'
    bins[n].append(v)
binres={n:{'injections':len(vs),'methods':{m:describe([v[m]for v in vs])if vs else None for m in methods}}for n,vs in bins.items()}
ag=collections.defaultdict(list)
for r in allsky:ag[key(r)].append(r)
samples=sorted({r['sample']for r in allsky})
for k,vs in ag.items():assert len({(r['method'],r['sample'])for r in vs})==len(vs)
nearout={'n_rows':len(near),'unique_injections':len(g),'unique_hosts':len({k[0]for k in g}),'methods':{m:describe([v[m]for v in g.values()])for m in methods},'paired':{f'{a}_vs_{b}':{k:paired(a,b,k)for k in ('hit','detected')}for a,b in itertools.combinations(methods,2)},'any_detected':sum(any(yes(r,'detected')for r in v.values())for v in g.values()),'all_detected':sum(all(yes(r,'detected')for r in v.values())for v in g.values()),'methods_detected_histogram':dict(sorted(collections.Counter(sum(yes(r,'detected')for r in v.values())for v in g.values()).items())),'depth_bins':binres}
allout={'n_rows':len(allsky),'unique_full_keys':len(ag),'unique_hosts':len({k[0]for k in ag}),'sample_counts':{s:describe([r for r in allsky if r['sample']==s])for s in samples},'repetition_histogram':dict(sorted(collections.Counter(len(v)for v in ag.values()).items())),'repeated_keys_with_detection_disagreement':sum(len({yes(r,'detected')for r in v})>1 for v in ag.values()),'repeated_keys_with_hit_disagreement':sum(len({yes(r,'hit')for r in v})>1 for v in ag.values()),'ever_detected':sum(any(yes(r,'detected')for r in v)for v in ag.values()),'ever_hit':sum(any(yes(r,'hit')for r in v)for v in ag.values()),'exact_nominal_period_depth_keys':len({(k[0],k[1],k[2])for k in ag})}
print(json.dumps({'scope':'EXTERNAL_MATCHED_INJECTIONS_NOT_HUNTER_NOT_EQUAL_FAR','source_commit':'e2eee928fd621f75c1621f6b4206d34bb222ae59','nearby_sha256':nh,'allsky_sha256':ah,'nearby':nearout,'allsky':allout,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
