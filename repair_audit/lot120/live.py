from build import *
import struct
def check(i):
 name=sorted(sector(i)[1])[100]
 tic=name.split('-')[2]
 assert name in gzip.open(dest/(tic[-2:]+'.gz'),'rt').read().splitlines()
 url='https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F'+name
 data=subprocess.check_output(['curl','-fsSL','--max-time','40','--retry','1',url])
 def header(off):
  d={}
  for k in range(off,len(data),80):
   card=data[k:k+80].decode('ascii')
   if card[:8].strip()=='END':return d,(k//2880+1)*2880
   if card[8:10]=='= ':d[card[:8].strip()]=card[10:].split('/')[0].strip().strip("'").strip()
 h,a=header(0);t,b=header(a)
 assert int(h['TICID'])==int(tic) and int(h['SECTOR'])==i and h['SIMDATA']=='F'
 assert 'QUALITY' in t.values() and 'PDCSAP_FLUX' in t.values()
 end=b+((int(t['NAXIS1'])*int(t['NAXIS2'])+2879)//2880)*2880
 assert end<=len(data)<=18*1024**2
 for block in (data[:a],data[a:end]):assert sum(x for x, in struct.iter_unpack('>I',block))%4294967295==0
 return dict(file=name,bytes=len(data),rows=int(t['NAXIS2']),sha=hashlib.sha256(data).hexdigest())
with cf.ThreadPoolExecutor(5) as pool:
 results=list(pool.map(check,range(10,101,10)))
 Path('live.json').write_text(json.dumps(results,indent=2))
 print(len(results),sum(r['rows'] for r in results))
