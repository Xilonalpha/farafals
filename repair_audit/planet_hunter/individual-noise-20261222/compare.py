import sys,numpy as np
from celerite2 import GaussianProcess,terms
print('file\tkind\tkotlin_loglike\tcelerite2_loglike\tabsdiff')
for line in open(sys.argv[1]):
 f,kind,amp,tau,jitter,ll,*_=line.rstrip().split('\t')
 amp,tau,jitter,ll=map(float,(amp,tau,jitter,ll))
 t,y,e=np.loadtxt(f,delimiter='\t').T
 t=t-t[0];y=y-y[0]
 gp=GaussianProcess(terms.RealTerm(a=amp**2,c=1/tau),mean=0.0)
 gp.compute(t,diag=e**2+jitter**2)
 X=np.column_stack([np.ones(len(t)),t/t[-1]])
 beta=np.linalg.solve(X.T@gp.apply_inverse(X),X.T@gp.apply_inverse(y))
 ref=gp.log_likelihood(y-X@beta)
 print(f,kind,ll,ref,abs(ll-ref),sep='\t')
 assert abs(ll-ref) < max(1e-8,abs(ref)*1e-10)
