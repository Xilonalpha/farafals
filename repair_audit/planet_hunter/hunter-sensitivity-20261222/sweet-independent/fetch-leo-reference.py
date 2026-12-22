# GPL upstream downloaded only at replay time into disposable scratch.
from pathlib import Path
import urllib.request,json,hashlib,base64,sys
D=Path(sys.argv[1])
blobs={'leo-fits.py':'6c23835444f6b3ecb3eadc5ac50b435f24fb0387','leo-models.py':'db85c62668f3536d6718934eeacb2572db376b74','leo-utils.py':'2d15e023c344e236887a975fa464ea4daaf93e2f'}
for name,sha in blobs.items():
 req=urllib.request.Request('https://api.github.com/repos/mkunimoto/LEO-vetter/git/blobs/'+sha,headers={'Accept':'application/vnd.github+json','User-Agent':'SINTESYS-independent-science-replay'})
 with urllib.request.urlopen(req,timeout=60) as f:j=json.load(f)
 raw=base64.b64decode(j['content'])
 assert hashlib.sha1(f'blob {len(raw)}\0'.encode()+raw).hexdigest()==sha
 (D/name).write_bytes(raw)
