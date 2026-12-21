"""Independent temporal reference/candidate calculation for the real WASP-126 b TPF."""
from collections import defaultdict
import hashlib, math, statistics, struct, sys
p=sys.argv[1]
with open(p,'rb') as f:
    assert hashlib.file_digest(f,'sha256').hexdigest()=='f19c373a45aad53729cc309aa9c7cce1133e10debe7bc73984abde590ee45d95'
    f.seek(0)
    def hdr():
        h={}
        while True:
            b=f.read(2880); assert len(b)==2880
            for i in range(0,2880,80):
                c=b[i:i+80].decode('ascii'); key=c[:8].strip()
                if key=='END': return h
                if c[8:10]=='= ': h[key]=c[10:].split(' /')[0].strip().strip("'").strip()
    a=hdr(); h=hdr()
    assert a['TICID']=='25155310' and a['SECTOR']=='98'
    P,E,D=3.288894,3991.435340,3.083
    half=D/48/P
    windows=[defaultdict(lambda:[[],[],[]]),defaultdict(lambda:[[],[],[]])]
    n,r=int(h['NAXIS2']),int(h['NAXIS1'])
    for j in range(n):
        b=f.read(r)
        t=struct.unpack_from('>d',b)[0]
        if not math.isfinite(t) or struct.unpack_from('>i',b,2436)[0]:continue
        for phase,ws in zip([0.,.25],windows):
            p1=(t-E)/P-phase
            k=math.floor(p1+.5)
            u=(p1-k)/half
            where=0 if -1<=u<1 else 1 if -3<=u<-1.5 else 2 if 1.5<=u<3 else None
            if where is not None:
                ws[k][where].append((u,struct.unpack_from('>121f',b,500)))
    f.read((-n*r)%2880)
    mask=hdr(); assert mask['EXTNAME']=='APERTURE'
    col=[i for i,v in enumerate(struct.unpack('>121i',f.read(484))) if v&1]
    result=[]
    for ws in windows:
        images=[]
        for bins in ws.values():
            if min(map(len,bins))<3:continue
            u0,ua,ub=[statistics.fmean(pair[0] for pair in b) for b in bins]
            w=(u0-ua)/(ub-ua)
            vals={}
            for i in col:
                if not all(math.isfinite(fl[i]) for b in bins for _,fl in b): continue
                si,sa,sb=[statistics.fmean(fl[i] for _,fl in b) for b in bins]
                vals[i]=sa+w*(sb-sa)-si
            images.append(vals)
        pixels=[]
        for i in col:
            if not all(i in d for d in images):continue
            v=[d[i] for d in images]
            mean=statistics.fmean(v)
            se=statistics.stdev(v)/math.sqrt(len(v))
            if se>0 and mean>3*se:pixels.append((i,mean))
        total=sum(v for _,v in pixels)
        offset=None if len(pixels)<3 else math.hypot(
            sum((1+i%11)*v for i,v in pixels)/total-float(h['1CRPX5']),
            sum((1+i//11)*v for i,v in pixels)/total-float(h['2CRPX5']),
        )
        result.append((len(images),len(pixels),offset))
    print(result)
