import ast,collections as C,hashlib,json,math,pathlib,struct,zipfile,bisect,numpy as np
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(P/'audit_raw_original.py').read_bytes();assert hashlib.sha1(b'blob '+str(len(raw)).encode()+b'\0'+raw).hexdigest()=='decddae0a7ff20b9560b91ea661d2688a21d9341'
fns=[n for n in ast.parse(raw).body if isinstance(n,ast.FunctionDef)]
exec(compile(ast.Module(body=fns,type_ignores=[]),'original_raw_fits_functions','exec'),globals())
def load():
 z=zipfile.ZipFile(P/'hunter-terminal-evidence.zip');assert H((P/'hunter-terminal-evidence.zip').read_bytes())=='7e3b29a022fcea8ffd58964f3a17166674d8dfe083b790712ec6e51b0a7155c6'
 out=[]
 for tic,aid,sha in [('231717326','18071918422','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),('259377017','18074932990','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')]:
  ap=P/f'artifact-{aid}.zip';assert H(ap.read_bytes())==sha
  pre=f'terminal-output/{tic}/custody/';tr=json.loads(z.read(pre+'terminal-receipt.json'));inputs={}
  with zipfile.ZipFile(ap)as orig:
   for product in tr['verifiedProducts']:
    b=orig.read('terminal-output/custody/fits/'+product['sha256']+'.fits');assert H(b)==product['sha256']
    ph,h,pts=read_a(b);assert ph['TICID']==tic and int(ph['SECTOR'])==product['sector'] and len(pts)==product['rawCadences']
    rows=flatten(pts,product['photometricProvenance']['samplingPolicy']=='NATIVE_TIMESTAMPS');assert len(rows)==product['retainedCadences'];inputs[(product['lane'],1)]=rows
  masks=[x['detail']['maskResearchEvidence']['maskSequence']for x in tr['analysisLaneTrace']['lanes']if 'maskResearchEvidence'in x.get('detail',{})]
  if masks:
   for lane in ('FITS_A','FITS_B'):inputs[lane,2]=mask_rows(inputs[lane,1],masks[0])
  for n in z.namelist():
   if n.startswith(pre+'native-rank-status-v2/') and n.endswith('.json'):
    b=z.read(n);assert H(b)==pathlib.Path(n).stem;r=json.loads(b);a=json.loads(r['aSealPayload'])['row']['geometry'];assert H(r['aSealPayload'].encode())==r['aSealSha256']
    k=[k for k,v in inputs.items() if k[0]=='FITS_A' and input_digest(v)[0]==r['preparedInputSha256']];assert len(k)==1,(tic,k)
    k=k[0];g=[g for g in tr['completedGrids'] if g['pass']==k[1] and g['band']=='STANDARD'];assert len(g)==1
    out.append((tr['campaign'],k[1],a,g[0],np.asarray(inputs[k]),np.asarray(inputs['FITS_B',k[1]])))
 assert len(out)==36
 return out
if __name__=='__main__':
 o=load();print(C.Counter((c,p,len(a),len(b)) for c,p,g,s,a,b in o))
