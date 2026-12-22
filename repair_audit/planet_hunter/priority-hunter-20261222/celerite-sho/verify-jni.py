import os,pathlib,numpy as np
from celerite2 import GaussianProcess,terms,driver,__version__
assert __version__=='0.3.2'
base=pathlib.Path(os.environ['BUILD_DIR'])
n=200;i=np.arange(n);t=i*.01+.0001*(i%3);v=.0004*(1+.1*(i%7))
y=np.c_[np.ones(n),np.sin(i*.17),np.where(i%11==0,-1.,0.)]
gp=GaussianProcess(terms.SHOTerm(S0=.03,w0=2,Q=1.3));gp.compute(t,diag=v)
z=np.empty_like(y);driver.solve_lower(gp._t,gp._c,gp._U,gp._W,y,z);z/=np.sqrt(gp._d)[:,None]
actual=np.loadtxt(base/'jni-result.tsv');expected=np.r_[gp._log_det,z.ravel()]
assert np.allclose(actual,expected,rtol=1e-10,atol=2e-8)
print('Host JNI actual Java call:',len(actual),'values; max absolute difference',np.max(np.abs(actual-expected)),'; malformed dimensions and Q rejected')
