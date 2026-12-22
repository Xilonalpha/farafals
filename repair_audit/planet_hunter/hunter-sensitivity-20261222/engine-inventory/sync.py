import json,pathlib,hashlib,subprocess,concurrent.futures,shutil
base=pathlib.Path('/tmp/sint-engine-inventory'); repo=pathlib.Path('/workspace/scratch/a1e1e1b875ba/repo'); commit='19c053834f363ba76e9f25e46f530fc3adff3dc4';tree=json.loads((base/'tree.json').read_text())['tree'];
entries=[x for x in tree if x['type']=='blob' and x['path'].startswith('app/src/') and pathlib.Path(x['path']).suffix in {'.kt','.java','.c','.cpp','.h','.hpp'}]; print('source blobs',len(entries),flush=True)
def gitsha(b):return hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()
def get(x):
 p=x['path'];f=repo/p;out=base/'snapshot'/p;out.parent.mkdir(parents=True,exist_ok=True);b=f.read_bytes() if f.exists() else b''
 if gitsha(b)!=x['sha']:
  subprocess.run(['curl','-fLsS','--proto','=https','--max-time','35',f'https://raw.githubusercontent.com/Xilonalpha/farafals/{commit}/{p}','-o',str(out)],check=True); b=out.read_bytes();mode='REMOTE_FETCH'
 else:out.write_bytes(b);mode='LOCAL_MATCH'
 assert gitsha(b)==x['sha'],p
 return {'path':p,'blob':x['sha'],'sha256':hashlib.sha256(b).hexdigest(),'bytes':len(b),'verified':mode}
with concurrent.futures.ThreadPoolExecutor(12) as ex: result=list(ex.map(get,entries))
(base/'source-manifest.json').write_text(json.dumps(result,indent=2)+'\n');print({k:sum(r['verified']==k for r in result)for k in ['LOCAL_MATCH','REMOTE_FETCH']})
