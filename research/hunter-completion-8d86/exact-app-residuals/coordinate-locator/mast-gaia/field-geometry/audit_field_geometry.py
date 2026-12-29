"""Reference-epoch Gaia roster and conditional barycentric APERTURE placement, not flux dilution or full contaminant vetting."""
from pathlib import Path
import hashlib,csv,json,math,sys,ast
import numpy as np
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();pins={'APERTURE_GEOMETRY.json':'d3d32281deefeba79a9136b459cf09d1664b4a857cda7e3b58d20ddfc19a4b4e','aperture_geometry.py':'71428071083119d97464ef09c8809ef01df4ebb757208559bc784a292ca7618b','audit_mast_gaia_recovery.py':'abeb60f29b332cad55bc953b6f70c2a4476022da8f74f5e04c056133c1d7f6a4','MAST_GAIA_RESULT.json':'e75a4c148a545d741ebaed3cc34058edb252f5febdae2b35280e2f7691069bb1','FIELD_231717326_COUNT.body':'f4bd5427a8719a9b15983f02af317cbc27fea393894f83d511e1e70e05219f14','FIELD_231717326_ROWS.body':'18e982c8c0bb2c40dc3f2b721f333bc36f4e8989623b8b79baf87f28940ef5eb','FIELD_259377017_COUNT.body':'48acdc44d4fffe885e419f6382df0c63b222ddf9fd01ed5df40ddac129f57346','FIELD_259377017_ROWS.body':'4c82c49273c6856b13cde299ef73fde3fcdab75ed7065c24ed70fe3138285e40'}
for n,h in pins.items():assert H((p/n).read_bytes())==h,n
# Reuse exact already verified functions, not a second geometry implementation; AST selects only function bodies.
def load_funcs(name,names):
 tree=ast.parse((p/name).read_text());g={'np':np,'math':math,'m2r':math.pi/(180*3600*1000),'Au':977792221.680789};ns=[v for v in tree.body if isinstance(v,ast.FunctionDef) and v.name in names];assert len(ns)==len(names);exec(compile(ast.Module(body=ns,type_ignores=[]),name,'exec'),g);return g
