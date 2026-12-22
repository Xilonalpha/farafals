import numpy as np
from scipy.linalg import cholesky,solve_triangular
i=np.array([i for i in range(180) if not 41<=i<=48])
t=.035*i+.001*np.sin(i); P=1.;epoch=.5;d=.16;exposure=.04
cycles=np.floor((t-epoch)/P+.5).astype(int); x=t-epoch-cycles*P
outer=d/2;inner=outer-.15*d
def I(x):return (np.maximum(x+outer,0)**2-np.maximum(x+inner,0)**2-np.maximum(x-inner,0)**2+np.maximum(x-outer,0)**2)/(2*(outer-inner))
s=np.maximum(0,(I(x+exposure/2)-I(x-exposure/2))/exposure)
s[np.abs(x)>outer+exposure/2]=0
err=.0002+.0001*(i%5)/4
C=.0003**2*np.exp(-np.abs(t[:,None]-t[None,:])/.08)+np.diag(err**2+.00012**2)
L=cholesky(C,lower=True)
common=np.column_stack([np.ones(len(t)),t-t[0],-s]); E=np.unique(cycles[s>0])
full=np.column_stack([common[:,:2]]+[-s[:,None]*(cycles[:,None]==e) for e in E])
A=solve_triangular(L,common,lower=True); B=solve_triangular(L,full,lower=True)
errd=np.sqrt(np.linalg.inv(A.T@A)[2,2])
for unequal in [False,True]:
 dep=np.where(unequal,.0015+.0005*cycles,.002)
 y=.0001+.00001*t-dep*s; z=solve_triangular(L,y,lower=True)
 b=np.linalg.lstsq(A,z,rcond=None)[0]; c=np.linalg.lstsq(B,z,rcond=None)[0]
 q=np.sum((z-A@b)**2)-np.sum((z-B@c)**2)
 print(unequal,len(E),b[2],errd,b[2]/errd,q,len(E)-1)
