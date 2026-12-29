"""Exact fixed-period DEB prior-coordinate adapter. Research parity only."""
import ast
import hashlib
import pathlib
import numpy as np
from scipy.stats import powerlaw,rv_continuous

ML_SHA="45a476ea8a17453580e9f561626c229c70920c839f6837ead4804e59c43659f9"
DIMENSION=5
ATOL=1e-8

def need(ok,reason):
    if not ok: raise ValueError(reason)
def sha(b): return hashlib.sha256(b).hexdigest()

def validate_unit(unit):
    u=np.asarray(unit,dtype=np.float64)
    need(u.ndim==2 and u.shape[1]==DIMENSION and u.shape[0]>0
         and np.isfinite(u).all() and (u>=0).all() and (u<1).all(),"INVALID_UNIT_DOMAIN")
    return u

def eccentricity_from_uniform(u,period):
    # scipy 1.13.1 powerlaw does not override generic inverse-CDF _rvs.
    # Actual sample_ecc(binary) discards its supplied x and invokes this law
    # using a fresh independent uniform. That dummy RNG draw is not a latent.
    need(type(powerlaw)._rvs is rv_continuous._rvs,"SCIPY_POWERLAW_RVS")
    need(np.isfinite(period) and period>0,"INVALID_PERIOD")
    shape=0.2 if period<=10 else 0.6
    return powerlaw._ppf(np.asarray(u,dtype=float),shape)*1.0+0.0

def companion_index_from_uniform(u,n_comp):
    # Upstream randint(0,N_comp-1,N) has an EXCLUSIVE high argument.
    # Keep the last filtered row excluded and occurrence factor untouched.
    need(isinstance(n_comp,(int,np.integer)) and n_comp>1,"COMPANION_SUPPORT")
    high=int(n_comp)-1
    u=np.asarray(u,dtype=float)
    need(np.isfinite(u).all() and (u>=0).all() and (u<1).all(),"INVALID_UNIT_DOMAIN")
    # min guards only a floating multiply rounding to high at u<1.
    return np.minimum(np.floor(u*high).astype(np.int64),high-1)

def state_equal(a,b):
    return a[0]==b[0] and np.array_equal(a[1],b[1]) and a[2:]==b[2:]

def replay_actual_draws(initial_state,n,n_comp):
    # Non-mutating exact clone of original legacy MT19937 sequence. This
    # captures actual inc/q/e/omega uniforms, retains one ignored eccentricity
    # argument draw for RNG accounting, and clones the actual randint
    # discrete algorithm (not an empirically resampled physical distribution).
    rng=np.random.RandomState(0);rng.set_state(initial_state)
    inc=rng.rand(n)
    q=rng.rand(n)
    dummy_ecc=rng.rand(n)
    e=rng.uniform(size=n)
    w=rng.rand(n)
    j=rng.randint(0,n_comp-1,n)
    # A representative midpoint of each EXACT uniform discrete category;
    # neither the original hidden RNG bits nor a new continuous observation.
    u_comp=(j.astype(float)+0.5)/(n_comp-1)
    unit=np.column_stack((inc,q,e,w,u_comp))
    need(np.array_equal(companion_index_from_uniform(unit[:,4],n_comp),j),"COMPANION_REPLAY")
    return validate_unit(unit),j,rng.get_state(),int(dummy_ecc.size)

