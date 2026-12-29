"""Verify and reconstruct exact two previously authorized public regression inputs; no provider network."""
import hashlib,json,pathlib,re,sys,zipfile
plan,metadata,shared,a1,a2,out=map(pathlib.Path,sys.argv[1:]);H=lambda b:hashlib.sha256(b).hexdigest()
raw=plan.read_bytes();assert H(raw)=='83cd8e5136f4c64598afe6aff2b9df77f3522bb55d6e1f0e43d5e95ad64fe2ae';p=json.loads(raw)
assert H(metadata.read_bytes())==p['new_metadata_sha256'] and metadata.stat().st_size==p['new_metadata_bytes']
assert H(shared.read_bytes())==p['prior_metadata_sha256'];out.mkdir(exist_ok=False)
used=set()
with zipfile.ZipFile(metadata) as m,zipfile.ZipFile(shared) as s:
    assert len(m.namelist())==len(set(m.namelist()))
    eb=s.read('eb.csv');assert H(eb)=='97e81f6c01716a431379ab6bd37d1182b611a485107110e0eba830f817ba7a8f'
    for r,artifact in zip(p['records'],[a1,a2]):
        tic=r['tic'];pref=str(tic)+'/';assert artifact.stat().st_size==r['artifactBytes'] and H(artifact.read_bytes())==r['artifactSha256']
        with zipfile.ZipFile(artifact) as a:
            assert len(a.namelist())==len(set(a.namelist()))
            manifest=m.read(pref+'input-manifest.json');source=m.read(pref+'source-receipt.json');used.update([pref+'input-manifest.json',pref+'source-receipt.json'])
            assert H(manifest)==r['inputManifestSha256'] and manifest==a.read('public-fixture/input-manifest.json') and source==a.read('public-fixture/source-receipt.json')
            man=json.loads(manifest);src=json.loads(source);assert man['tic']==tic and man['campaign']==r['campaign'] and man['known_tce_count']==r['tces'] and not man['protected_access'] and man['independent_null_units']==0 and not src['protectedAccess'] and not src['calibrationEligible']
            direct={x['name']:x['sha256'] for x in src['results'] if x['status'] in ('200','ARCHIVED_REPO_BYTES')};idx={f"fixture-sector-{x['sector']}.txt":x['fixture_sha256'] for x in man['indexes']}
            rows=man['source_rows'];assert len(rows)==len({x['name'] for x in rows})
            data={'input-manifest.json':manifest,'source-receipt.json':source};meta_count=fits_count=0
            for row in rows:
                n,h,sz=row['name'],row['sha256'],row['bytes'];assert re.fullmatch(r'[A-Za-z0-9._-]+',n) and n not in ('.','..') and h==direct.get(n,idx.get(n))
                if n.endswith('.fits'):
                    assert sz<5_000_000;path='terminal-output/custody/fits/'+h+'.fits';assert a.getinfo(path).file_size==sz;b=a.read(path);fits_count+=1
                elif n in ('sector-97.sh','sector-98.sh'):continue # full catalog scripts are not used in regression
                elif n=='eb.csv':b=eb
                else:
                    assert sz<100_000 and m.getinfo(pref+n).file_size==sz;b=m.read(pref+n);used.add(pref+n);meta_count+=1
                assert len(b)==sz and H(b)==h;data[n]=b
            assert fits_count==r['fitsCount'] and meta_count==r['fileCount']
            d=out/str(tic);d.mkdir()
            for n,b in data.items():(d/n).write_bytes(b)
            (d/'replay-receipt.json').write_text(json.dumps({'scope':'EXACT_RETAINED_PUBLIC_BYTES_NOT_LIVE_SURVEY_NOT_NULL','sourceArtifactId':r['artifactId'],'sourceArtifactSha256':r['artifactSha256'],'inputManifestSha256':r['inputManifestSha256'],'newProviderRequests':0,'protectedAccess':False,'calibrationEligible':False,'verifiedInputs':[{'name':n,'sha256':H(b),'bytes':len(b)} for n,b in sorted(data.items())]},indent=2,sort_keys=True)+'\n')
            print('RETAINED_RESIDUAL_INPUTS_PASS',tic,len(data),fits_count)
    assert used==set(m.namelist())