w=load_funcs('aperture_geometry.py',{'triad','model','v2p','sep'});a=load_funcs('audit_mast_gaia_recovery.py',{'triad','ang','propagate','jac'});pr=json.loads((p/'APERTURE_GEOMETRY.json').read_text())['cases'];ga=json.loads((p/'MAST_GAIA_RESULT.json').read_text())['cases'];params=['ra','dec','parallax','pmra','pmdec']
result={'scope':'REFERENCE_EPOCH_CONE_ROSTER_AND_CONDITIONAL_BARYCENTRIC_APERTURE_PLACEMENT_NOT_CONTAMINATION_VETTING','protected_access':False,'new_photometry_downloads':0,'raw_sha256':pins,'qualified_independent_nulls':0,'fap':None,'fpp':None,'nfpp':None,'cases':{}}
for tic in pr:
 for s in ['COUNT','ROWS']:assert (p/f'FIELD_{tic}_{s}.status').read_text().strip()=='200'
 count=int(next(csv.DictReader((p/f'FIELD_{tic}_COUNT.body').open()))['n']);rows=list(csv.DictReader((p/f'FIELD_{tic}_ROWS.body').open()));ids=[x['source_id'] for x in rows];assert len(rows)==len(set(ids))==count and all(x.isdigit() and int(x)<2**63 for x in ids) and list(map(int,ids))==sorted(map(int,ids))
 tgt=pr[tic]['Gaia_DR3_source_id'];g=ga[tic]['DR3_parameters'];assert next(r for r in rows if r['source_id']==tgt)==g
 center=w['triad'](float(pr[tic]['query_center_ra']),float(pr[tic]['query_center_dec']))[0];radius=float(pr[tic]['query_radius_deg']);summ={};out=[]
 for r in rows:
  sid=r['source_id'];ra,dec=map(math.radians,[float(r['ra']),float(r['dec'])]);v0=a['triad'](ra,dec)[0];distance=w['sep'](center,v0);assert distance<=radius+1e-10
  rr={'source_id':sid,'is_target':sid==tgt,'ref_epoch':r['ref_epoch'],'reference_epoch_distance_arcsec':3600*distance,'gaia_G_mag':float(r['phot_g_mean_mag']) if r['phot_g_mean_mag'] else None,'gaia_G_flux_ratio_to_target':float(r['phot_g_mean_flux'])/float(g['phot_g_mean_flux']) if r['phot_g_mean_flux'] and float(r['phot_g_mean_flux'])>0 else None,'gaia_G_flux_scope':'NOT_TESS_PASSBAND_DILUTION','astrometric_params_solved':r['astrometric_params_solved'],'radial_velocity_status':'MEASURED_CONDITIONAL_FIXED' if r['radial_velocity'] else 'UNKNOWN_CONDITIONAL_ZERO_NOT_A_MEASUREMENT','memberships':[]}
  if any(not r[x] for x in ['parallax','pmra','pmdec']):rr['status']='UNRESOLVED_MOTION_OR_PARALLAX';out.append(rr);continue
  plx,pmra,pmdec=map(float,[r['parallax'],r['pmra'],r['pmdec']]);rv=float(r['radial_velocity']) if r['radial_velocity'] else 0.;rr['status']='CONDITIONAL_NOMINAL_POSITION'
  # Retain correlation submatrix for 5 astrometric quantities of both 5- and 6-parameter solutions.
  C=None
  if all(r[x+'_error'] for x in params) and all(r[f'{params[i]}_{params[j]}_corr'] for i in range(5) for j in range(i+1,5)):
   E=np.array([float(r[x+'_error']) for x in params]);corr=np.eye(5)
   for i in range(5):
    for j in range(i+1,5):corr[i,j]=corr[j,i]=float(r[f'{params[i]}_{params[j]}_corr'])
   cand=np.outer(E,E)*corr
   if (E>0).all() and (abs(corr)<=1).all() and np.linalg.eigvalsh(cand)[0]>0:C=cand
  rr['covariance_status']='POSITIVE_DEFINITE_5_PARAMETER_SUBMATRIX' if C is not None else 'UNAVAILABLE_OR_INVALID'
  for s in pr[tic]['sectors']:
   sector=s['sector'];year=next(x['approx_Julian_year_not_TCB_conversion'] for x in ga[tic]['barycentric_predictions'] if x['sector']==sector);delta=year-float(r['ref_epoch']);vv,J=a['jac'](ra,dec,plx,pmra,pmdec,rv,delta,.5);mod=w['model'](s['WCS']);xy=w['v2p'](mod,vv);ix,iy=[int(math.floor(v+.5))-1 for v in xy];inside=0<=ix<s['width'] and 0<=iy<s['height'];opt=inside and bool(s['mask_rows'][iy][ix]&2);coll=inside and bool(s['mask_rows'][iy][ix]&1);sig=None
   if C is not None:
    eig=np.linalg.eigvalsh(J@C@J.T);assert eig[0]>0;sig=np.sqrt(eig).tolist()
   rr['memberships'].append({'sector':sector,'nominal_pixel_1based':xy.tolist(),'nominal_inside_stamp':inside,'nominal_collected_pixel':coll,'nominal_optimal_pixel':opt,'conditional_sigma_axes_mas':sig,'distance_to_nearest_pixel_boundary_pixels':min(abs(float(v)-(math.floor(float(v))+.5)) for v in xy),'scope':'CONDITIONAL_BARYCENTRIC_NO_SPACECRAFT_PARALLAX_OR_PRF_NOT_SOURCE_EXCLUSION'})
  out.append(rr)
 for sector in (97,98):
  measured=[r for r in out if r['memberships']];target=next(r for r in out if r['is_target']);assert target['memberships'] and next(x for x in target['memberships'] if x['sector']==sector)['nominal_optimal_pixel'];neighbor=[r for r in measured if not r['is_target']];opt=[r for r in neighbor if next(x for x in r['memberships'] if x['sector']==sector)['nominal_optimal_pixel']];inside=[r for r in neighbor if next(x for x in r['memberships'] if x['sector']==sector)['nominal_inside_stamp']];summ[str(sector)]={'nominal_neighbours_inside_stamp':len(inside),'nominal_neighbours_in_optimal_pixels':len(opt),'optimal_source_ids':[r['source_id'] for r in opt],'optimal_G_flux_ratios_NOT_TESS':[r['gaia_G_flux_ratio_to_target'] for r in opt],'unresolved_missing_motion_or_parallax':sum(not r['memberships'] for r in out),'brightest_known_nominal_stamp_neighbour_G_mag':min((r['gaia_G_mag'] for r in inside if r['gaia_G_mag'] is not None),default=None)}
 result['cases'][tic]={'complete_reference_epoch_cone_rows':count,'unique_source_ids':len(set(ids)),'target_row_matches_exact_prior_query':True,'nominal_propagated_sources':sum(bool(r['memberships']) for r in out),'unknown_motion_or_parallax':sum(not r['memberships'] for r in out),'valid_covariance_submatrices':sum(r.get('covariance_status')=='POSITIVE_DEFINITE_5_PARAMETER_SUBMATRIX' for r in out),'all_sources_retained':True,'no_excluded_contaminants':True,'per_sector':summ,'rows':out,'remaining_limitations':['GAIA_REFERENCE_EPOCH_CONE_NOT_OBSERVATION_EPOCH_COMPLETE','GAIA_ONLY_NO_COMPLETENESS_FOR_UNDETECTED_OR_UNRESOLVED_SOURCES','NO_TESS_PASSBAND_FLUX_MODEL','NO_PRF_WINGS_OR_OUTSIDE_STAMP_BOUND','NO_APPARENT_SPACECRAFT_PARALLAX','NO_TPF_DIFFERENCE_IMAGE_CENTROID']}
