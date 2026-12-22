import csv,json,pathlib,sys,math,hashlib
p=pathlib.Path(sys.argv[1]); roster=list(csv.DictReader((p/'roster.tsv').open(),delimiter='\t'))
rows={str(r['tic']):r for r in roster}; traces={}; errors={}
for batch in sorted((p/'batches').glob('*')):
 if not (batch/'DONE').is_file(): continue
 for r in csv.DictReader((batch/'results.tsv').open(),delimiter='\t'):
  assert r['tic'] in rows
  key=(r['tic'],r['variant'],r['band'])
  assert key not in traces,key
  traces[key]=r
 for line in (batch/'unresolved.log').read_text().splitlines():
  if line.startswith('UNRESOLVED'):
   k=line.split('\t',3)[1];errors[k]=line
variants=['ORIGINAL','NASA_ORBIT_SWAPPED'];bands=['STANDARD','SHORT','ULTRA']
res=[]
for split in ['CALIBRATION','VALIDATION','ALL']:
 cohort=[r for r in roster if split=='ALL' or r['split']==split]
 for variant in variants:
  completed=0;alarms=0;cadences=0;grids=0;points=0;scores=[];empty=[]
  for t in cohort:
   obs=[traces.get((t['tic'],variant,b)) for b in bands]
   if any(x is None or x['status']!='OK' for x in obs):
    empty.append(t['tic']);continue
   completed+=1;grids+=3
   cadences+=int(obs[0]['nA'])+int(obs[0]['nB'])
   points+=sum(int(x['gridPoints']) for x in obs)
   hit=any(all(x[k]=='true' for k in ['Aqualified','Aveto','Bveto','Bpass']) for x in obs)
   alarms+=hit;scores.append(max(float(x['SDE']) for x in obs))
  res.append(dict(split=split,variant=variant,planned=len(cohort),complete=completed,incomplete=len(empty),
     numerical_pass_targets=alarms,empirical_rate=alarms/completed if completed else None,native_cadence_count=cadences,
     grids=grids,trial_points=points,maximum_sde=max(scores,default=None),incomplete_tic=empty,
     independent_true_null_n=0,local_FAP=None,scope='FIRST_PASS_3_GRID_SURROGATE_NOT_FULL_AUTONOMOUS_WORKER'))
print(json.dumps(dict(summary=res,unresolved_errors=errors),indent=2))
