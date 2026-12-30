import ast,zipfile,hashlib,json,pathlib,struct,collections
P=pathlib.Path(__file__).parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest()
pins=ast.literal_eval(next(x.value for x in ast.parse((R/'terminal-history-binding/verify.py').read_text()).body if isinstance(x,ast.Assign)and any(isinstance(t,ast.Name)and t.id=='ARCHIVES' for t in x.targets)))
seen=set();cases={};occ=0
for a,h in pins.items():
 assert H((R/a).read_bytes())==h
 with zipfile.ZipFile(R/a)as z:
  for f in z.namelist():
   if not f.endswith('terminal-receipt.json'):continue
   b=z.read(f);hh=H(b)
   if hh in seen:continue
   seen.add(hh);o=json.loads(b);t=o['analysisLaneTrace']
   for l in t['lanes']:
    if l['lane']!='COHERENT_A_ONLY_NOMINATION' or l['status']!='REVIEW_RECEIPTS_RETAINED':continue
    occ+=1;assert l['pass']==1
    sha=l['detail']['receipts'][0]['sha256'];n=next(n for n in z.namelist()if n.endswith(sha+'.json'));body=z.read(n);assert H(body)==sha;v=json.loads(body);d=v['diagnostic']
    sr=next(x for x in t['lanes'] if x['pass']==1 and x['lane']=='STANDARD')['detail']
    prefix=f.split('terminal-receipt.json')[0];bins=[x for x in z.namelist() if x.startswith(prefix) and 'coherent-original-grid-v1/' in x and x.endswith('.bin')]
    assert len(bins)==1,(a,bins)
    grid=z.read(bins[0]);assert H(grid)==pathlib.Path(bins[0]).stem
    tic=o['tic'];di=[15363900,259377017].index(tic)
    q={k:d[k] for k in ('seedPeriodDays','seedDurationHours','status','trialPeriods','rawMaximumConditionalWhiteGain','evaluatedFiniteInformationTemplates','nonrepresentableInformationTemplates','periodDays','epochBtjd','durationHours','depthPpm','conditionalWhiteImprovementNotSde')}
    value=dict(dataset=di,minimum=sr['minimumDays'],maximum=sr['maximumDays'],diagnostic=q,grid_sha256=H(grid),grid=grid.hex())
    old=cases.setdefault(di,value);assert old==value
assert occ==5 and len(cases)==2
payload=bytearray(struct.pack('>i',2));out=[]
for k,v in sorted(cases.items()):
 d=v['diagnostic'];payload.extend(struct.pack('>i4d',k,d['seedPeriodDays'],v['minimum'],v['maximum'],d['seedDurationHours']/24));out.append(v)
(P/'CLOCKS.bin').write_bytes(payload);(P/'LOCAL_EXPECTED.json').write_text(json.dumps({'occurrences':occ,'cases':out,'clock_sha256':H(payload)},indent=2,sort_keys=True)+'\n')
print(occ,len(cases))
