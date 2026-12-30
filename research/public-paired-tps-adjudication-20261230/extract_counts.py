from pathlib import Path
import re,hashlib,json,subprocess
P=Path(__file__).parent.resolve()
out={}
for f in P.glob('DRN-S*.pdf'):
 s=int(f.stem.split('S')[-1])
 t=re.sub(r'\s+',' ',subprocess.check_output(['pdftotext','-layout',str(f),'-']).decode())
 a=re.search(r'In Sector\s+'+str(s)+r', the two-minute light curves of ([\d,]+) targets were subjected to the transit search',t)
 b=re.search(r'A total of ([\d,]+) TCEs were ultimately identified in the SPOC pipeline on ([\d,]+) unique target stars',t)
 assert a and b,s
 nums=[int(i.replace(',','')) for i in [a.group(1),b.group(1),b.group(2)]]
 out[str(s)]={'searched':nums[0],'events':nums[1],'hosts_with_TCE':nums[2],'pdf_sha256':hashlib.sha256(f.read_bytes()).hexdigest()}
assert len(out)==7
print(json.dumps(out,sort_keys=True,indent=2))
