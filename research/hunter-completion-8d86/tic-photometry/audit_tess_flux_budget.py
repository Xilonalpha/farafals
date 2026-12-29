"""Only exact published TIC v8.2 photometry and conserved aperture/SAP evidence.
Physical possibility under nominal assumptions, not source exclusion or probability."""
import json,hashlib,math,sys,csv
from pathlib import Path
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'tic-photometry'
pins={'tic-photometry/TIC82-target.tsv':'43ccfeeb5bfeac26112621defb0f54c929a08cb6565ad7de0cae11bde45e868f',
'tic-photometry/TIC82-neighbor.tsv':'5a3f76c35136a3b6bf9aa0ede9259714e303caa5f3a77f1e5d9fc0d9d59b0b46',
'tic-photometry/TIC82.tsv':'0fa4274f61ced265ea8e002f4e70b00d81870efb264d1111e7357c3e031248e9',
'SAP_DEPTH_RESULT.json':'d67e7b3984aae8da10fc0865eadafd82b0d3a008d3fcd614ebd4ec439b397e5b','FIELD_BRIDGE_RESULT.json':'6c66afcee9c6b42a17d8178e6ce338e17969f7c536d0c79de0d8e8aa7069e207',
'FIELD_RESULT.json':'a32584da4f89110448b397367821040ec20382b3e13a4b193553cfd09e3d8653','dvr-metadata/SPOC_DVR_RESULT.json':'3b378828ab1a34d881fde166b70c8284c942e62f99bcd3badb72854ca74fded3','TIC_HTTP.body':'87612b3c1a566493ca1d3ca3d3cab08190ca2693afede56ccd0b338d2c914ee2'}
for name,h in pins.items():assert H((p/name).read_bytes())==h,name
def parse(f):
 assert (d/(f+'.status')).read_text().strip()=='200'
 text=(d/(f+'.tsv')).read_text();assert '#Name: IV/39/tic82' in text and 'TESS Input Catalog version 8.2' in text
 records=[x for x in text.splitlines() if x.strip() and not x.startswith('#')]
 assert len(records)==4
 cols=records[0].split('\t');decl=records[1].split('\t');assert cols[:6]==['TIC','GAIA','Tmag','e_Tmag','Gmag','e_Gmag'] and decl[2:6]==['mag']*4
 data=dict(zip(cols,map(str.strip,records[3].split('\t'))));assert data['TIC'].isdigit() and data['GAIA'].isdigit() and data['m_TIC']==''
 return data
t=parse('TIC82-target');n=parse('TIC82-neighbor');assert (t['TIC'],t['GAIA'])==('231717326','4771907132001531392') and (n['TIC'],n['GAIA'])==('231717328','4771907132001529216')
mast=next(x for x in json.loads((p/'TIC_HTTP.body').read_text())['data'] if x['ID']==231717326)
assert mast['GAIA']==t['GAIA'] and abs(float(t['Tmag'])-mast['Tmag'])<=.0005
assert abs(float(t['RAJ2000'])-mast['ra'])<1e-10 and abs(float(t['DEJ2000'])-mast['dec'])<1e-10
bridge=json.loads((p/'FIELD_BRIDGE_RESULT.json').read_text())['neighbor_4771907132001529216'];assert len(bridge)==1 and bridge[0]['dr2_source_id']==n['GAIA'] and bridge[0]['dr3_source_id']==n['GAIA'] and bridge[0]['proper_motion_propogation']=='1'
geo=json.loads((p/'FIELD_RESULT.json').read_text())['cases'][t['TIC']];nei=next(x for x in geo['rows'] if x['source_id']==n['GAIA']);target=next(x for x in geo['rows'] if x['source_id']==t['GAIA']);assert target['is_target'] and not nei['is_target']
dm=float(n['Tmag'])-float(t['Tmag']);r=10**(-.4*dm)
# Formal catalog uncertainties are not independently validated; display rectangular
# perturbations only, separately from an illustrative +/-0.1 mag each systematic sensitivity.
formal=float(t['e_Tmag'])+float(n['e_Tmag']);formal_range=[10**(-.4*(dm+formal)),10**(-.4*(dm-formal))]
illustrative_range=[10**(-.4*(dm+.2)),10**(-.4*(dm-.2))]
prev=json.loads((p/'SAP_DEPTH_RESULT.json').read_text());events=json.loads((p/'dvr-metadata/SPOC_DVR_RESULT.json').read_text())['events'];out=[]
for s in prev['sectors']:
 C=s['CROWDSAP'];fT=s['FLFRCSAP'];sector=s['sector'];assert 0<C<=1 and 0<fT<=1
 e=next(y for y in events if y['tic']=='231717326' and y['sector']==sector and y['tce']==1)
 # SAP denominator F_ap=F_target_total*fT/C, conditional on nominal
 # CROWDSAP and FLFRCSAP representing the same baseline. For a neighbor
 # total flux ratio r and capture fN, eclipse intrinsic depth dN,
 # measured SAP fractional loss = C*r*fN*dN/fT; 0<=fN,dN<=1.
 # Official PDCSAP depth is separate and not multiplied by an extra dilution correction.
 observed=s['median_depth_ppm']['SAP_FLUX']/1e6
 required=observed*fT/(C*r)
 # maximum possible SAP fractional loss under nominal values, unit aperture and complete eclipse.
 cap=C*r/fT
 geom=e['conditional_gaia_nominal_geometry_not_source_exclusion']
 out.append({'sector':sector,'original_fits_sha256':s['fits_sha256'],'CROWDSAP':C,'FLFRCSAP':fT,'local_SAP_median_depth_ppm':s['median_depth_ppm']['SAP_FLUX'],'local_PDCSAP_median_depth_ppm_separate':s['median_depth_ppm']['PDCSAP_FLUX'],'official_physical_fit_depth_ppm_separate':e['fit']['transitDepthPpm']['value'],'nominal_max_SAP_depth_ppm_if_all_neighbour_flux_and_total_eclipse':cap*1e6,'required_neighbour_capture_times_intrinsic_eclipse_nominal':required,'required_product_formal_rectangular_perturbation_only':[observed*fT/(C*formal_range[1]),observed*fT/(C*formal_range[0])],'required_product_illustrative_0p1mag_each_not_confidence_interval':[observed*fT/(C*illustrative_range[1]),observed*fT/(C*illustrative_range[0])],'geometry':geom,'official_systematic_inflated_TIC_offset':e['summary_tic_offset_with_systematic'],'neighbor_nominal_aperture_pixel':next(g['nominal_optimal_pixel'] for g in nei['memberships'] if g['sector']==sector),'no_source_exclusion':True})
print(json.dumps({'scope':'CONDITIONAL_TESS_BAND_FLUX_BUDGET_NOT_FPP_NOT_NFPP_NOT_SOURCE_EXCLUSION','input_sha256':pins,'public_target':t,'public_neighbor':n,'Tmag_delta_neighbor_minus_target':dm,'nominal_total_TESS_flux_ratio':r,'nominal_DR3_G_flux_ratio_not_TESS':nei['gaia_G_flux_ratio_to_target'],'formal_catalog_rectangular_perturbation_not_confidence_interval':formal_range,'illustrative_0p1mag_each_not_confidence_interval':illustrative_range,'sectors':out,'new_photometry':False,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2,allow_nan=False))
