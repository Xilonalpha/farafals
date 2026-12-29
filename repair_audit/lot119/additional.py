from follow import *
seen={int(n.split('-')[2]) for r in json.load(open('manifest.json')) for n in r['files']}
with cf.ThreadPoolExecutor(4) as pool:
 ms=list(pool.map(manifest,list(range(55,61))+list(range(70,74))+list(range(83,87))+list(range(97,100))))
 for m in ms:
  if 'files' in m:m['files']=[n for n in m['files'] if int(n.split('-')[2]) not in seen]
 Path('additional.json').write_text(json.dumps(ms,indent=1))
 names=[n for m in ms for n in m.get('files',[])]
 print(len(names),flush=True)
 with open('additional.jsonl','w') as out:
  for row in pool.map(run,names):print(json.dumps(row),file=out,flush=True)
