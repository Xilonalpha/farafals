"""Independent scalar replay of the actual gate operands, not an alternative detector."""
from pathlib import Path
import collections as C,hashlib,math,struct,sys
H=lambda b:hashlib.sha256(b).hexdigest()
raw=Path(sys.argv[1]).read_bytes()
assert H(raw)=='9ac09672a84f50b8b683070ee7dfdf261d2401d072fdab04ace572b352a64992'
assert raw[:4]==b'GWB1';n=struct.unpack_from('>i',raw,4)[0];assert n==28918
rows=list(struct.iter_unpack('>3d',raw[8:8+24*n]));assert all(all(math.isfinite(x) for x in r) and r[2]>0 for r in rows) and all(a[0]<b[0] for a,b in zip(rows,rows[1:]))
steps=sorted(b[0]-a[0] for a,b in zip(rows,rows[1:]));gap=steps[len(steps)//2]+steps[(len(steps)-1)//2]
cursor=8+n*24;m=struct.unpack_from('>i',raw,cursor)[0];cursor+=4;assert m==66
def phase_measure(epoch,period,hours,depth,phase):
    center=epoch+period*(phase/100.0)
    half=hours/(48.0*period);ins=C.defaultdict(list);outside=[];mask=[]
    for t,y,e in rows:
        k0=(t-center)/period;k=math.floor(k0+.5)
        inside=-half<=k0-k<half;mask.append(inside)
        if inside:ins[k].append((y,e))
        else:outside.append(y)
    covered=sum(len(z)>=2 for z in ins.values())
    if covered==0 or len(outside)<5:return None
    if sum(map(len,ins.values()))<2:return None
    base=sorted(outside)[len(outside)//2]
    noise=1.4826*sorted(abs(y-base) for y in outside)[len(outside)//2]
    amplitude=depth*(1.0+base)
    if not math.isfinite(amplitude) or amplitude<=0:return None
    cross=power=0.;pairs=0
    for i in range(1,len(rows)):
        a,b=rows[i-1],rows[i]
        if mask[i-1] or mask[i] or b[0]-a[0]>gap:continue
        x=max(-4*noise,min(4*noise,a[1]-base));y=max(-4*noise,min(4*noise,b[1]-base))
        cross+=2*x*y;power+=x*x+y*y;pairs+=1
    rho=max(0.,min(1.,cross/power)) if pairs>=20 and power>0 else 0.
    h=hashlib.sha256();scores=[];supported=0;events=[]
    for k,event in ins.items():
        hits=0;deficit=variance=0.
        for y,sigma in event:
            drop=base-y
            hits+=drop>=max(2*sigma,.25*amplitude)
            deficit+=drop
            error=max(sigma,noise);variance+=error*error
        inflation=1.;correlation=rho
        for lag in range(1,len(event)):
            inflation+=2*(1-lag/len(event))*correlation
            correlation*=rho
        denom=math.sqrt(variance*inflation)
        hit=hits>=2 and math.isfinite(deficit) and deficit>0 and deficit>=3*denom
        supported+=hit
        b=struct.pack('>iqii7d?',phase,k,len(event),hits,base,noise,amplitude,rho,deficit,variance,inflation,hit);assert len(b)==77
        h.update(b)
        if math.isfinite(denom) and denom>0 and math.isfinite(deficit):
            z=deficit/denom
            if math.isfinite(z):scores.append(z)
        if len(event)>=2:events.append((k,len(event),deficit,3*denom,hit))
    return covered,supported,len(ins),len(scores),h.hexdigest(),max(scores) if scores else None,min(scores) if scores else None,events
def bits(x):return 'NULL' if x is None else struct.pack('>d',x).hex()
output=[];total=0
for i in range(m):
    period,epoch,hours,ppm=struct.unpack_from('>4d',raw,cursor);cursor+=32
    depth=ppm/1e6
    for phase in (0,25,50,75):
        p,covered,hits=struct.unpack_from('>iii',raw,cursor);cursor+=12;assert p==phase
        expected={}
        for _ in range(covered):
            k,nn,de,th,hi=struct.unpack_from('>qidd?',raw,cursor);cursor+=29;assert k not in expected;expected[k]=(nn,de,th,hi)
        result=phase_measure(epoch,period,hours,depth,phase)
        if result is None:
            assert covered==hits==0
            output.append([i,phase,'UNAVAILABLE_NO_GATE_OPERANDS']);continue
        nc,nh,ne,nf,h,max_,min_,ev=result
        assert nc==covered and nh==hits and len(ev)==len(expected)
        for k,nn,de,th,hi in ev:
            a,b,c,d=expected[k];assert a==nn and d==hi and math.isclose(b,de,rel_tol=1e-9,abs_tol=1e-9) and math.isclose(c,th,rel_tol=1e-9,abs_tol=1e-9)
        total+=len(ev)
        output.append([i,phase,'ACTUAL_GATE_OPERANDS_DIGEST',nc,nh,ne,nf,h,bits(max_),bits(min_)])
assert cursor==len(raw) and total==7647
print('\n'.join('\t'.join(map(str,row)) for row in output))
