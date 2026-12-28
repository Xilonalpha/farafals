"""One authorized public regression TIC 15363900. Exact public source bytes,
bounded HTTPS; no protected roster read. Restricted metadata fixture is not
a full survey, not a null certificate, and not a calibration unit."""
import pathlib,subprocess,re,hashlib,json,sys
root=pathlib.Path(sys.argv[1])
root.mkdir(exist_ok=False)
H=lambda b:hashlib.sha256(b).hexdigest()
PINNED=[('tess2019085135100-s0010-0000000015363900-0140-s_lc.fits', 'https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2Ftess2019085135100-s0010-0000000015363900-0140-s_lc.fits', '9eb1387ea84ed9f0f1685a7ca2b09aac3a0fd2b9e9a12b5cccbe7c2fc1649449', 1920960), ('tess2019112060037-s0011-0000000015363900-0143-s_lc.fits', 'https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2Ftess2019112060037-s0011-0000000015363900-0143-s_lc.fits', 'ab7a076a8b54e87df0713fd03d01e735bfec9a0725669e8a67d2aa16b9b2f2c8', 1984320), ('toi.json', 'https://exoplanetarchive.ipac.caltech.edu/TAP/sync?query=SELECT+tid%2Ctoi%2Ctfopwg_disp+FROM+toi+WHERE+tid%3D15363900&format=json', '3fbbd4c6d76130399b0c79cdf41758669224a91e05b7b216953f0c9728750865', 4), ('confirmed.json', 'https://exoplanetarchive.ipac.caltech.edu/TAP/sync?query=SELECT+pl_name%2Chostname%2Ctic_id%2Cpl_orbper%2Cpl_orbpererr1%2Cpl_orbpererr2%2Cpl_orbper_reflink%2Cpl_tranmid%2Cpl_tranmiderr1%2Cpl_tranmiderr2%2Cpl_tranmid_systemref%2Cpl_tranmid_reflink%2Cpl_trandur%2Cpl_orbperlim%2Cpl_tranmidlim+FROM+pscomppars+WHERE+tic_id%3D%27TIC+15363900%27+OR+tic_id%3D%2715363900%27&format=json', '3fbbd4c6d76130399b0c79cdf41758669224a91e05b7b216953f0c9728750865', 4), ('toi-count.json', 'https://exoplanetarchive.ipac.caltech.edu/TAP/sync?query=SELECT+COUNT%28%2A%29+AS+rows_count+FROM+toi+WHERE+tid%3D15363900&format=json', '1c9b6083f7e96c9f7aa411b7c9b9f20f339cf18c0c0ccc23f27165e341012ddc', 22), ('confirmed-count.json', 'https://exoplanetarchive.ipac.caltech.edu/TAP/sync?query=SELECT+COUNT%28%2A%29+AS+rows_count+FROM+pscomppars+WHERE+tic_id%3D%27TIC+15363900%27+OR+tic_id%3D%2715363900%27&format=json', '1c9b6083f7e96c9f7aa411b7c9b9f20f339cf18c0c0ccc23f27165e341012ddc', 22), ('exo-tce.json', 'https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/15363900/tces/', '7a25e31c170fc23257f1c8fbd25001573814c95e32f864ffc365856b6f9d15a4', 10), ('ctoi.pipe', 'https://exofop.ipac.caltech.edu/tess/download_ctoi.php?ctoi=15363900&output=pipe', '27560dfe85cc3ed65173029ac0ab3564012ae4eb19752cfff8359b7b363d971d', 1259), ('sector-9.sh', 'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_9_lc.sh', '086772a884d8b3340c10fe527e9f4dc473b4118c5c4d43b85808281e3d0b8ec5', 3939222), ('sector-10.sh', 'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_10_lc.sh', 'bcc38357bce13d017dc71f44aac19d3f6e75a2e8094e0dda7144c529617404db', 3939813), ('sector-11.sh', 'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_11_lc.sh', 'fcff92edf45929632a2c54e254b33ddb78d96f6b0177d02245e97496b47c407b', 3938040), ('sector-12.sh', 'https://archive.stsci.edu/missions/tess/download_scripts/sector/tesscurl_sector_12_lc.sh', 'e246a98df26b5bf647d20963615b869dc401fdfe35c18f8689306af6f8cc20df', 3937843), ('eb.csv', 'https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv', '97e81f6c01716a431379ab6bd37d1182b611a485107110e0eba830f817ba7a8f', 1898138)]

