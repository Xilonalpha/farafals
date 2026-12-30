import ast,hashlib,json,pathlib,struct,zipfile,math,numpy as np
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins={'audit_sap_depth.py':'0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505','terminal-transit-coverage-reconstruction/LOCAL_INPUT.bin':'0c65b61b73d39e008a469f294e54db354b20ccc16753491ba53f6ae6d83f713d','terminal-joint-catalog-condition/KNOWN.tsv':'d3a77634d06ebe66ec3078c63a43f333188bc1ecc90101033c612ef5197332b1'}
def read(f):
 b=(R/f).read_bytes();assert H(b)==pins[f];return b
fns=[n for n in ast.parse(read('audit_sap_depth.py')).body if isinstance(n,ast.FunctionDef)and n.name=='hdus'];exec(compile(ast.Module(body=fns,type_ignores=[]),'exact_fits_reader','exec'),globals())
raw=read('terminal-transit-coverage-reconstruction/LOCAL_INPUT.bin');pos=4;clocks={}
for i in range(8):
 c,s,p,e,h,n=struct.unpack_from('>ic3di',raw,pos);pos+=33+n*8
 if s==b'A':clocks[c]=(p,e,h)
assert pos==len(raw)
groups=[[clocks[0]],[clocks[1],clocks[2]],[clocks[3]]]
for l in read('terminal-joint-catalog-condition/KNOWN.tsv').decode().splitlines():
 g,i,p,t,d=l.split();groups[1 if g in ('2','3')else 2].append((float(p),float(t),float(d)))
sources=[(15363900,'terminal-white-information/public-terminal-15363900-52339825259.zip','actual-app-success.zip','terminal-output/custody/'),(231717326,'public-terminal-231717326-52347294161.zip','exact-app-cumulative-replay/new.zip','terminal-output/231717326/custody/'),(259377017,'public-terminal-259377017-52355857752.zip','exact-app-cumulative-replay/new.zip','terminal-output/259377017/custody/')]
data=[];rows=[]
for i,(tic,name,path,prefix) in enumerate(sources):
 with zipfile.ZipFile(R/path)as z,zipfile.ZipFile(R/name)as orig:
  terminal=z.read(prefix+'terminal-receipt.json');r=json.loads(terminal);manifest=json.loads(z.read(prefix+'manifest.json'));assert H(terminal)==manifest['terminalReceiptSha256']
  for side in 'AB':
   prod=next(x for x in r['verifiedProducts']if x['lane']=='FITS_'+side);b=orig.read('terminal-output/custody/fits/'+prod['sha256']+'.fits');assert H(b)==prod['sha256']
   hh=list(hdus(b));h=hh[1][0];assert hh[0][0]['TICID']==h['TICID']==str(tic)and h['TIMESYS']=='TDB'and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0 and abs(float(h['TIMEDEL'])*86400-120)<.5
   dt=np.dtype([(h['TTYPE'+str(j)],{'D':'>f8','E':'>f4','J':'>i4'}[h['TFORM'+str(j)]])for j in range(1,int(h['TFIELDS'])+1)]);assert dt.itemsize==int(h['NAXIS1'])
   a=np.frombuffer(hh[1][1],dtype=dt,count=int(h['NAXIS2']));t,y,e,pc1,pc2,bg=(a[k].astype(float)for k in ('TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','POS_CORR1','POS_CORR2','SAP_BKG'));ok=(a['QUALITY']==0)&np.isfinite(t)&np.isfinite(y)&np.isfinite(e)&(e>0);assert int(ok.sum())==prod['rawCadences'];before=int(ok.sum());ok&=np.isfinite(pc1)&np.isfinite(pc2)&np.isfinite(bg);complete=int(ok.sum())
   for p,ep,du in groups[i]:ok&=abs((t-ep)-np.rint((t-ep)/p)*p)>(du/24+120/86400)/2
   if side=='A':scale=float(np.median(y[ok]));assert scale>0
   arr=np.column_stack([t[ok],y[ok]/scale,e[ok]/scale,pc1[ok],pc2[ok],bg[ok]]);assert np.all(np.diff(arr[:,0])>0)
   rows.append(dict(group=i,side=side,sector=prod['sector'],fits_sha256=H(b),rows=len(arr),original_admitted=before,telemetry_missing=before-complete,masked=complete-len(arr),A_scale=scale,clocks=groups[i]))
   data.append(arr)
buf=bytearray(struct.pack('>i',len(data)))
for a in data:buf+=struct.pack('>i',len(a))+a.astype('>f8').tobytes()
(P/'INPUT.bin').write_bytes(buf);(P/'RECEIPT.json').write_text(json.dumps(dict(pins=pins,input_sha256=H(buf),rows=rows),indent=2,sort_keys=True)+'\n')
