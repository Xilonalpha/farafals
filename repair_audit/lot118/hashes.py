from survey import *
def verify(r):
 f=root/r['file']
 get('https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+f.name,f)
 assert sha(f.read_bytes())==r['sha']
 return f.name
rows=list(map(json.loads,open('survey.jsonl')))
with cf.ThreadPoolExecutor(5) as pool:
 print(len(set(pool.map(verify,rows))), 'FITS checksums matched')
