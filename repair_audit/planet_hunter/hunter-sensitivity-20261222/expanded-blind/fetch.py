import concurrent.futures,hashlib,json,pathlib,subprocess,time,urllib.parse,os
root=pathlib.Path(__file__).parent
manifest=json.loads((root/'roster.json').read_text())
(root/'fits').mkdir(exist_ok=True); (root/'catalogs').mkdir(exist_ok=True)
tasks={}
tap=lambda q:'https://exoplanetarchive.ipac.caltech.edu/TAP/sync?'+urllib.parse.urlencode(dict(query=q,format='json'))
for row in manifest['roster']:
 t=row['tic']; paths=row['A']+row['B']
 for n in paths: tasks['fits/'+n]='https://mast.stsci.edu/api/v0.1/Download/file?uri='+urllib.parse.quote('mast:TESS/product/'+n,safe='')
 for k,u in {
  'toi':tap(f'SELECT tid,toi FROM toi WHERE tid={t}'),
  'ps':tap(f"SELECT tic_id,pl_name FROM pscomppars WHERE tic_id='TIC {t}' OR tic_id='{t}'"),
  'tce':f'https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/{t}/tces/',
  'ctoi':f'https://exofop.ipac.caltech.edu/tess/download_ctoi.php?ctoi={t}&output=pipe'
 }.items():tasks[f'catalogs/{t}-{k}']=u
def get(entry):
 name,url=entry;f=root/name;tmp=f.with_suffix(f.suffix+'.tmp');start=time.monotonic()
 p=subprocess.run(['curl','-fLsS','--proto','=https','--proto-redir','=https','--max-time','45','--retry','1','--retry-max-time','65','-H','Accept-Encoding: identity','-w','%{http_code} %{size_download} %{url_effective}',url,'-o',str(tmp)],capture_output=True,text=True)
 if p.returncode!=0:
  if tmp.exists():tmp.unlink()
  return dict(name=name,url=url,status='UNAVAILABLE',error=p.stderr[:400],elapsed=time.monotonic()-start)
 raw=tmp.read_bytes(); tmp.rename(f)
 return dict(name=name,url=url,status='RETRIEVED',size=len(raw),sha256=hashlib.sha256(raw).hexdigest(),receipt=p.stdout,elapsed=time.monotonic()-start)
receipts=[]
with concurrent.futures.ThreadPoolExecutor(8)as ex:
 for f in concurrent.futures.as_completed(ex.submit(get,e)for e in tasks.items()):
  x=f.result(); receipts.append(x);print(x['name'],x['status'],x.get('sha256',''),flush=True)
(root/'transport.json').write_text(json.dumps(sorted(receipts,key=lambda x:x['name']),indent=2)+'\n')
