import csv,hashlib,pathlib,subprocess,sys,concurrent.futures
side=sys.argv[1]
def fetch(r):
 name=r['file'+side]; t=pathlib.Path('fits')/name
 s=r['sector'+side].zfill(4);tic=r['tic'].zfill(16)
 u='https://stpubdata.s3.amazonaws.com/tess/public/tid/s'+s+'/'+('/'.join(tic[i:i+4] for i in range(0,16,4)))+'/'+name
 subprocess.run(['curl','-fsS','--proto','=https','--retry','2','--max-time','35',u,'-o',str(t)],check=True)
 assert hashlib.sha256(t.read_bytes()).hexdigest()==r['sha'+side]
 return name,r['sha'+side]
with concurrent.futures.ThreadPoolExecutor(5) as pool:
 for row in pool.map(fetch,csv.DictReader(open('panel.tsv'),delimiter='\t')):print(*row,flush=True)
