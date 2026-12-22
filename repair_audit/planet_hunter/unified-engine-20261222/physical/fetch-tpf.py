import csv, subprocess, concurrent.futures, pathlib, hashlib
directory=pathlib.Path('tpf');directory.mkdir(exist_ok=True)
def run(r):
 name=r['filename'];dst=directory/name
 url='https://mast.stsci.edu/api/v0.1/Download/file?uri=mast:TESS/product/'+name
 p=subprocess.run(['curl','-fLsS','--retry','2','--max-time','120',url,'-o',str(dst)],capture_output=True,text=True)
 if p.returncode:return [name,'UNAVAILABLE',str(p.returncode),p.stderr.strip().replace('\n',' ')]
 return [name,'DOWNLOADED',str(dst.stat().st_size),hashlib.file_digest(dst.open('rb'),'sha256').hexdigest()]
rows=list(csv.DictReader(open('frozen-tpf.tsv'),delimiter='\t'))
with concurrent.futures.ThreadPoolExecutor(4) as ex,open('tpf-receipts.tsv','w') as f:
 w=csv.writer(f,delimiter='\t');w.writerow(['filename','status','bytes_or_exit','sha256_or_error'])
 for result in ex.map(run,rows):w.writerow(result);f.flush();print(result[:3],flush=True)
