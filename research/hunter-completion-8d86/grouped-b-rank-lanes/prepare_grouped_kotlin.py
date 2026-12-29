"""Prepare verified grouped B rows and sealed A clocks for independent Kotlin parity."""
from pathlib import Path
import sys,hashlib,struct
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();src=p/'audit_grouped_b_covariance.py';assert H(src.read_bytes())=='f5ef24ca58875f3e3f0d0629941de093166185320b29c9a89c03e1556c24c4cd';s=src.read_text();exec(s[:s.index('\ndef avg_profile')]);buf=bytearray(b'GBK1');buf+=struct.pack('>i',len(pdata))
for pn,(c,y,e,groups) in pdata.items():
 buf+=struct.pack('>ii',pn,len(c))
 for ci,yi,ei,g in zip(c,y,e,groups,strict=True):buf+=struct.pack('>dddi',ci,yi,ei,len(g))+g.astype('>f8').tobytes()
buf+=struct.pack('>i',len(plan['ranks']))
for q in plan['ranks']:buf+=struct.pack('>iiiddd',q['pass'],0 if q['lane']=='NATIVE' else 1,q['rank'],q['periodDays'],q['epochBtjd'],q['durationHours'])
out=p/'GROUPED_KOTLIN_INPUT.bin';out.write_bytes(buf);print(len(buf),H(buf))
