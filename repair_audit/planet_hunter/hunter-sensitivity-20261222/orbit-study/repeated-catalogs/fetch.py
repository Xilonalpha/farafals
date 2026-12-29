import concurrent.futures,hashlib,json,pathlib,subprocess,time,urllib.parse,re,csv,datetime
root=pathlib.Path(__file__).parent
T=[238870367,294092966,290032774];tasks={};receipts=[]
tap=lambda q:'https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode(dict(query=q,format='json'))
for t in T:
 for k,u in {'toi':tap(f'SELECT tid,toi,tfopwg_disp,pl_orbper,pl_tranmid,pl_trandurh FROM toi WHERE tid={t}'), 'ps':tap(f"SELECT pl_name,hostname,tic_id,pl_orbper,pl_orbpererr1,pl_orbpererr2,pl_orbper_reflink,pl_tranmid,pl_tranmiderr1,pl_tranmiderr2,pl_tranmid_systemref,pl_tranmid_reflink,pl_trandur,pl_orbperlim,pl_tranmidlim FROM pscomppars WHERE tic_id='TIC {t}' OR tic_id='{t}'"),'toi-count':tap(f'SELECT COUNT(*) AS rows_count FROM toi WHERE tid={t}'),'ps-count':tap(f"SELECT COUNT(*) AS rows_count FROM pscomppars WHERE tic_id='TIC {t}' OR tic_id='{t}'"),'tce':f'https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/{t}/tces/','ctoi':f'https://exofop.ipac.caltech.edu/tess/download_ctoi.php?ctoi={t}&output=pipe'}.items():tasks[f'{t}-{k}']=u
tasks['eb']='https://archive.stsci.edu/hlsps/tess-ebs/hlsp_tess-ebs_tess_lcf-ffi_s0001-s0026_tess_v1.0_cat.csv'
def get(entry):
 name,url=entry;f=root/name;tmp=f.with_suffix(f.suffix+'.tmp');start=time.monotonic()
 p=subprocess.run(['curl','-fLsS','--proto','=https','--proto-redir','=https','--max-time','35','-H','Accept-Encoding: identity','-w','%{http_code} %{size_download} %{url_effective}',url,'-o',str(tmp)],capture_output=True,text=True)
 d=dict(name=name,url=url,utc=datetime.datetime.now(datetime.timezone.utc).isoformat(),receipt=p.stdout,elapsed=time.monotonic()-start)
 if p.returncode!=0:
  if tmp.exists():tmp.unlink()
  return dict(d,status='UNAVAILABLE',error=p.stderr[:400])
 raw=tmp.read_bytes(); tmp.rename(f)
 return dict(d,status='RETRIEVED',size=len(raw),sha256=hashlib.sha256(raw).hexdigest())
def run(tasks):
 with concurrent.futures.ThreadPoolExecutor(12)as ex:
  for f in concurrent.futures.as_completed(ex.submit(get,e)for e in tasks.items()):
   x=f.result(); receipts.append(x);print(x['name'],x['status'],x.get('sha256',''),flush=True)
run(tasks);infos={}
for t in T:
 try: payload=json.loads((root/f'{t}-tce').read_text())
 except:continue
 for event in payload['TCE']:
  m=re.fullmatch(r'(s\d{4}-s\d{4}):TCE_(\d+)',event)
  if m:infos[f'{t}-{event.replace(":","-")}']=f'https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/{t}/info/?tce={m[2]}&sector={m[1]}'
run(infos)
(root/'receipts.json').write_text(json.dumps(sorted(receipts,key=lambda x:x['name']),indent=2)+'\n')
