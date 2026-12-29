import http.server, threading, pathlib, sys, subprocess, hashlib, tempfile, time
source=pathlib.Path(sys.argv[1]); payload=source.read_bytes(); requests=[]; release=threading.Event()
class Handler(http.server.BaseHTTPRequestHandler):
 def do_GET(self):
  requests.append(self.headers.get("Range"))
  self.send_response(200);self.send_header("Content-Length",str(len(payload)));self.send_header("ETag",'"frozen-provider"');self.end_headers()
  if len(requests)==1:
   self.wfile.write(payload[:1024*1024]); self.wfile.flush(); release.wait(25); return
  self.wfile.write(payload)
 def log_message(self,*args): pass
server=http.server.ThreadingHTTPServer(("127.0.0.1",0),Handler)
threading.Thread(target=server.serve_forever,daemon=True).start()
try:
 with tempfile.TemporaryDirectory() as d:
  command=['java','-Xmx64m','-cp',sys.argv[2],'com.synthesis.service.worker.AbruptKt',d,'http://127.0.0.1:'+str(server.server_port)+'/fits']
  child=subprocess.Popen(command,stdout=subprocess.PIPE,text=True)
  for line in child.stdout:
   if line.startswith("BYTES=") and int(line.split("=")[1])>=512*1024:break
  child.kill(); assert child.wait()==-9
  prefix=list(pathlib.Path(d).glob("part-*"));assert len(prefix)==1
  assert prefix[0].stat().st_size>=512*1024 and not list(pathlib.Path(d).glob("meta-*"))
  result=subprocess.run(command,capture_output=True,text=True,timeout=35,check=True)
  digest=hashlib.sha256(payload).hexdigest()
  assert f"FINAL={len(payload)} {digest}" in result.stdout and requests==[None,None]
  assert not list(pathlib.Path(d).iterdir())
  print(f"SIGKILL preserved no binding; fresh restart, no Range, exact {len(payload)} {digest}")
finally:
 release.set(); server.shutdown()
