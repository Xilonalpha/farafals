import csv,json,sys,math,pathlib
p=pathlib.Path(sys.argv[1])
rows=list(csv.DictReader((p/'results.tsv').open(),delimiter='\t'))
roster=list(csv.DictReader((p/'roster.tsv').open(),delimiter='\t'))
expected={(r['tic'],v,b) for r in roster for v in ['ORIGINAL','LARGEST_GAP_REVERSED'] for b in ['STANDARD','SHORT','ULTRA']}
assert len(rows)==len(expected) and {(r['tic'],r['variant'],r['band']) for r in rows}==expected
assert all(r['status']=='OK' for r in rows)
report=[]
for rr in roster:
 for v in ['ORIGINAL','LARGEST_GAP_REVERSED']:
  g=[r for r in rows if r['tic']==rr['tic'] and r['variant']==v]
  assert all(math.isfinite(float(r['SDE'])) and math.isfinite(float(r['maxResidue'])) for r in g)
  peak=max(g,key=lambda r:float(r['SDE']))
  report.append(dict(tic=rr['tic'],variant=v,nA=int(peak['nA']),nB=int(peak['nB']),maxSDE=float(peak['SDE']),maxSdeBand=peak['band'],
      standardSDE=float(next(r['SDE'] for r in g if r['band']=='STANDARD')),
      summedGridPoints=sum(int(r['gridPoints']) for r in g),
      maxResidue=max(float(r['maxResidue']) for r in g),
      anyAqualified=any(r['Aqualified']=='true' for r in g),
      anyNumericalAdmission=any(all(r[k]=='true' for k in ['Aqualified','Aveto','Bveto','Bpass']) for r in g),
      lagA=float(peak['lagA']), lagB=float(peak['lagB'])))
print(json.dumps(dict(scope='engineering matched transform and frozen numerical grid family not full worker or null',completeGridCount=len(rows),totalGridPoints=sum(r['summedGridPoints'] for r in report),uniqueCadencesOriginal=sum(r['nA']+r['nB'] for r in report if r['variant']=='ORIGINAL'),independentAdjudicatedNulls=0,localFAP=None,results=report),indent=2))
