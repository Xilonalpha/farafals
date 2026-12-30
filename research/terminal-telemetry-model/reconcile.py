import json,struct,pathlib,hashlib,numpy as np
P=pathlib.Path(__file__).parent;H=lambda b:hashlib.sha256(b).hexdigest()
r=json.loads((P/'RESULT.partial.json').read_bytes());a=(P/'REFERENCE.bin').read_bytes();b=(P/'KOTLIN.bin').read_bytes();assert H(a)==r['reference_sha256'];pa=pb=4;assert struct.unpack_from('>i',a)==struct.unpack_from('>i',b)==(12,)
errs=[];lls=[];cnt=0
for i in range(12):
 ia,n,l=struct.unpack_from('>iid',a,pa);ib,m,k=struct.unpack_from('>iid',b,pb);pa+=16;pb+=16;assert ia==ib==i and n==m
 x=np.frombuffer(a,'>f8',offset=pa,count=n);y=np.frombuffer(b,'>f8',offset=pb,count=n);pa+=n*8;pb+=n*8;d=float(np.max(abs(x-y)));errs.append(d);lls.append(abs(l-k));cnt+=n
assert pa==len(a) and pb==len(b) and max(errs)<1e-8 and max(lls)<1e-6
r.update(Kotlin_sha256=H(b),Kotlin_coordinate_count=cnt,Kotlin_max_abs_coordinate_error=max(errs),Kotlin_max_abs_loglik_error=max(lls),Kotlin_check_rows=12)
print(json.dumps(r,indent=2,sort_keys=True))
