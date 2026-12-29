"""Verify official MAST TIC -> Gaia DR2 -> DR3 public metadata and conditional barycentric propagation."""
from pathlib import Path
import csv,json,hashlib,sys,math,datetime as dt,struct,zipfile
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();pins={'TIC_HTTP.body':'87612b3c1a566493ca1d3ca3d3cab08190ca2693afede56ccd0b338d2c914ee2','MAST_GAIA_SCHEMA.body':'a77a6cd657ecf0c553ad6f3278ffc83a51c3cfd32cee28c2900c93e2bed4548f','MAST_GAIA_COLUMNS.body':'04cd9dbef2363e23802309d6009d680cc9b082ec1b172a636277056281681605','MAST_GAIA_BRIDGE.body':'7e52e0a7dd69492eecb246bb78938d6e3f02ba4c222f5f9be600c45878ed99d3','MAST_GAIA_ASTROMETRY.body':'30c90cd4c665e129c9ff538d0dfd2733a5b74db129b1ecdfe321cc6e7fdbb49e','MAST_GAIA_REVERSE.body':'7e52e0a7dd69492eecb246bb78938d6e3f02ba4c222f5f9be600c45878ed99d3','LOCATOR_RESULT.json':'33a6f77c511283e45b97a481d14138f6424ddc67f72274e459c79d1be1ca192b'}
for n,h in pins.items():assert H((p/n).read_bytes())==h,n
for n in ['TIC_HTTP','MAST_GAIA_SCHEMA','MAST_GAIA_COLUMNS','MAST_GAIA_BRIDGE','MAST_GAIA_ASTROMETRY','MAST_GAIA_REVERSE']:assert (p/(n+'.status')).read_text().strip()=='200'
tic=json.loads((p/'TIC_HTTP.body').read_text());assert tic['status']=='COMPLETE' and tic['paging']=={'page':1,'pageSize':10,'pagesFiltered':1,'rows':2,'rowsFiltered':2,'rowsTotal':2};assert len(tic['data'])==2
br=list(csv.DictReader((p/'MAST_GAIA_BRIDGE.body').open()));ga=list(csv.DictReader((p/'MAST_GAIA_ASTROMETRY.body').open()));assert len(br)==len(ga)==2
rev=list(csv.DictReader((p/'MAST_GAIA_REVERSE.body').open()));assert rev==br and len({x['dr3_source_id'] for x in rev})==2
cols={(x['table_name'],x['column_name']):x for x in csv.DictReader((p/'MAST_GAIA_COLUMNS.body').open())};assert all(cols['dbo.dr2_neighbourhood',x]['datatype']=='long' for x in ('dr2_source_id','dr3_source_id')) and cols['dbo.dr2_neighbourhood','angular_distance']['unit']=='mas'
# No floating conversion of source IDs; exact decimal strings retained.
ids={str(x['ID']):x['GAIA'] for x in tic['data']};assert set(ids)=={'231717326','259377017'} and all(isinstance(v,str) and v.isdigit() and int(v)<2**63 for v in ids.values())
assert set(x['dr2_source_id'] for x in br)==set(ids.values()) and len({x['dr2_source_id'] for x in br})==2;assert set(x['dr3_source_id'] for x in br)==set(x['source_id'] for x in ga) and len({x['source_id'] for x in ga})==2
loc=json.loads((p/'LOCATOR_RESULT.json').read_text())['cases'];m2r=math.pi/(180*3600*1000);Au=977792221.680789
# Gaia published uniform rectilinear astrometric propagation formula (barycentric unit direction).
def triad(ra,dec):
 c,s=math.cos(ra),math.sin(ra);C,S=math.cos(dec),math.sin(dec)
 return np.array([c*C,s*C,S]),np.array([-s,c,0.]),np.array([-c*S,-s*S,C])
def ang(r):return (math.atan2(r[1],r[0])%(2*math.pi),math.asin(float(np.clip(r[2],-1,1))))
def propagate(ra,dec,plx,pmra,pmdec,rv,delta,s):
 r,pa,pd=triad(ra,dec);r1=r+m2r*(s[0]*pa+s[1]*pd);r1/=np.linalg.norm(r1);a,d=ang(r1);r1,pa,pd=triad(a,d)
 # mu_r in yr^-1, proper motion components in radians/yr.
 r2=r1*(1+(rv*(plx+s[2])/Au)*delta)+m2r*delta*((pmra+s[3])*pa+(pmdec+s[4])*pd)
 return r2/np.linalg.norm(r2)
def jac(ra,dec,plx,pmra,pmdec,rv,delta,step):
 r=propagate(ra,dec,plx,pmra,pmdec,rv,delta,np.zeros(5));a,d=ang(r);_,u,v=triad(a,d);J=np.zeros((2,5))
 for i in range(5):
  e=np.zeros(5);e[i]=step;w=(propagate(ra,dec,plx,pmra,pmdec,rv,delta,e)-propagate(ra,dec,plx,pmra,pmdec,rv,delta,-e))/(2*step*m2r);J[:,i]=[np.dot(u,w),np.dot(v,w)]
 return r,J
