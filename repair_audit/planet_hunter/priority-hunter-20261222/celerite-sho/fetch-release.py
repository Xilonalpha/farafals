"Fetch exact pinned artifacts without building PEP 517 metadata."
import json, os, urllib.request, ssl, hashlib,pathlib
out=pathlib.Path(os.environ['BUILD_DIR'])
proxy=os.getenv('PIP_PROXY')
handlers=[urllib.request.HTTPSHandler(context=ssl.create_default_context(cafile=os.getenv('PIP_CERT')))]
if proxy:handlers.append(urllib.request.ProxyHandler({'https':proxy}))
opener=urllib.request.build_opener(*handlers)
pins={'celerite2-0.3.2.tar.gz':'91a90900037ab6e179f653a12d8d0c49fef1d0e9292b0dd5d0aa40ba00018415','celerite2-0.3.2-cp312-cp312-manylinux_2_17_x86_64.manylinux2014_x86_64.whl':'9bf284866ea1a5e94c27bc66cb526086ae8f4cb6e6f0a7747e289e5872ddb269'}
for name,digest in pins.items():
 p=out/name
 if p.is_file() and hashlib.sha256(p.read_bytes()).hexdigest()==digest:continue
 d=json.load(opener.open('https://pypi.org/pypi/celerite2/0.3.2/json',timeout=40))
 a=next(x for x in d['urls'] if x['filename']==name)
 assert a['digests']['sha256']==digest
 body=opener.open(a['url'],timeout=60).read()
 assert hashlib.sha256(body).hexdigest()==digest
 p.write_bytes(body)
 print(name,digest)
