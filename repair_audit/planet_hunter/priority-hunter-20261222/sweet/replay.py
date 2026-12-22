from pathlib import Path
import numpy as np, csv, hashlib, urllib.request, ast, types, sys, warnings, struct, concurrent.futures, subprocess, os
HERE=Path(__file__).parent
ns=dict(np=np,sys=sys,warnings=warnings)
mod=ast.parse((HERE/'upstream-utils.py').read_text())
names={'sine','estimate_scatter','mark_transit_cadences','sigmaClip','WqedLSF'}
exec(compile(ast.Module(body=[node for node in mod.body if getattr(node,'name',None) in names], type_ignores=[]),'original-utils','exec'),ns)
namespace=dict(np=np,utils=types.SimpleNamespace(**ns))
orig=ast.parse((HERE/'upstream-sweet.py').read_text())
exec(compile(ast.Module(body=[node for node in orig.body if getattr(node,'name',None)=='sweet'],type_ignores=[]),'original-sweet','exec'),namespace)
def header(data,off):
    d={}
    while True:
        card=data[off:off+80].decode('ascii');off+=80;key=card[:8].strip()
        if key=='END':return d,((off+2879)//2880)*2880
        if card[8:10]=='= ':d[key]=card[10:].split('/')[0].strip().strip("'").strip()
def parse(data):
    h,off=header(data,0); assert int(h.get('NAXIS','0'))==0
    ext,off=header(data,off)
    assert ext['XTENSION']=='BINTABLE' and ext['TIMESYS']=='TDB' and int(ext['BJDREFI'])==2457000
    fields=[];size=0
    import re
    widths={'D':8,'E':4,'J':4,'I':2,'K':8,'B':1,'L':1,'A':1}; typ={'D':'>f8','E':'>f4','J':'>i4','I':'>i2','K':'>i8','B':'u1'}
    for i in range(1,int(ext['TFIELDS'])+1):
        m=re.fullmatch(r'(\d*)([A-Z])',ext[f'TFORM{i}']); assert m
        n=int(m[1] or '1'); c=m[2]; k=ext[f'TTYPE{i}']
        if k in ('TIME','PDCSAP_FLUX','QUALITY'):
            assert n==1 and c in typ; fields.append((k,size,typ[c]))
        size+=n*widths[c]
    assert size==int(ext['NAXIS1']); rows=int(ext['NAXIS2'])
    arrays={k:np.ndarray(rows,dtype=dt,buffer=data,offset=off+p,strides=(size,)) for k,p,dt in fields}
    t=np.array(arrays['TIME'],dtype=float);f=np.array(arrays['PDCSAP_FLUX'],dtype=float)
    mask=np.isfinite(t)&np.isfinite(f)&(arrays['QUALITY']==0)
    t=t[mask];f=f[mask];assert np.all(np.diff(t)>0)
    return rows,t,f
def run(r):
    path=Path(os.environ.get('FITS_DIRECTORY',str(HERE/'fits')))/r['filename']
    if not path.exists():
        p=r['filename'];t=p.split('-')[2];sector=p.split('-')[1]
        url='https://stpubdata.s3.amazonaws.com/tess/public/tid/'+sector+'/'+ '/'.join(t[i:i+4] for i in range(0,16,4))+'/'+p
        path.parent.mkdir(exist_ok=True,parents=True)
        for i in range(3):
            try:
                raw=urllib.request.urlopen(url,timeout=45).read();break
            except Exception:
                if i==2:raise
        assert hashlib.sha256(raw).hexdigest()==r['sha256']
        path.write_bytes(raw)
    raw=path.read_bytes();assert hashlib.sha256(raw).hexdigest()==r['sha256'],path
    rows,t,f=parse(raw);period=float(r['period']);epoch=float(r['epoch']);dur=float(r['durationHours'])/24
    flux=f/np.median(f)-1
    out=namespace['sweet'](t,flux.copy(),period,epoch,dur)*np.array([1e6,1e6,1])
    idx=ns['mark_transit_cadences'](t,period,epoch,dur);outflux=flux[~idx];outflux-=np.mean(outflux)
    results=[]; effective=[]
    for p in (period/2,period,period*2):
        phase=np.fmod(t[~idx]-epoch+p,p); effective.append(float(max(phase)))
        u=np.column_stack([np.sin(2*np.pi*phase/max(phase)),np.cos(2*np.pi*phase/max(phase))])
        co=np.linalg.lstsq(u,outflux,rcond=None)[0];res=outflux-u@co
        a=np.linalg.norm(co)*1e6;se=np.sqrt(2*np.dot(res,res)/(len(res)-2)/len(res))*1e6
        results.append([a,se,a/se])
    diff=float(np.max(np.abs(out-np.array(results))))
    # The Kotlin executable receives original raw t,f (not pre-normalized).
    serial=''.join(f'{x:.17g}\t{y:.17g}\n' for x,y in zip(t,f))
    kotlin=None
    if os.environ.get('KOTLIN_CP'):
        p=subprocess.run(['java','-cp',os.environ['KOTLIN_CP'],'com.synthesis.engine.xilon.SweetReplayKt',str(period),str(epoch),str(dur)],input=serial,text=True,capture_output=True,check=True)
        kotlin=np.array([[float(v) for v in x.split('\t')] for x in p.stdout.splitlines()])
        assert np.max(np.abs(kotlin[:,2:]-out[:,:2])) < 1e-6
    vals=dict(r,rawRows=rows,qualityAccepted=len(t),ootRows=int(np.sum(~idx)),original=out.tolist(),oracleMaxAbsDiff=diff,effectiveFitPeriod=effective,kotlin=kotlin.tolist() if kotlin is not None else None)
    print(r['tic'],r['side'],vals['qualityAccepted'],np.round(out[:,0],3),flush=True);return vals
if __name__=='__main__':
    manifest=list(csv.DictReader((HERE/(sys.argv[1] if len(sys.argv)>1 else 'frozen-lc.tsv')).open(),delimiter='\t'))
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        report=list(pool.map(run,manifest))
    import json
    (HERE/(sys.argv[2] if len(sys.argv)>2 else 'result.json')).write_text(json.dumps(report,indent=2)+'\n')
