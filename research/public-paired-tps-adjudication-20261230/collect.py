from pathlib import Path
import json,subprocess,hashlib,time,os
P=Path(__file__).parent.resolve();urls=json.loads((P/'SOURCE_URLS.json').read_text())
order=['TCE-S'+str(s) for s in (31,32,33,34,105,106,107,108,109)]+['DRN-S'+str(s) for s in (31,32,33,34,105,106,107)]+['DRN128-TARGETINFO','DRN128-PDF']
for key in order:
 u=urls[key];suffix='.csv' if key.startswith('TCE') else '.txt' if key.endswith('TARGETINFO') else '.pdf'
 p=P/(key+suffix);m=P/(key+'.REQUEST_STARTED');fd=os.open(m,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600);os.close(fd)
 h=P/(key+'.headers')
 q=subprocess.run(['curl','--fail','--location','--connect-timeout','12','--max-time','45','--max-filesize','33554432','-sS','-D',str(h),'-o',str(p),'-w','%{http_code} %{time_total} %{size_download}',u],capture_output=True,text=True)
 rec={'source':key,'url':u,'exit_code':q.returncode,'transfer':q.stdout.strip(),'bytes':p.stat().st_size if p.exists() else 0,'sha256':hashlib.sha256(p.read_bytes()).hexdigest()if p.exists()else None, 'header_sha256':hashlib.sha256(h.read_bytes()).hexdigest()if h.exists()else None}
 (P/(key+'.receipt.json')).write_text(json.dumps(rec,sort_keys=True,indent=2)+'\n');print(key,rec['exit_code'],rec['transfer'],rec['sha256'],flush=True)
 if q.returncode or not q.stdout.startswith('200 '): print('STOP on first unavailable provider response',flush=True);break
