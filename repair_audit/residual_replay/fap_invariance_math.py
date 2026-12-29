"""Finite sample bounds for sign randomization diagnostics; no sky covariance certificate."""
import numpy as np
from scipy.linalg import cholesky, solve_triangular
from scipy.special import expit
from scipy.stats import norm

def q_orth(x,t):
    b=np.column_stack([np.ones(len(t)),t-np.mean(t)])
    q,_=np.linalg.qr(b,mode="reduced")
    z=x-q@(q.T@x)
    den=float(z@x)
    if den<=1e-10:raise ValueError("unidentifiable contrast")
    w=-z/den
    if max(abs(w@b))>1e-10 or abs(w@x+1)>1e-10:raise ValueError("contrast is not orthogonalized")
    return w
def block_ids(start,end,minimum):
    if len(start)!=len(end) or np.any(end<start) or np.any(start[1:]<end[:-1]):raise ValueError("not separated disjoint windows")
    return np.r_[0,np.cumsum((start[1:]-end[:-1])>=minimum)]
def enumerate_p(contrib):
    # Meet in the middle: count every labeled flip set without materializing the full orbit.
    c=np.asarray(contrib)
    if c.ndim!=1 or not 1<=len(c)<=40 or not np.isfinite(c).all():raise ValueError("unsupported exact orbit")
    def sums(x):
        v=np.zeros(1)
        for u in x:v=np.r_[v,v+u]
        return v
    k=len(c)//2
    left=sums(c[:k])
    right=np.sort(sums(c[k:]))
    tol=np.finfo(float).eps*32*max(1.,sum(abs(c)))
    return int(np.searchsorted(right,tol-left,side="right").sum()), 1<<len(c)
def gaussian_kl_tv(mu,R):
    """Diagnostic conditional on externally known true Gaussian parameters, not a plug-in certificate."""
    mu=np.asarray(mu)
    sym=(R+R.T)/2
    ew=np.linalg.eigvalsh(sym)
    if np.any(ew<=0):raise ValueError("covariance must be positive definite")
    d=ew-1.
    kl=.5*(float(np.sum(d-np.log1p(d)))+float(mu@mu))
    return kl,min(1.,float(np.sqrt(max(0.,kl)/2)))
def orbit_lr_bound(z,R,groups,mu=None):
    """Upper bound log density range on a fixed group-sign orbit for a specified Gaussian."""
    z=np.asarray(z)
    mu=np.zeros(len(z)) if mu is None else np.asarray(mu)
    K=np.linalg.solve(R,np.eye(len(z)))
    K=(K+K.T)/2
    ids=np.unique(groups)
    block=np.column_stack([np.where(groups==g,z,0.) for g in ids])
    cross=block.T@K@block
    linear=block.T@K@mu
    return 2*float(np.sum(abs(np.triu(cross,1)))+np.sum(abs(linear)))
def conservative_orbit(raw,log_range):
    """Sharp probability upper bound for bounded max/min likelihood on the orbit."""
    if raw<=0:return 0.
    if raw>=1:return 1.
    return float(expit(np.log(raw/(1-raw))+log_range))
def group_kl_tv(mu,P,Q):
    L=cholesky(Q,lower=True)
    U=solve_triangular(L,P,lower=True)
    R=solve_triangular(L,U.T,lower=True).T
    return gaussian_kl_tv(solve_triangular(L,mu,lower=True),R)
def gaussian_eigen_envelope(m,eta,mean_l2=0):
    """One advertised model certificate: all whitened eigenvalues within 1±eta and mean norm bounded."""
    if not 0<=eta<1 or m<1 or mean_l2<0:raise ValueError("invalid envelope")
    return min(1., float(np.sqrt((m*(-eta-np.log1p(-eta))+mean_l2**2)/4)))
def gap_beta_budget(upper_betas,marginal_sym=(),training=0.):
    """All supplied quantities must themselves be certified at the appropriate conditioning level."""
    x=[training,*upper_betas,*marginal_sym]
    if any(not (0<=q<=1) for q in x):raise ValueError("not a valid TV input")
    return min(1.,sum(x))
