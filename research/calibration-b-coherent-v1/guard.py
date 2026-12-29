"""Finite resource guard for one Java subprocess group, no public child log."""
import os,pathlib,subprocess,time,signal,sys,resource,json
wall=float(sys.argv[1]);cpu=float(sys.argv[2]);limit=int(sys.argv[3])
log=pathlib.Path(sys.argv[4])
cmd=sys.argv[5:];assert 0<wall<=180 and 0<cpu<=120 and limit<=1536*1024*1024
ticks=os.sysconf("SC_CLK_TCK");page=os.sysconf("SC_PAGE_SIZE")
def preexec():
 resource.setrlimit(resource.RLIMIT_CPU,(int(cpu),int(cpu)+1))
def metrics(pgid):
 rss=0;total=0.
 for f in pathlib.Path('/proc').glob('[0-9]*/stat'):
  try:
   line=f.read_text();q=line[line.rindex(')')+2:].split()
   if int(q[2])!=pgid:continue
   total+=sum(int(q[i]) for i in (11,12,13,14))/ticks
   rss+=int((f.parent/'statm').read_text().split()[1])*page
  except (FileNotFoundError,ProcessLookupError,PermissionError,ValueError,IndexError):continue
 return rss,total
begin=time.monotonic(); maxrss=0;maxcpu=0.;abort=None
before=resource.getrusage(resource.RUSAGE_CHILDREN)
with log.open('wb') as stream:
 p=subprocess.Popen(cmd,stdout=stream,stderr=subprocess.STDOUT,start_new_session=True,preexec_fn=preexec)
 while p.poll() is None:
  rss,c=metrics(p.pid);maxrss=max(maxrss,rss);maxcpu=max(maxcpu,c)
  if time.monotonic()-begin>wall or maxcpu>cpu or maxrss>limit:
   abort="RESOURCE_CAP"
   try:os.killpg(p.pid,signal.SIGKILL)
   except ProcessLookupError:pass
   break
  time.sleep(.15)
 rc=p.wait()
after=resource.getrusage(resource.RUSAGE_CHILDREN)
actual_cpu=(after.ru_utime+after.ru_stime)-(before.ru_utime+before.ru_stime)
actual_wall=time.monotonic()-begin;maxrss=max(maxrss,after.ru_maxrss*1024)
# Never allow partial rows or budget exceedance to become success.
ok=rc==0 and abort is None and actual_wall<=wall and max(actual_cpu,maxcpu)<=cpu and maxrss<=limit
print(json.dumps(dict(process_complete=ok,wall_s=round(actual_wall,3),cpu_s=round(max(actual_cpu,maxcpu),3),peak_rss_bytes=maxrss,resource_cap_reached=not ok and (abort is not None or actual_wall>wall or max(actual_cpu,maxcpu)>cpu or maxrss>limit))))
sys.exit(0 if ok else 1)
