import json,csv,math,pathlib,glob,hashlib,datetime
root=pathlib.Path(__file__).parent
out=root/'evidence';out.mkdir(exist_ok=True)
local={238870367:(2.1217949569830648,2038.1410464241105,2.188101049388785),294092966:(0.9017983266662178,1438.3598176871633,2.113589828123948),290032774:(0.5778613175332286,1683.8850546470605,1.3543624629685045)}
def sha(f):return hashlib.sha256(f.read_bytes()).hexdigest()
def bounds(f):
 h=f.open('rb').read(57600);d={}
 for i in range(0,len(h),80):
  x=h[i:i+80];key=x[:8].strip()
  if key in (b'TSTART',b'TSTOP'):d[key]=float(x[10:30].strip())
 return d[b'TSTART'],d[b'TSTOP']
def compare(l,a,start,end):
 long,short=sorted([l,a],reverse=True);p,t,d=long;q,u,e=short
 r=min((1,2,3),key=lambda k:abs(p/q-k));err=abs(p-r*q)/p
 first,last=math.ceil((start-t)/p),math.floor((end-t)/p)
 tol=min(q*.1,max(2/1440,(d+e)/48));drift=abs(p-r*q)*((end-start)/p+1)
 ini=(t-u)+first*p;res=ini-round(ini/q)*q
 mx=max(abs(res),abs(res+(last-first)*(p-r*q)))
 return dict(ratio=r,relativePeriodError=err,maxPhaseResidualMinutes=mx*1440,toleranceMinutes=tol*1440,conservativeRateDriftMinutes=drift*1440,predictedLongEvents=last-first+1,geometryMatch=(err<=.01 and last>=first and mx<=tol and drift<=2*tol))
reports=[]
for tic,l in local.items():
 files=sorted(pathlib.Path(f) for f in glob.glob(f'/tmp/sint-orbit-study/batches/*/*0000000{tic}*fits'))
 assert len(files)==2
 start=bounds(files[0])[0];end=bounds(files[1])[1]
 tcelist=json.loads((root/f'{tic}-tce').read_text())['TCE'];rows=[];ebrows=[]
 for fn in sorted(root.glob(f'{tic}-*-TCE_*')):
  obj=json.loads(fn.read_text());h=obj['DV Data Header'];event=fn.name.split('-',1)[1].replace('-TCE_',':TCE_')
  assert (int(h['TICID'])==tic and h['SECTORS']+':'+h['EXTNAME']==event and str(h['SIMDATA'])=='0' and h['TIMESYS']=='TDB' and h['TIMEUNIT']=='d' and h['TIMEREF']=='SOLARSYSTEM' and float(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==0)
  a=tuple(float(h[k]) for k in ['TPERIOD','TEPOCH','TDUR'])
  rows.append(dict(event=event,periodDays=a[0],epochBtjd=a[1],durationHours=a[2],depthPpm=h.get('TDEPTH'),hash=sha(fn),**compare(l,a,start,end)))
 with (root/'eb').open() as f:
  for x in csv.DictReader(f):
   if x['tess_id']==str(tic):
    p=float(x['period']); t=float(x['bjd0']); delta=(l[1]-t)-round((l[1]-t)/p)*p
    ebrows.append(dict(row=x,relativePeriodError=abs(l[0]-p)/p,phaseResidualMinutes=delta*1440))
 reports.append(dict(tic=tic,localPeriod=l[0],localEpoch=l[1],localDurationHours=l[2],FITS=[dict(name=f.name,sha256=sha(f),bounds=bounds(f)) for f in files],tceListCount=len(tcelist),tceHeadersRetrieved=len(rows),tceRows=rows,ebRows=ebrows))
(out/'matching.json').write_text(json.dumps(reports,indent=2)+'\n')
for r in reports:
 print(r['tic'], 'TCE list',r['tceListCount'],'retrieved',r['tceHeadersRetrieved'],'EB rows',len(r['ebRows']))
 for e in r['tceRows']:
  if e['geometryMatch'] and int(e['event'].split('-')[1][1:5]) in [27,28,5,6,14,15]:print(e)
 for e in r['ebRows']: print('EB',e['row']['period'],e['row']['bjd0'],e['phaseResidualMinutes'],e['relativePeriodError'])
