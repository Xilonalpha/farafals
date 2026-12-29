"""Re-use retained public regression inputs; no provider request or protected access."""
import hashlib,json,pathlib,sys,zipfile
meta,artifact,out=map(pathlib.Path,sys.argv[1:4])
H=lambda b:hashlib.sha256(b).hexdigest()
M='33db7fc4103a45ac18d588b408ad6e082705edad5a4b9fee1219af7b64664ecb'
A='ddcd6f75f05e114c78991cdb1cd545d1cda28064e8357da5635b3adeed32c322'
assert meta.is_file() and meta.stat().st_size==802685 and H(meta.read_bytes())==M
assert artifact.is_file() and artifact.stat().st_size==2491493 and H(artifact.read_bytes())==A
pins={
'toi.json':'3fbbd4c6d76130399b0c79cdf41758669224a91e05b7b216953f0c9728750865',
'confirmed.json':'3fbbd4c6d76130399b0c79cdf41758669224a91e05b7b216953f0c9728750865',
'toi-count.json':'1c9b6083f7e96c9f7aa411b7c9b9f20f339cf18c0c0ccc23f27165e341012ddc',
'confirmed-count.json':'1c9b6083f7e96c9f7aa411b7c9b9f20f339cf18c0c0ccc23f27165e341012ddc',
'exo-tce.json':'7a25e31c170fc23257f1c8fbd25001573814c95e32f864ffc365856b6f9d15a4',
'ctoi.pipe':'27560dfe85cc3ed65173029ac0ab3564012ae4eb19752cfff8359b7b363d971d',
'eb.csv':'97e81f6c01716a431379ab6bd37d1182b611a485107110e0eba830f817ba7a8f',
'fixture-sector-9.txt':'fd60eb34d8a5b0cc9b3fc638fa1810e38eccaf7dee84cc691e1628227f0cb3ce',
'fixture-sector-10.txt':'153c5887fc73b02c596b558135b254084e16ece0380dd38913951abcb5f1f7d5',
'fixture-sector-11.txt':'413cf8aa7d9e598ab36ce0d3bde788fec4288ce9337ef6b3fcf27447c7f580b9',
'fixture-sector-12.txt':'bd35b63f32647731e3f7ae8c6803a6df711308921152a3c1c34e27913f57c84e'}
fits={
'tess2019085135100-s0010-0000000015363900-0140-s_lc.fits':('9eb1387ea84ed9f0f1685a7ca2b09aac3a0fd2b9e9a12b5cccbe7c2fc1649449',1920960),
'tess2019112060037-s0011-0000000015363900-0143-s_lc.fits':('ab7a076a8b54e87df0713fd03d01e735bfec9a0725669e8a67d2aa16b9b2f2c8',1984320)}
data={}
with zipfile.ZipFile(meta) as m,zipfile.ZipFile(artifact) as a:
    expected=set(pins)|{'source-receipt.json','fixture-receipt.json'}
    assert set(m.namelist())==expected and len(m.namelist())==len(expected)
    assert len(a.namelist())==len(set(a.namelist()))
    for n,h in pins.items():
        assert m.getinfo(n).file_size<=2_000_000
        b=m.read(n);assert H(b)==h;data[n]=b
    for n in ('source-receipt.json','fixture-receipt.json'):
        b=m.read(n);assert b==a.read('public-fixture/'+n);data[n]=b
    for n,(h,size) in fits.items():
        z='terminal-output/custody/fits/'+h+'.fits';assert a.getinfo(z).file_size==size
        b=a.read(z);assert H(b)==h;data[n]=b
s=json.loads(data['source-receipt.json']);f=json.loads(data['fixture-receipt.json'])
assert s['protectedAccess'] is False and s['calibrationEligible'] is False
assert f['target']==15363900 and f['fixture_intersection']==1 and f['independentCalibrationUnits']==0
direct={x['name']:x['sha256'] for x in s['results'] if x['status']=='EXACT_PUBLIC_SOURCE_BYTES'}
idx={f"fixture-sector-{x['sector']}.txt":x['fixture_sha256'] for x in f['indexes']}
for n,h in {**pins,**{n:v[0] for n,v in fits.items()}}.items():
    assert h==direct.get(n,idx.get(n))
out.mkdir(exist_ok=False)
for n,b in data.items():(out/n).write_bytes(b)
(out/'replay-receipt.json').write_text(json.dumps({
    'scope':'RETAINED_EXACT_PUBLIC_REGRESSION_BYTES_NOT_LIVE_SURVEY_NOT_NULL_POPULATION',
    'priorArtifactId':18068758099,'priorArtifactSHA256':A,'metadataSHA256':M,
    'newProviderRequests':0,'protectedAccess':False,'calibrationEligible':False,
    'verifiedInputs':[{ 'name':n,'bytes':len(data[n]),'sha256':H(data[n]) } for n in sorted(data)]},indent=2,sort_keys=True)+'\n')
print('RETAINED_PUBLIC_REGRESSION_EXACT_BYTES',len(pins)+len(fits),'NO_NEW_PROVIDER_REQUESTS')
