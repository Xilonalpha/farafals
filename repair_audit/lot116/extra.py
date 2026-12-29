from followup import *
r=next(x for x in map(json.loads,open('results.jsonl')) if x['tic']==260352702)
def extra(i):
 _,txt=manifest2(i)
 m=re.search(r'tess\d+-s\d+-0000000260352702-\d+-s_lc.fits',txt)
 if not m:return
 n=m[0];file=root/n
 if not file.exists():file.write_bytes(fetch('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+n))
 t,y,e=b.read(file,r['tic'],i)
 a=[b.evaluate(t,y,e,r['trial_days'],r['epoch']+r['trial_days']*shift,r['half'],r['depth']) for shift in [0,.25,.5,.75]]
 return dict(file=n,sha256=sha(file.read_bytes()),windows=a)
with cf.ThreadPoolExecutor(4) as pool:Path('extra.json').write_text(json.dumps(list(pool.map(extra,[1,2,4,29,30,31])),default=int))
