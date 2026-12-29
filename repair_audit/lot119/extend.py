from follow import *
seen={int(n.split('-')[2]) for r in json.load(open('manifest.json')) for n in r['files']}
with cf.ThreadPoolExecutor(4) as pool:
 ms=list(pool.map(manifest,list(range(61,70))+list(range(87,97))))
 for m in ms:
  if 'files' in m:m['files']=[n for n in m['files'] if int(n.split('-')[2]) not in seen]
 Path('extended.json').write_text(json.dumps(ms,indent=1))
 names=[n for m in ms for n in m.get('files',[])]
 print(len(names),flush=True)
 with open('extended.jsonl','w') as out:
  for row in pool.map(run,names):print(json.dumps(row),file=out,flush=True)
