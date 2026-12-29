import concurrent.futures,csv,hashlib,subprocess,pathlib,urllib.parse,sys,os,time,re,fcntl
p=pathlib.Path(__file__).resolve().parent
assert hashlib.sha256((p/'roster.tsv').read_bytes()).hexdigest()=="b70a21d19c25b0269f6074d43eb89f182dadcc38594a186cfa1ec487466a2392"
assert hashlib.sha256((p/'bounds.tsv').read_bytes()).hexdigest()=="04752e9e2160f542fabbf90e7e955a9805e8693c1d995c9a08aa24d53254e022"
rows=sorted(csv.DictReader((p/'roster.tsv').open(),delimiter='\t'),key=lambda r:(int(r['rank']),int(r['sectorA'])))
out=p/'batches';out.mkdir(exist_ok=True)
cp=':'.join(str(x) for x in sorted(pathlib.Path(os.environ.get('KOTLIN_JARS','/tmp/sint-hunter-science/jars')).glob('*.jar'))) + ':' + str(p/'replay.jar')
header=['tic','sectorA','sectorB','fileA','fileB','shaA','shaB','bytesA','bytesB','urlA','urlB']
def fetch(job):
 r,k,d=job;name=r['file'+k];f=d/name
 tid=str(r['tic']).zfill(16);s=int(r['sector'+k])
 direct=f'https://archive.stsci.edu/missions/tess/tid/s{s:04d}/'+'/'.join(tid[i:i+4] for i in range(0,16,4))+'/'+name
 mast='https://mast.stsci.edu/api/v0.1/Download/file?'+urllib.parse.urlencode({'uri':'mast:TESS/product/'+name})
 previous=d/'products.tsv'
 expected=None
 if previous.is_file():
  old=next((x for x in csv.DictReader(previous.open(),delimiter='\t') if x['tic']==r['tic']),None)
  if old and re.fullmatch(r'[0-9a-f]{64}',old.get('sha'+k,'')):
   expected=old['sha'+k]
   urls=tuple(dict.fromkeys((old['url'+k],mast,direct)))
  else:urls=(mast,direct)
 else:urls=(mast,direct)
 if f.exists() and expected is None: f.unlink() # unreceipted incomplete delivery; same target redownload
 for u in urls:
  try:
   if not f.exists():
    subprocess.run(['curl','-fsSL','--max-time','60','--retry','1','--retry-delay','2',u,'-o',str(f)+'.part'],check=True)
    b=pathlib.Path(str(f)+'.part').read_bytes();assert b.startswith(b'SIMPLE  =') and len(b)%2880==0
    pathlib.Path(str(f)+'.part').rename(f)
   else:b=f.read_bytes();assert b.startswith(b'SIMPLE  =') and len(b)%2880==0
   digest=hashlib.sha256(b).hexdigest()
   if expected is not None and digest!=expected: raise ValueError("Pinned FITS SHA changed")
   return r['tic'],k,digest,len(b),u
  except Exception as e:
   print('UNRESOLVED',r['tic'],k,u,str(e),file=sys.stderr,flush=True)
 return r['tic'],k,'INVALID',0,'UNAVAILABLE'
# Ten-target batches permit persistent exact manifest/restart and bounded memory.
# A completed batch is never recomputed. No target replacement.
for start in range(int(sys.argv[1]) if len(sys.argv)>1 else 0,min(int(sys.argv[2]) if len(sys.argv)>2 else len(rows),len(rows)),12):
 batch=rows[start:start+12];d=out/f'{start:03d}';d.mkdir(exist_ok=True)
 lock=open(d/'batch.lock','a')
 fcntl.flock(lock,fcntl.LOCK_EX)
 if (d/'DONE').is_file():
  lock.close()
  continue
 print('BATCH',start,'BEGIN',time.time(),flush=True)
 with concurrent.futures.ThreadPoolExecutor(max_workers=int(os.environ.get('MAST_CONCURRENCY','4'))) as ex: results={(t,k):(h,n,u) for t,k,h,n,u in ex.map(fetch,[(r,k,d) for r in batch for k in 'AB'])}
 with (d/'products.tsv').open('w') as f:
  w=csv.writer(f,delimiter='\t',lineterminator='\n');w.writerow(header)
  for r in batch:
   a,b=[results[r['tic'],k] for k in 'AB'];w.writerow([r[x] for x in header[:5]]+[a[0],b[0],a[1],b[1],a[2],b[2]])
 with (d/'results.tsv').open('w') as stdout,(d/'unresolved.log').open('w') as stderr:
  rc=subprocess.run(['java','-Xmx650m','-cp',cp,'com.synthesis.engine.xilon.OrbitReplayKt',str(d/'products.tsv'),str(d),str(p/'bounds.tsv')],stdout=stdout,stderr=stderr).returncode
 if rc!=0:print('BATCH FAILURE',start,rc,flush=True);lock.close();break
 (d/'DONE').write_text('completed replay exit=0; check each target and all six grids before counting\n')
 print('BATCH',start,'END',time.time(),'rows',sum(1 for _ in (d/'results.tsv').open())-1,flush=True);lock.close()