results=[]
for name,url,expected,size in PINNED:
    tmp=root/(name+'.part')
    res=subprocess.run(['curl','--fail','--silent','--show-error','--proto','=https','--proto-redir','=https',
        '--location','--max-redirs','2','--max-time','60','--max-filesize',str(size+1024),'-o',str(tmp),'-w','%{http_code}',url],
        capture_output=True,text=True)
    row={'name':name,'http':res.stdout.strip(),'curl_exit':res.returncode}
    if res.returncode==0 and tmp.is_file() and row['http']=='200':
        b=tmp.read_bytes();row.update({'bytes':len(b),'sha256':H(b)})
        if len(b)==size and H(b)==expected:
            row['status']='EXACT_PUBLIC_SOURCE_BYTES';tmp.replace(root/name)
        else:row['status']='CHANGED_SOURCE_BYTES_NOT_ADMITTED'
    else:row['status']='UNAVAILABLE_NOT_NEGATIVE'
    results.append(row)
    (root/'source-receipt.json').write_text(json.dumps({'scope':'PUBLIC_PERMANENT_REGRESSION_ONLY','calibrationEligible':False,'protectedAccess':False,'results':results},indent=2))
    print(name,row['status'],row['http'],flush=True)
    if row['status']!='EXACT_PUBLIC_SOURCE_BYTES':raise SystemExit(2)
pat=re.compile(rb'tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-s_lc[.]fits')
target=15363900;maps={}
for sector in (9,10,11,12):
 d={};ambig=set()
 for m in pat.finditer((root/f'sector-{sector}.sh').read_bytes()):
  if int(m[1])!=sector:continue
  t=int(m[2]);f=m[0]
  if t<=0 or t in ambig:continue
  if t not in d:d[t]=f
  elif d[t]!=f:d.pop(t);ambig.add(t)
 maps[sector]=d
# Deterministically choose 1000 distinct real metadata rows per sector, no
# other TIC appears in both A and B. Public target fixed before reading data.
# Never output unrelated IDs or use their photometry.
used=set();info=[]
for sector in (9,10,11,12):
 d=maps[sector]
 chosen=[]
 if sector in (10,11):
  assert d[target].decode() in ('tess2019085135100-s0010-0000000015363900-0140-s_lc.fits','tess2019112060037-s0011-0000000015363900-0143-s_lc.fits')
  chosen.append(d[target])
 for t,v in sorted(d.items()):
  if t==target or t in used:continue
  chosen.append(v);used.add(t)
  if len(chosen)==1000:break
 assert len(chosen)==1000
 body=b'\n'.join(chosen)+b'\n';(root/f'fixture-sector-{sector}.txt').write_bytes(body)
 info.append({'sector':sector,'source_unique':len(d),'fixture_rows':len(chosen),'fixture_sha256':H(body),'target_in_source':target in d,'target_in_fixture':sector in (10,11)})
# This is a fixed development frame, not full MAST survey.
(root/'fixture-receipt.json').write_text(json.dumps({'scope':'RESTRICTED_PUBLIC_METADATA_FIXTURE_NOT_LIVE_SURVEY_NOT_NULL_POPULATION','target':target,'independentCalibrationUnits':0,'fixture_intersection':1,'indexes':info},indent=2))
print('FIXTURE_DESIGN_READY',json.dumps(info),flush=True)
