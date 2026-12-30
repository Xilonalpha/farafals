"""Reconstruct every signed coherent template on original A using grouped weighted sums."""
import json,struct,hashlib,pathlib,numpy as np,math
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
raw=(R/'terminal-pooled-gls-reconstruction/LOCAL_INPUT.bin').read_bytes();assert H(raw)=='86e2c357d810358196e59bb619792246dafbdb582d91bce73817fcc4889c6ceb'
pos=4;data={}
for _ in range(2):
 di,=struct.unpack_from('>i',raw,pos);pos+=4
 for j in range(2):
  side,n=struct.unpack_from('>ci',raw,pos);pos+=5;data[di,side.decode()]=np.frombuffer(raw,'>f8',count=3*n,offset=pos).reshape(n,3).astype(float).T;pos+=3*n*8
r=json.loads((P/'LOCAL_EXPECTED.json').read_text());lines=[x.split('\t')for x in (P/'KOTLIN.tsv').read_text().splitlines()];out=[];total=0
for c in r['cases']:
 i=c['dataset'];t,y,err=data[i,'A'];d=c['diagnostic'];old=bytes.fromhex(c['grid']);assert H(old)==c['grid_sha256']
 magic,n,k,origin,f0,df=struct.unpack_from('>4siiddd',old);assert magic==b'COH1' and k==1
 dur,=struct.unpack_from('>d',old,36);grid=list(struct.iter_unpack('>dqq',old[44:]))
 summary=next(q for q in lines if q[:2]==['SUMMARY',str(i)]);assert summary[2]==d['status'] and int(summary[3])==d['trialPeriods']==n
 expect=[d[x]for x in ('rawMaximumConditionalWhiteGain','evaluatedFiniteInformationTemplates','nonrepresentableInformationTemplates','periodDays','epochBtjd','durationHours','depthPpm','conditionalWhiteImprovementNotSde')]
 assert [float(x)for x in summary[4:12]]==expect
 trace=pathlib.Path('/tmp/coherent-template-'+str(i)+'.bin').read_bytes();assert H(trace)==summary[17] and len(trace)==n*512*37
 rec=list(struct.iter_unpack('>iiiBddd',trace));assert len(rec)==int(summary[12])
 count=0;positive=0;errors=[];mid=(t[0]+t[-1])/2;split=np.searchsorted(t,mid)
 # each half has its own numerical flux origin; weights as original double operations
 for fidx in range(n):
  f=f0+fidx*df;length=math.floor(dur*f*512+.5);js=np.arange(512)
  info=np.zeros(512);rhs=np.zeros(512);valid=np.ones(512,dtype=bool)
  for sl in (slice(0,split),slice(split,len(t))):
   tt=t[sl];yy=y[sl]-y[sl][0];w=(1/err[sl])/err[sl]
   cycle=(tt-origin)*f;bins=((cycle-np.floor(cycle))*512).astype(int).clip(0,511)
   bw=np.zeros(512);bf=np.zeros(512);np.add.at(bw,bins,w);np.add.at(bf,bins,w*yy)
   W=np.r_[0,np.cumsum(np.tile(bw,2))];Y=np.r_[0,np.cumsum(np.tile(bf,2))]
   iw=W[js+length]-W[js];ws=W[512];ys=Y[512];valid&=(iw>0)&(iw<ws)
   info+=iw*((ws-iw)/ws);rhs+=(iw/ws)*ys-(Y[js+length]-Y[js])
  valid&=(info>0);signed=np.zeros(512);signed[valid]=rhs[valid]/np.sqrt(info[valid])
  gg=next(q for q in lines if q[:3]==['GRID',str(i),str(fidx)])
  assert tuple(map(float,gg[3:7]))==(origin,f0,df,dur)
  assert (float(gg[7]),int(gg[8]),int(gg[9]))==grid[fidx]
  assert int(valid.sum())==grid[fidx][1] and grid[fidx][2]==0
  maximum=float(np.max(np.maximum(signed,0)**2));assert abs(maximum-grid[fidx][0])<1e-8*max(1,maximum)
  for j in range(512):
   ri,ll,jj,status,inf,rh,sg=rec[fidx*512+j];assert (ri,ll,jj)==(fidx,length,j)
   assert status==int(valid[j]);count+=status
   if status:
    errors.append(abs(sg-signed[j]));assert abs(inf-info[j])<1e-10*max(1,abs(inf));assert abs(rh-rhs[j])<1e-10*max(1,abs(rh));positive+=sg>0
 assert count==int(summary[14]) and positive==int(summary[16]) and int(summary[13])==len(rec)-count
 assert max(errors)<1e-7
 scores=[x[6]for x in rec if x[3]==1];assert min(scores)==float(summary[18])and max(scores)==float(summary[19])
 out.append({'dataset':i,'frequencies':n,'visited_templates':len(rec),'finite_templates':count,'positive_templates':positive,'ordered_trace_sha256':H(trace),'archived_grid_sha256':c['grid_sha256'],'max_independent_signed_error':max(errors),'min_signed':min(scores),'max_signed':max(scores)})
 total+=len(rec)
print(json.dumps({'scope':'A_ONLY_FULL_COHERENT_SIGNED_TEMPLATE_CUSTODY_NOT_CALIBRATION','archived_occurrences':5,'cases':out,'visited_templates':total,'old_nomination_unchanged':True,'FAP':None,'calibrationEligible':False},indent=2,sort_keys=True))