# Completely eclipsed contaminant must contribute at least the observed loss to total collected TESS light.
# This bound does not use a Gaia-to-TESS conversion and does not exclude any catalog source.
import zipfile
zpath=p/'exact-app-residual-success.zip';assert H(zpath.read_bytes())=='44c80870a5fd78a5dc51c625227742ae1be07ba5868339d0a071fa4f8ff882e0'
with zipfile.ZipFile(zpath) as z:
 n='terminal-output/231717326/custody/reviews/90/900f798c386c3b46fdfd93d6ffcbab72f1824721f22733c6d430292cb1ddbeb1.json';raw=z.read(n);assert H(raw)==Path(n).stem;diag=json.loads(raw)['diagnostic'];assert H(diag['candidateRawJson'].encode())==diag['candidateBytesSha256'];cand=json.loads(diag['candidateRawJson']);assert cand['tic']==231717326;depth=cand['depth']/1e6;assert 0<depth<1
 case=result['cases']['231717326'];both=set(case['per_sector']['97']['optimal_source_ids'])&set(case['per_sector']['98']['optimal_source_ids']);r=max((x for x in case['rows'] if x['source_id'] in both and x['gaia_G_flux_ratio_to_target'] is not None),key=lambda x:x['gaia_G_flux_ratio_to_target'])
 case['explicit_unresolved_contamination_review']={'known_TCE_local_depth_fraction':depth,'required_minimum_contaminant_fraction_of_total_captured_TESS_flux_for_complete_eclipse':depth,'required_minimum_contaminant_flux_relative_to_all_other_captured_TESS_flux':depth/(1-depth),'largest_G_flux_ratio_nominal_optimal_neighbour_both_sectors':r['source_id'],'Gaia_G_ratio_to_target_NOT_TESS':r['gaia_G_flux_ratio_to_target'],'reference_epoch_separation_arcsec':r['reference_epoch_distance_arcsec'],'membership_scope':'CONDITIONAL_NOMINAL_CENTER_NOT_CAPTURE_FRACTION','status':'UNRESOLVED_REQUIRES_TESS_BAND_AND_SOURCE_SPECIFIC_PRF'}

print(json.dumps(result,indent=2,sort_keys=True,allow_nan=False))
