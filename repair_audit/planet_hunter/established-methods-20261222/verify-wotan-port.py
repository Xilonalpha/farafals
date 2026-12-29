import sys, types, subprocess, numpy as np
numba=types.ModuleType('numba'); numba.jit=lambda **kw: lambda f:f; numba.prange=range
sys.modules['numba']=numba
wotan=types.ModuleType('wotan'); constants=types.ModuleType('wotan.constants'); constants.FTOL=1e-6
sys.modules['wotan']=wotan; sys.modules['wotan.constants']=constants; wotan.constants=constants
for mod in ('location_estimates','slider'):
    m=types.ModuleType('wotan.'+mod); sys.modules[m.__name__]=m; exec(open(mod+'.py').read(),m.__dict__)
rng=np.random.default_rng(9541)
from wotan.slider import running_segment
n=554;t=np.cumsum(rng.uniform(.005,.015,n));t[200:]+=0.4;t[400:]+=0.27
signals=[1+0.001*np.sin(t)+rng.normal(0,.0001,n), np.ones(n), 10000+rng.normal(0,40,n)]
for f in signals:
 f[70:80]*=.995
 for win in (.5,.85):
    ref=np.empty(n)
    cuts=np.r_[0,np.flatnonzero(np.diff(t)>.25)+1,n]
    for lo,hi in zip(cuts[:-1],cuts[1:]):
        ref[lo:hi]=running_segment(t[lo:hi],f[lo:hi],np.ones(hi-lo),win,0.,5.,1)
    inp=f"{n} {win} 0.25\n"+''.join(f'{a:.17g} {b:.17g}\n' for a,b in zip(t,f))
    actual=np.array([float(i) for i in subprocess.check_output(['java','-cp','.','Replay'],input=inp.encode()).split()])
    err=abs(actual-ref)/abs(ref)
    print(win, n, 'maximum relative error', err.max(), 'trend absolute error', abs(actual-ref).max())
    assert err.max()<1e-12
# Archived real SPOC segment, no science search or candidate classification.
import pathlib, hashlib, struct
p=pathlib.Path(sys.argv[1])
b=p.read_bytes()
assert hashlib.sha256(b).hexdigest()=="af42661de8ede03b0f7757a70275d924c5f14497753a7ca6f6b891e4872c95a7"
rows=[]
for i in range(18684):
 o=20160+i*100
 t=struct.unpack_from('>d',b,o)[0];f,e=struct.unpack_from('>ff',b,o+32);q=struct.unpack_from('>i',b,o+40)[0]
 if q==0 and np.isfinite(t) and np.isfinite(f) and e>0 and np.isfinite(e):rows.append((t,f))
rows=np.array(rows)
t,f=rows.T
win=.5;n=len(t)
ref=np.empty(n)
cuts=np.r_[0,np.flatnonzero(np.diff(t)>.25)+1,n]
for lo,hi in zip(cuts[:-1],cuts[1:]):ref[lo:hi]=running_segment(t[lo:hi],f[lo:hi],np.ones(hi-lo),win,0.,5.,1)
inp=f'{n} {win} 0.25\n'+''.join(f'{a:.17g} {b:.17g}\n' for a,b in zip(t,f))
actual=np.array([float(i) for i in subprocess.check_output(['java','-cp','.','Replay'],input=inp.encode()).split()])
print('real SPOC full sector sha256',hashlib.sha256(b).hexdigest(),'size',n,'relative max',max(abs(actual-ref)/abs(ref)), 'abs max',max(abs(actual-ref)))
assert max(abs(actual-ref)/abs(ref))<1e-12
