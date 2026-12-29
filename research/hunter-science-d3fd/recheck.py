"""Recompute the archived readbacks from a new copy. No network or protected inputs."""
from pathlib import Path
import subprocess,sys,os,json,math,hashlib
if not __debug__:raise RuntimeError('Assertions required')
src=Path(__file__).resolve().parent
repo=src.parents[1]
env=dict(os.environ,OPENBLAS_NUM_THREADS='1',OMP_NUM_THREADS='2',PYTHONNOUSERSITE='1')
def invoke(*args):
    return subprocess.run(list(map(str,args)),check=True,env=env,cwd=repo,stdout=subprocess.PIPE).stdout
def read(p):return json.loads(p.read_bytes())
def same(a,b):
    if type(a)==float and type(b)==float:
        assert math.isclose(a,b,abs_tol=1e-14,rel_tol=1e-11),(a,b)
    elif type(a)==dict:
        assert type(b)==dict and a.keys()==b.keys()
        for k in a:same(a[k],b[k])
    elif type(a)==list:
        assert type(b)==list
        for x,y in zip(a,b,strict=True):same(x,y)
    else:assert a==b and type(a)==type(b),(a,b)
def run(bundle,dest):
    archive=dest/'proof'
    final=archive/'final'
    print(invoke(sys.executable,src/'unpack.py',bundle,dest).decode().strip(),flush=True)
    invoke('g++','-std=c++17','-O3','-fopenmp','-ffp-contract=off','-fPIC','-shared',
           src.parent/'hunter-replay-741/fold.cpp','-o',dest/'fold.so')
    for line in (src/'public.txt').read_text().splitlines():
        _,_,sha,path,*_=line.split()
        assert hashlib.sha256((repo/path).read_bytes()).hexdigest()==sha
        assert hashlib.sha256((dest/path).read_bytes()).hexdigest()==sha
    checks=[
        ('audit_restart','RESTART_FIXED',dest,dest/'next',final/'restart'),
        ('audit_integrated','INTEGRATED',dest,final),
        ('catalog_audit','CATALOG',dest,archive),
        ('family','FAMILY',dest,final),
        ('verify','MULTI',dest,archive),
        ('audit_long','LONG',archive),
        ('losses','LOSSES',archive,dest/'next'),
        ('attenuation','ATTENUATION',archive),
        ('covariance','COVARIANCE'),
        ('image_test','IMAGES',archive),
        ('spatial','SPATIAL',archive),
        ('detector','DETECTOR'),
        ('scale_transfer','SCALE'),
        ('eligibility','ELIGIBILITY')]
    for script,expected,*args in checks:
        ref=read(src/(expected+'.json'))
        if expected=='SPATIAL':
            chunks=ref.pop('by_sector')
            ref['records']=[]
            for item in chunks.values():
                rows=read(src/item['file'])
                assert len(rows)==item['rows']
                ref['records'].extend(rows)
        got=invoke(sys.executable,src/(script+'.py'),*args)
        same(ref,json.loads(got))
        print(expected,'verified',flush=True)
    print('Checks matched. Public development data only. No scientific release.')
if __name__=='__main__':
    bundle,dest=[Path(s).resolve() for s in sys.argv[1:]]
    run(bundle,dest)
