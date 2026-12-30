import json,pathlib,struct,hashlib
P=pathlib.Path(__file__).parent
r=json.loads((P/'LOCAL_EXPECTED.json').read_text());raw=(P/'KOTLIN.tsv').read_bytes();rows=[x.decode().split('\t')for x in raw.splitlines()]
assert len(rows)==30
def val(s):
 if s=='null':return None
 return float(s)
def bits(s):return struct.unpack('>d',struct.pack('>q',int(s)))[0] if s is not None else None
def flag(s):assert s in ('true','false');return s=='true'
vkeys=['A_morphologyPass','B_morphologyPass','B_status','B_supported','B_covered','B_controls','B_controlCoverage']
mkeys=['oddDepthPpmBits','evenDepthPpmBits','oddEvenSigmaDiffBits','secondaryDepthPpmBits','secondarySnrBits']
counts={'exact_vote_fields':0,'exact_morphology_binary64s':0,'exact_morphology_vetoes':0,'exact_corroboration':0};results=[]
for c in r['cases']:
 i=c['clock_index'];e=c['expected'];x=[]
 for label in ('REFERENCE','WOTAN'):
  for side in ('ORIGINAL','ALTERNATE'):
   rec=next(z for z in rows if z[:4]==['VOTE',str(i),label,side])
   values=[flag(rec[4]),flag(rec[5]),rec[6],int(rec[7]),int(rec[8]),int(rec[9]),flag(rec[10])]
   old=e['original']if side=='ORIGINAL'else e['alternate']if label=='REFERENCE'else e['wotanAlternate']
   assert values==[old[k]for k in vkeys],(i,label,side,values,old)
   assert flag(rec[11])==(e['corroboratedReviewOnly']if label=='REFERENCE'else e['wotanAlternate']['corroboratedReviewOnly'])
   counts['exact_vote_fields']+=7;counts['exact_corroboration']+=1
   x.append({'trend':label,'side':side,**dict(zip(vkeys,values)),'corroboratedReviewOnly':flag(rec[11])})
  for j,old in enumerate(c['morphology'][label]):
   rec=next(z for z in rows if z[:4]==['MORPH',str(i),label,str(j)])
   got=[val(s)for s in rec[4:9]];expected=[bits(old[k])for k in mkeys]
   assert got==expected,(i,label,j,got,expected)
   assert flag(rec[9])==old['vetoPass']
   counts['exact_morphology_binary64s']+=5;counts['exact_morphology_vetoes']+=1
 results.append({'clock_index':i,'votes':x})
print(json.dumps({'scope':'ACTUAL_FIXED_A_CROSS_TREND_CUSTODY_NOT_CALIBRATION','occurrences':r['occurrences'],'cases':results,'counts':counts,'series':[dict(side=a,trend=b,rows=int(n),sha256=h) for _,a,b,n,h in (z for z in rows if z[0]=='SERIES')],'Kotlin_sha256':hashlib.sha256(raw).hexdigest(),'FAP':None,'calibrationEligible':False},indent=2,sort_keys=True))
