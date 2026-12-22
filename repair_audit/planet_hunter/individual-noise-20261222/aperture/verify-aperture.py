"""Independent analytical CDF verification of an original MAST SPOC TPF mask."""
import math, struct, hashlib, sys
p=sys.argv[1]
with open(p,'rb') as f:
 digest=hashlib.file_digest(f,'sha256').hexdigest()
 assert digest == '9f4716303525c513f70dfe2468194af93ad1872f1d8f4b198e96bd0abec96425'
 f.seek(0)
 def hdr():
  h={}
  while True:
   b=f.read(2880); assert len(b)==2880
   for i in range(0,2880,80):
    c=b[i:i+80].decode('ascii'); k=c[:8].strip()
    if k=='END':return h
    if c[8:10]=='= ':h[k]=c[10:].split(' /')[0].strip().strip("'").strip()
 a=hdr(); h=hdr(); n,r=int(h['NAXIS2']),int(h['NAXIS1']); f.seek(n*r+(-n*r)%2880,1)
 m=hdr(); assert m['EXTNAME']=='APERTURE'
 flags=struct.unpack('>121i',f.read(484)); x=float(h['1CRPX5']);y=float(h['2CRPX5'])
 ap=[(1+i%11,1+i//11) for i,v in enumerate(flags) if v&2]
 p=lambda t:.5*(math.erf((t+.5)/(.75*math.sqrt(2)))-math.erf((t-.5)/(.75*math.sqrt(2))))
 v=sum(p(i-x)*p(j-y) for i,j in ap)
 print('tic',a['TICID'],'sector',a['SECTOR'],'target',x,y,'pixels',len(ap),'capture',v)
 assert abs(v-.979269547137813)<1e-13
