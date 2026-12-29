"""Exact FITS aperture image and TAN WCS geometry (no photometric source flux inference)."""
from pathlib import Path
import hashlib,zipfile,math,struct,json,sys
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();g=json.loads((p/'MAST_GAIA_RESULT.json').read_text());assert H((p/'MAST_GAIA_RESULT.json').read_bytes())=='e75a4c148a545d741ebaed3cc34058edb252f5febdae2b35280e2f7691069bb1'
inputs=[('231717326','public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),('259377017','public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')]
def hdus(b):
 pos=0
 while pos<len(b):
  hdr={};start=pos
  for i in range(start,min(len(b),start+288000),80):
   card=b[i:i+80].decode('ascii');k=card[:8].strip()
   if k=='END':pos=start+((i-start+80+2879)//2880)*2880;break
   if card[8:10]=='= ':
    q=card[10:].lstrip();v=q.split("'",2)[1].strip() if q.startswith("'") else q.split('/',1)[0].strip();assert k not in hdr;hdr[k]=v
  else:raise ValueError('missing FITS END')
  n=int(hdr['NAXIS']);bp=abs(int(hdr['BITPIX']));nn=0 if n==0 else math.prod(int(hdr[f'NAXIS{i}']) for i in range(1,n+1));nb=(nn+int(hdr.get('PCOUNT',0)))*int(hdr.get('GCOUNT',1))*bp//8;end=pos+((nb+2879)//2880)*2880;assert end<=len(b) and end>start and 'CHECKSUM' in hdr
  checksum=sum(int(x) for x in np.frombuffer(b[start:end],dtype='>u4').astype(np.uint64).sum(keepdims=True))
  while checksum>>32:checksum=(checksum&0xffffffff)+(checksum>>32)
  assert checksum==0xffffffff
  yield hdr,b[pos:pos+nb];pos=end
 assert pos==len(b)
def triad(ra,dec):
 a,d=map(math.radians,(ra,dec));return np.array([math.cos(a)*math.cos(d),math.sin(a)*math.cos(d),math.sin(d)]),np.array([-math.sin(a),math.cos(a),0.]),np.array([-math.cos(a)*math.sin(d),-math.sin(a)*math.sin(d),math.cos(d)])
def model(h):
 assert h['CTYPE1']=='RA---TAN' and h['CTYPE2']=='DEC--TAN' and h['CUNIT1']==h['CUNIT2']=='deg' and h['WCSAXES']=='2'
 assert not any(k.startswith(('PV1_','PV2_','A_ORDER','B_ORDER','CD1_','CD2_')) for k in h)
 r,u,v=triad(float(h['CRVAL1']),float(h['CRVAL2']));pc=np.array([[float(h[f'PC{i}_{j}']) for j in (1,2)] for i in (1,2)]);M=np.diag([float(h['CDELT1']),float(h['CDELT2'])])@pc;c=np.array([float(h['CRPIX1']),float(h['CRPIX2'])]);assert abs(np.linalg.det(M))>0
 return r,u,v,M,c
def p2v(m,x,y):
 r,u,v,M,c=m;xi,eta=np.radians(M@(np.array([x,y])-c));q=r+xi*u+eta*v;return q/np.linalg.norm(q)
def v2p(m,q):
 r,u,v,M,c=m;assert r@q>0;return c+np.linalg.solve(M,np.degrees(np.array([u@q,v@q])/(r@q)))
def sep(a,b):return math.degrees(math.atan2(float(np.linalg.norm(np.cross(a,b))),float(a@b)))
result={'scope':'VERIFIED_APERTURE_IMAGE_AND_REFERENCE_EPOCH_CONE_DESIGN_NO_NEIGHBOUR_OR_CONTAMINATION_VERDICT','contains_complete_stamp_at_fixed_WCS_only':True,'protected_access':False,'new_photometry_downloads':0,'cases':{}}
for tic,fn,sha in inputs:
 f=p/fn;assert H(f.read_bytes())==sha;gg=g['cases'][tic];ga=gg['DR3_parameters'];center=triad(float(ga['ra']),float(ga['dec']))[0];sectors=[]
 with zipfile.ZipFile(f) as z:
  for n in z.namelist():
   if not n.startswith('terminal-output/custody/fits/') or not n.endswith('.fits'):continue
   b=z.read(n);assert H(b)==Path(n).stem;allh=list(hdus(b));ph=allh[0][0];assert ph['TICID']==tic and len(allh)==3;sector=int(ph['SECTOR']);assert all(h.get('TICID',tic)==tic for h,_ in allh);ap=[(h,data) for h,data in allh if h.get('EXTNAME')=='APERTURE'];assert len(ap)==1;h,data=ap[0];assert h['BITPIX']=='32' and h['NAXIS']=='2';nx,ny=int(h['NAXIS1']),int(h['NAXIS2']);mask=np.frombuffer(data,dtype='>i4').reshape(ny,nx);assert (mask>=0).all()
   collected=(mask&1)!=0;optimal=(mask&2)!=0;assert np.count_nonzero(optimal)==int(h['NPIXSAP']) and not np.any(optimal&~collected)
   mod=model(h);corners=[(x,y) for x in (.5,nx+.5) for y in (.5,ny+.5)];vects=[p2v(mod,x,y) for x,y in corners];radius=max(sep(center,q) for q in vects);assert radius<1
   # TAN rectangle vectors are normalized convex combinations of the unnormalized corner vectors; all corners in same acute cone, therefore whole footprint in cone.
   error=max(float(np.linalg.norm(v2p(mod,p2v(mod,x,y))-np.array([x,y]))) for x in np.linspace(.5,nx+.5,21) for y in np.linspace(.5,ny+.5,21));assert error<1e-8
   pred=next(v for v in gg['barycentric_predictions'] if v['sector']==sector);xy=v2p(mod,triad(pred['barycentric_RA_deg'],pred['barycentric_Dec_deg'])[0]);ix,iy=[int(math.floor(v+.5))-1 for v in xy];assert 0<=ix<nx and 0<=iy<ny
   sectors.append({'sector':sector,'fits_sha256':H(b),'all_HDU_checksums_valid':len(allh),'width':nx,'height':ny,'collected_pixels':int(collected.sum()),'optimal_pixels':int(optimal.sum()),'optimal_pixel_indices_zero_based':np.argwhere(optimal).tolist(),'mask_rows':mask.tolist(),'WCS':{k:h[k] for k in ('CTYPE1','CTYPE2','CUNIT1','CUNIT2','WCSAXES','CRVAL1','CRVAL2','CRPIX1','CRPIX2','CDELT1','CDELT2','PC1_1','PC1_2','PC2_1','PC2_2','WCSNAMEP','CTYPE1P','CTYPE2P','CRVAL1P','CRVAL2P','CRPIX1P','CRPIX2P')},'corner_radius_deg_from_DR3_ref_position':radius,'inverse_roundtrip_max_pixel_error':error,'conditional_target_pixel_1based':xy.tolist(),'conditional_target_pixel_is_optimal':bool(optimal[iy,ix]),'conditional_only_no_apparent_parallax':True})
 assert {x['sector'] for x in sectors}=={97,98};r=max(x['corner_radius_deg_from_DR3_ref_position'] for x in sectors);# conservative upward rounding to 10^-8 degree (=0.036 mas); avoids decimal truncation, not a physical buffer.
 radius=math.ceil(r*1e8)/1e8+1e-8;assert radius>r
 result['cases'][tic]={'Gaia_DR3_source_id':ga['source_id'],'query_center_ra':ga['ra'],'query_center_dec':ga['dec'],'query_radius_deg':format(radius,'.8f'),'sectors':sorted(sectors,key=lambda x:x['sector']),'scope':'REFERENCE_EPOCH_ENCLOSING_CONE_NOT_COMPLETE_OBSERVATION_EPOCH_SOURCE_CENSUS'}
print(json.dumps(result,indent=2,sort_keys=True,allow_nan=False))
