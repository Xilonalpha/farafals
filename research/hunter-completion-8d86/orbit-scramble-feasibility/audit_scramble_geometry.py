"""Geometry-only feasibility test; not a new null generator or calibration."""
import ast,hashlib,itertools,json,math,sys,zipfile
from pathlib import Path
import numpy as np
p=Path(sys.argv[1]); H=lambda b:hashlib.sha256(b).hexdigest()
d=p/'nemesis-feasibility'
assert H((d/'PLAN.json').read_bytes())=='09207f651b19f3b762ede0fc5a4a56bd270265ee43e72e0638c16d458c2d62a0'
source=d/'pipeline.py';assert H(source.read_bytes())=='932628d258be5966ed9547194887fc60b7cd980f834fdffe00ef3456b8ac3857'
st=ast.parse(source.read_text()); funcs=['TESS_Sector_observation_check','scramble_hdu_orbits']
ns={};exec(compile(ast.Module(body=[x for x in st.body if isinstance(x,ast.FunctionDef) and x.name in funcs],type_ignores=[]),'pinned_nemesis','exec'),ns)
unavailable=[]
for sec in (97,98):
 try:ns[funcs[0]](SectorNum=sec)
 except ValueError:unavailable.append(sec)
assert unavailable==[97,98]
# Counterexample to universal null removal: original code, explicitly synthetic flux,
# two equal orbit blocks shifted by an integer multiple of an injected period.
# Substitute exact toy boundaries only; the original scramble function is unchanged.
ns[funcs[0]]=lambda SectorNum:(0,9.875,20,29.875)
t=np.r_[np.arange(80)/8,20+np.arange(80)/8];box=(np.abs(((t-0.5+1.25)%2.5)-1.25)<.2)
class Mock:
 def __init__(self):self.data={'TIME':t,'FLUX':(1-.01*box).astype('float32')[:,None,None],'FLUX_ERR':np.ones((len(t),1,1),dtype='float32')}
mock=Mock();before=mock.data['FLUX'].copy();ns[funcs[1]]([None,mock],10,False);assert np.array_equal(before,mock.data['FLUX'])
# Actual official orbit spans Table 1, DR132/DR134. Cadence bounds identify
# spacecraft-time membership without conflating target-specific barycentric timestamps.
ranges={97:[(1948463,1957974),(1958126,1967822),(1967973,1978054),(1978206,1987797)],
        98:[(1987948,1998244),(1998396,2008387),(2008538,2018974),(2019126,2029279)]}
src=p/'audit_sap_depth.py';assert H(src.read_bytes())=='0dfc03840cc9848a7ad7a39a22b9263382cbe3583ff48532fda9f3940166a505';mod=ast.parse(src.read_text());exec(compile(ast.Module(body=[x for x in mod.body if isinstance(x,ast.FunctionDef) and x.name=='hdus'],type_ignores=[]),'hdus','exec'))
dv=p/'dvr-metadata/SPOC_DVR_RESULT.json';assert H(dv.read_bytes())=='3b378828ab1a34d881fde166b70c8284c942e62f99bcd3badb72854ca74fded3'; events=json.loads(dv.read_text())['events']
perms=[q for q in itertools.permutations(range(4)) if all(i!=j for i,j in enumerate(q))];assert len(perms)==9
archives={'231717326':('public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),
'259377017':('public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')}
rows=[];products=[]
for tic,(name,sha) in archives.items():
 assert H((p/name).read_bytes())==sha
 with zipfile.ZipFile(p/name) as z:
  for name in z.namelist():
   if not name.endswith('.fits'):continue
   b=z.read(name);assert H(b)==Path(name).stem;h=list(hdus(b));ph,lc=h[0][0],h[1][0];sec=int(ph['SECTOR']);assert ph['TICID']==lc['TICID']==tic and lc['TIMESYS']=='TDB' and lc['BJDREFI']=='2457000' and float(lc['BJDREFF'])==0
   data=h[1][1];cols={};offset=0
   for i in range(1,int(lc['TFIELDS'])+1):
    dt={'D':'>f8','E':'>f4','J':'>i4'}[lc[f'TFORM{i}']];assert f'TSCAL{i}' not in lc and f'TZERO{i}' not in lc
    cols[lc[f'TTYPE{i}']]=(offset,dt);offset+=np.dtype(dt).itemsize
   assert offset==int(lc['NAXIS1']);x={k:np.ndarray((int(lc['NAXIS2']),),dtype=dt,buffer=data,offset=off,strides=(offset,)).astype('float64') for k,(off,dt) in cols.items() if k in ('TIME','CADENCENO','QUALITY')}
   t=x['TIME'];cad=x['CADENCENO'];good=np.isfinite(t)&(x['QUALITY']==0)
   assert np.all(np.diff(cad)>0)
   block=[np.flatnonzero((cad>=lo)&(cad<=hi)&np.isfinite(t)) for lo,hi in ranges[sec]]
   assert all(len(q)>0 for q in block);assert sum(map(len,block))==len(set(np.concatenate(block)))
   products.append({'tic':tic,'sector':sec,'fits_sha256':H(b),'finite_time_by_orbit':[len(q) for q in block],'quality_zero_by_orbit':[int(good[q].sum()) for q in block],'good_outside_official_ranges':int(good.sum()-sum(good[q].sum() for q in block))})
   for e in events:
    if e['tic']!=tic or e['sector']!=sec:continue
    P=e['fit']['orbitalPeriodDays']['value'];E=e['fit']['transitEpochBtjd']['value'];D=e['fit']['transitDurationHours']['value']/24
    with np.errstate(invalid='ignore'): on=(abs((t-E+P/2)%P-P/2)<=D/2)&np.isfinite(t)
    rr=[]
    for perm in perms:
     dest=[];donor=[]
     for i,j in enumerate(perm):
      n=min(len(block[i]),len(block[j]));dest.extend(block[i][:n]);donor.extend(block[j][:n])
     dest=np.array(dest);donor=np.array(donor);assert len(np.unique(dest))==len(dest) and len(np.unique(donor))==len(donor)
     both=good[dest]&good[donor]; actual_donor=both&on[donor]; aligned=actual_donor&on[dest]
     ns=int(actual_donor.sum());na=int(aligned.sum())
     rr.append({'permutation_destination_to_donor':[int(v+1) for v in perm],'mapped_rows':len(dest),'quality_destination_only':int((good[dest]&~good[donor]).sum()),'quality_donor_only':int((~good[dest]&good[donor]).sum()),'both_quality_zero':int(both.sum()),'donor_box_rows_both_quality_zero':ns,'aligned_box_rows':na,'aligned_fraction':na/ns if ns else None})
    rows.append({'tic':tic,'sector':sec,'tce':e['tce'],'period_days':P,'synthetic_box_original_good_rows':int((good&on).sum()),'permutations':rr})
assert len(rows)==8 and len(products)==4
print(json.dumps({'scope':'GEOMETRY_ONLY_SYNTHETIC_BOX_ON_NATIVE_TIMESTAMPS_NOT_HUNTER_SEARCH_NOT_NULL_NOT_FAP','plan_sha256':H((d/'PLAN.json').read_bytes()),'source_pipeline_sha256':H(source.read_bytes()),'source_two_orbit_unsupported_sectors':unavailable,'original_synthetic_commensurate_box_exactly_unchanged':True,'original_synthetic_box_rows':int(box.sum()),'official_ranges':ranges,'products':products,'events':rows,'no_new_photometry':True,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,allow_nan=False,indent=2))