def extracted_code(source):
    raw=source.read_bytes()
    need(sha(raw)==ML_SHA,"DEB_SOURCE_SHA")
    tree=ast.parse(raw.decode())
    fs=[x for x in tree.body if isinstance(x,ast.FunctionDef) and x.name=="lnZ_DEB"]
    need(len(fs)==1,"DEB_AST_FUNCTION")
    f=fs[0]
    f.name="_deb_unit_integrand"
    f.args.kwonlyargs.append(ast.arg(arg="unit"))
    f.args.kw_defaults.append(None)
    old_new={
        "incs":("sample_inc(np.random.rand(N))","sample_inc(unit[:, 0].copy())"),
        "qs":("sample_q(np.random.rand(N), M_s)","sample_q(unit[:, 1].copy(), M_s)"),
        "eccs":("sample_ecc(np.random.rand(N), planet=False, P_orb=np.mean(P_orb))",
                "_deb_ecc_from_u(unit[:, 2], np.mean(P_orb))"),
        "argps":("sample_w(np.random.rand(N))","sample_w(unit[:, 3].copy())"),
        "idxs":("np.random.randint(0, N_comp - 1, N)","_deb_index_from_u(unit[:, 4], N_comp)"),
    }
    replaced=[]
    for node in f.body:
        if isinstance(node,ast.Assign) and len(node.targets)==1 and isinstance(node.targets[0],ast.Name):
            name=node.targets[0].id
            if name in old_new:
                old,new=old_new[name]
                need(ast.unparse(node.value)==old,"DEB_AST_DRAW")
                node.value=ast.parse(new,mode="eval").body
                replaced.append(name)
    need(sorted(replaced)==sorted(old_new),"DEB_AST_DRAW")
    # The upstream parallel path assigns into a prefilled -inf array.
    # For arbitrary unit coordinates or tiny batches a mask can be empty;
    # skipping the empty assignment leaves its exact mathematical value.
    # No support relaxation and no likelihood call for zero geometry.
    class EmptyMaskGuard(ast.NodeTransformer):
        def __init__(self):self.found=[]
        def visit_Assign(self,node):
            t=node.targets[0] if len(node.targets)==1 else None
            if (isinstance(t,ast.Subscript) and isinstance(t.value,ast.Name)
                and t.value.id in ("lnL","lnL_twin") and isinstance(t.slice,ast.Name)
                and t.slice.id=="mask"):
                names={x.func.id for x in ast.walk(node.value) if isinstance(x,ast.Call)
                       and isinstance(x.func,ast.Name)}
                target="lnL_EB_p" if t.value.id=="lnL" else "lnL_EB_twin_p"
                need(target in names,"DEB_AST_MASK")
                self.found.append(t.value.id)
                return ast.If(test=ast.parse("np.any(mask)",mode="eval").body,body=[node],orelse=[])
            return node
    guard=EmptyMaskGuard()
    f=guard.visit(f)
    need(sorted(guard.found)==["lnL","lnL_twin"],"DEB_AST_MASK")
    # Preserve the exact marginal integrands and their occurrence factor,
    # before sorting best-fit output samples or normalizing.
    integrals=[x for x in ast.walk(f) if isinstance(x,ast.Call) and
         isinstance(x.func,ast.Name) and x.func.id=="_log_mean_exp"]
    need(len(integrals)==2 and
         [ast.unparse(x) for x in integrals]==[
            "_log_mean_exp(lnL + lnprior_companion, N_total=N)",
            "_log_mean_exp(lnL_twin + lnprior_companion, N_total=N)"],"DEB_AST_INTEGRAND")
    anchors=[i for i,x in enumerate(f.body) if isinstance(x,ast.Assign) and
             len(x.targets)==1 and isinstance(x.targets[0],ast.Name) and x.targets[0].id=="N_samples"]
    need(len(anchors)==2,"DEB_AST_OUTPUT")
    f.body=f.body[:anchors[0]]+[ast.Return(value=ast.parse(
        "(lnL + lnprior_companion, lnL_twin + lnprior_companion, incs, qs, eccs, argps, idxs, lnprior_companion, N_comp, u1, u2)",
        mode="eval").body)]
    return compile(ast.fix_missing_locations(ast.Module(body=[f],type_ignores=[])),
                   "pinned_deb_unit_integrand","exec")

def singleton_safe_likelihood(original):
    # The upstream parallel PyTransit path may squeeze a singleton model
    # axis. Two identical rows keep the array shape valid; use only the
    # first after checking equality. No additional integration draw or weight.
    def wrapped(*args,**kwargs):
        n=len(args[3])
        if n!=1:
            return original(*args,**kwargs)
        need(len(args)==13 and all(np.asarray(a).shape==(1,) for a in args[3:]) and
             np.asarray(kwargs["companion_fluxratio"]).shape==(1,),"SINGLETON_INPUT_SCOPE")
        doubled=(*args[:3],*(np.repeat(a,2) for a in args[3:]))
        kw=dict(kwargs)
        kw["companion_fluxratio"]=np.repeat(kw["companion_fluxratio"],2)
        out=np.asarray(original(*doubled,**kw))
        need(out.shape==(2,) and not np.isnan(out).any() and
             (out[0]==out[1] or (np.isfinite(out).all() and abs(out[0]-out[1])<=ATOL)),
             "SINGLETON_MODEL_PARITY")
        return out[:1]
    return wrapped

def evaluate(code,ml,bound,unit):
    # Only the fixed scalar-period, no contrast curve, exact original
    # parallel TESS DEB branch admitted by the archived fixture.
    u=validate_unit(unit)
    params=dict(bound)
    need(type(params["P_orb"]) in (int,float) and np.isfinite(params["P_orb"])
         and params["P_orb"]>0 and params["contrast_curve_file"] is None
         and params["parallel"] is True and params["mission"]=="TESS"
         and params["flatpriors"] is False,"UNSUPPORTED_DEB_SCOPE")
    params["N"]=len(u)
    namespace=dict(vars(ml))
    namespace["_deb_ecc_from_u"]=eccentricity_from_uniform
    namespace["_deb_index_from_u"]=companion_index_from_uniform
    namespace["lnL_EB_p"]=singleton_safe_likelihood(namespace["lnL_EB_p"])
    namespace["lnL_EB_twin_p"]=singleton_safe_likelihood(namespace["lnL_EB_twin_p"])
    # Namespace is copied inside the selected original secondary gate scope,
    # preserving whichever existing likelihood functions it binds.
    exec(code,namespace)
    before=np.random.get_state()
    ret=namespace["_deb_unit_integrand"](**params,unit=u)
    need(state_equal(before,np.random.get_state()),"DETERMINISTIC_RNG_CHANGED")
    need(len(ret)==11 and all(np.asarray(x).shape==(len(u),) for x in ret[:8]),"DEB_OUTPUT_SHAPE")
    need(all(not np.isnan(x).any() and not np.isposinf(x).any() for x in (ret[0],ret[1],ret[7])),"DEB_INVALID_INTEGRAND")
    return ret
