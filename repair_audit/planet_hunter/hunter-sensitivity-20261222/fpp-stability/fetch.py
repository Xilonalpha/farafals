import csv, subprocess, concurrent.futures, pathlib, hashlib
D=pathlib.Path('fits');D.mkdir(exist_ok=True)
def get(x):
 name,expected=x; p=D/name; bits=name.split('-');s=bits[1];tic=bits[2]
 urls=['https://archive.stsci.edu/missions/tess/tid/'+s+'/'+ '/'.join(tic[i:i+4] for i in range(0,16,4))+'/'+name,'https://mast.stsci.edu/api/v0.1/Download/file?uri=mast:TESS/product/'+name]
 err=[]
 for u in urls:
  q=subprocess.run(['curl','-fLsS','--connect-timeout','8','--max-time','90',u,'-o',str(p)],capture_output=True,text=True)
  if q.returncode:err.append(f'{q.returncode}:{q.stderr.strip()}');continue
  h=hashlib.file_digest(p.open('rb'),'sha256').hexdigest()
  if expected and h!=expected:err.append('SHA mismatch '+h);continue
  return [name,'DOWNLOADED',p.stat().st_size,h,u]
 return [name,'UNAVAILABLE',0,';'.join(err),'|'.join(urls)]
rows=list(csv.DictReader(open('frozen.tsv'),delimiter='\t'));jobs=[x for r in rows for x in [(r['fileA'],r['shaA']),(r['fileTPF'],None)]]
with concurrent.futures.ThreadPoolExecutor(8) as ex,open('receipts.tsv','w') as f:
 w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(['filename','status','bytes','sha_or_error','url']);
 for x in ex.map(get,jobs):w.writerow(x);f.flush();print(x[:4],flush=True)
