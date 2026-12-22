import csv, subprocess, hashlib, concurrent.futures, pathlib
root=pathlib.Path('/workspace/scratch/a1e1e1b875ba/repo/repair_audit/planet_hunter/independent-astropy-grid-20261222')
d=pathlib.Path('/tmp/sint-hunter-science/tps/fits');d.mkdir(exist_ok=True)
shared=pathlib.Path('/tmp/sint-hunter-science/fits')
jobs=[]
for c in ['fresh','weak','base','historical']:
    for r in csv.DictReader(open((root if c=='base' else root/c)/'manifest.tsv'),delimiter='\t'):
        for side in ['A','B']:
            name=r['file'+side];sha=r['sha'+side]
            if not name:continue
            jobs.append((c,r['tic'],r['sector'+side],name,sha))
def fetch(j):
    c,t,sector,name,sha=j
    for p in (shared/name,d/name):
        if p.exists() and hashlib.sha256(p.read_bytes()).hexdigest()==sha:return (c,t,name,'CACHE')
    t=t.zfill(16); path=f'/missions/tess/tid/s{int(sector):04d}/'+'/'.join(t[i:i+4] for i in range(0,16,4))+'/'+name
    tmp=d/(name+'.part'); dest=d/name
    for host in ['archive.stsci.edu','stdatu.stsci.edu']:
        try:
            subprocess.run(['curl','-fsSL','--proto','=https','--proto-redir','=https','--max-time','35','--retry','1','https://'+host+path,'-o',str(tmp)],check=True,stderr=subprocess.DEVNULL)
            if hashlib.sha256(tmp.read_bytes()).hexdigest()!=sha:continue
            tmp.replace(dest);return (c,t,name,host)
        except Exception:pass
    return (c,t,name,'FAILED')
with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
    for x in pool.map(fetch,jobs):print(*x,sep='\t',flush=True)