# Actual observation dates retained from the four FITS primary headers. UTC midpoints are an approximate Julian-year label, not a TCB time conversion.
epochs={'231717326':[('97','2025-09-15T03:49:54.309','2025-11-08T18:51:14.699'),('98','2025-11-09T00:01:14.333','2026-01-05T09:34:52.467')],'259377017':[('97','2025-09-15T04:10:57.977','2025-11-08T18:51:50.922'),('98','2025-11-09T00:01:50.789','2026-01-05T09:34:27.894')]}
# Tie the date labels to the exact original retained FITS, not an external timestamp assumption.
for t,archive,sha in [('231717326','public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),('259377017','public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')]:
 assert H((p/archive).read_bytes())==sha
 actual=[]
 with zipfile.ZipFile(p/archive) as z:
  for n in z.namelist():
   if not n.startswith('terminal-output/custody/fits/') or not n.endswith('.fits'):continue
   b=z.read(n);assert H(b)==Path(n).stem;hdr={}
   for pos in range(0,min(len(b),28800),80):
    card=b[pos:pos+80].decode('ascii');k=card[:8].strip()
    if k=='END':break
    if k in ('TICID','SECTOR','DATE-OBS','DATE-END'):
     v=card[10:].lstrip();hdr[k]=v.split("'",2)[1] if v.startswith("'") else v.split('/',1)[0].strip()
   assert hdr['TICID']==t;actual.append((hdr['SECTOR'],hdr['DATE-OBS'],hdr['DATE-END']))
 assert sorted(actual)==sorted(epochs[t])

result={'scope':'PUBLIC_AUTHENTICATED_TIC_DR2_DR3_TWO_TARGET_BARYCENTRIC_LOCATOR_ONLY','request_count':6,'http_success_count':6,'protected_access':False,'photometry_downloads':0,'raw_response_sha256':pins,'qualified_independent_nulls':0,'fap':None,'fpp':None,'nfpp':None,'cases':{}}
params=['ra','dec','parallax','pmra','pmdec']
for t,sid in ids.items():
 line=next(x for x in tic['data'] if str(x['ID'])==t);b=next(x for x in br if x['dr2_source_id']==sid);g=next(x for x in ga if x['source_id']==b['dr3_source_id']);l=loc[t]['locators'][0]
 assert float(l['RA_OBJ'])==line['ra'] and float(l['DEC_OBJ'])==line['dec'] and float(l['PMRA'])==line['pmRA'] and float(l['PMDEC'])==line['pmDEC']
 assert int(g['astrometric_params_solved'])==31 and float(g['ref_epoch'])==2016 and b['proper_motion_propogation']=='1'
 E=np.array([float(g[x+'_error']) for x in params]);assert np.isfinite(E).all() and (E>0).all();corr=np.eye(5)
 for i in range(5):
  for j in range(i+1,5):corr[i,j]=corr[j,i]=float(g[f'{params[i]}_{params[j]}_corr'])
 assert (abs(corr)<=1).all();C=np.outer(E,E)*corr;ev=np.linalg.eigvalsh(C);assert ev[0]>0
 ra,dec=map(math.radians,[float(g['ra']),float(g['dec'])]);plx,pmra,pmdec=map(float,[g['parallax'],g['pmra'],g['pmdec']]);rv=float(g['radial_velocity']) if g['radial_velocity'] else 0.;pred=[]
 for sector,start,end in epochs[t]:
  u=dt.datetime.fromisoformat(start);v=dt.datetime.fromisoformat(end);mid=u+(v-u)/2;year=2000+(mid-dt.datetime(2000,1,1,12)).total_seconds()/(365.25*86400);delta=year-float(g['ref_epoch']);r,J=jac(ra,dec,plx,pmra,pmdec,rv,delta,1.);_,J2=jac(ra,dec,plx,pmra,pmdec,rv,delta,.5);cov=J2@C@J2.T;vals=np.linalg.eigvalsh(cov);assert vals[0]>0;aa,dd=map(math.degrees,ang(r));r0=triad(ra,dec)[0];sep=math.degrees(math.atan2(float(np.linalg.norm(np.cross(r0,r))),float(r0@r)))*3600
  pred.append({'sector':int(sector),'UTC_midpoint':mid.isoformat(),'approx_Julian_year_not_TCB_conversion':year,'barycentric_RA_deg':aa,'barycentric_Dec_deg':dd,'motion_since_Gaia_epoch_arcsec':sep,'conditional_position_covariance_mas2':cov.tolist(),'conditional_sigma_axes_mas':np.sqrt(vals).tolist(),'jacobian_step_halving_max_abs_difference':float(np.max(abs(J-J2))),'parallax_mas_not_projected_to_spacecraft':plx})
 result['cases'][t]={'TIC_DR2_source_id':sid,'DR3_bridge_candidate_id':g['source_id'],'bridge_row_count_per_DR2':1,'reverse_bridge_row_count_per_DR3':1,'bridge_angular_distance_mas':float(b['angular_distance']),'bridge_G_difference_mag':float(b['magnitude_difference']),'bridge_proper_motion_applied':True,'TIC_exact_locator_matches_LC':True,'DR3_parameters':g,'covariance_parameter_order':params,'gaia_covariance_mas_related_units':C.tolist(),'covariance_eigenvalues':ev.tolist(),'radial_velocity_status':'MEASURED_CONDITIONAL_FIXED_FOR_COVARIANCE' if g['radial_velocity'] else 'UNKNOWN_CONDITIONAL_ZERO_RADIAL_MOTION_NOT_A_MEASUREMENT','barycentric_predictions':pred,'spatial_vetting':'INCOMPLETE_NO_NEIGHBOUR_APERTURE_PRF_EVIDENCE_OR_SPACECRAFT_PARALLAX_PROJECTION'}
print(json.dumps(result,indent=2,sort_keys=True,allow_nan=False))
