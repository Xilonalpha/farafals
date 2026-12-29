"""Reconcile official public TESS DV images for two previously examined regressions.
Not Hunter FAP, FPP/NFPP, independent photometry, or an automatic source exclusion.
The file hashes bind this narrowly scoped audit; no protected roster is read.
"""
from pathlib import Path
import hashlib, json, math, sys, zipfile, re
from xml.etree import ElementTree as ET
root=Path(sys.argv[1])
folder=root/'dvr-metadata'
H=lambda b:hashlib.sha256(b).hexdigest()
files={
'residual-public-metadata.zip':'9940c749d132b7bd3b540efc3228212e113d4bf1b64eba32971ebb131194f874',
'LC_CENTROID_RESULT.json':'16319d9495c70fc914a079c201c0e045eab4e95af89f6f0ee47c971743260937',
'dvr-metadata/tesscurl_sector_97_dv.sh':'5f0ece9756c3f0463714c7e4d23dc656f402f5ab0776f282de775ccda19cd913',
'dvr-metadata/tesscurl_sector_98_dv.sh':'d3aa59de47014980f6bf95eb5933521889c9707441c3ca479945cef7185bbd73',
'dvr-metadata/tess2025258033922-s0097-s0097-0000000231717326-01067_dvr.xml':'baa9eddefcfe56a88582a4463c2917ffa455d1751b1c7d145a785f0022b38646',
'dvr-metadata/tess2025258033922-s0097-s0097-0000000259377017-01067_dvr.xml':'856ca0265c791575628ba091aadb64fb6d4b682b096aeaf3e153a583ac1ff8a0',
'dvr-metadata/tess2025312234920-s0098-s0098-0000000231717326-01084_dvr.xml':'2fd13f58e57770ffa41ecff7a4af6894c9073a752eb1aa038e864a45e6396620',
'dvr-metadata/tess2025312234920-s0098-s0098-0000000259377017-01084_dvr.xml':'5ea24b35baabcef3da53c26c1ed9aab108dd4b9ba4f57f1be397145eaa386797'}
for name,h in files.items():
 assert H((root/name).read_bytes())==h,name
n={'d':'http://www.nasa.gov/2018/TESS/DV'}
def child(e,path):
 x=e.find('/'.join('d:'+s for s in path.split('/')),n)
 assert x is not None,path
 return x
def val(e,k):return float(e.get(k))
def quantity(e,path):
 x=child(e,path); v,u=val(x,'value'),val(x,'uncertainty')
 return {'value':v,'uncertainty':u} if math.isfinite(v) and math.isfinite(u) and u>=0 else None
def point(e,path):
 x=child(e,path)
 return [val(child(x,k),'value') for k in ('column','row')]
prior=json.loads((root/'LC_CENTROID_RESULT.json').read_text())
z=zipfile.ZipFile(root/'residual-public-metadata.zip')
events=[]
for name,h in sorted(files.items()):
 if not name.endswith('.xml'):continue
 p=root/name; match=re.search(r'-s(\d{4})-s\1-(\d{16})-',p.name); assert match
 s=int(match[1]); tic=str(int(match[2])); assert tic in ('231717326','259377017') and s in (97,98)
 url=[l.split()[-1] for l in (folder/f'tesscurl_sector_{s}_dv.sh').read_text().splitlines() if l.endswith('/'+p.name) or l.endswith('product/'+p.name)]
 assert len(url)==1 and url[0].startswith('https://mast.stsci.edu/api/v0.1/Download/file/')
 b=p.read_bytes();assert b'<!DOCTYPE' not in b and b'<!ENTITY' not in b
 r=ET.fromstring(b); assert r.get('ticId')==tic and r.get('simData')=='false'
 prs=r.findall('d:planetResults',n); assert len(prs)==int(r.get('planetCandidateCount'))
 for e in prs:
  pn=int(e.get('planetNumber')); header_file=f'{tic}/s{s:04d}-s{s:04d}-tce{pn}.json'
  header_bytes=z.read(header_file); full=json.loads(header_bytes); dh=full['DV Data Header']
  assert dh['TICID']==int(tic) and dh['EXTNAME']==f'TCE_{pn}' and dh['SECTORS']==f's{s:04d}-s{s:04d}'
  assert dh['TIMESYS']=='TDB' and dh['BJDREFI']==2457000 and dh['BJDREFF']==0
  di=child(e,'differenceImageResults'); assert int(di.get('sector'))==s; assert di.get('startCadence')==r.get('startCadence') and di.get('endCadence')==r.get('endCadence')
  af=child(e,'allTransitsFit'); m={x.get('name'):{'value':val(x,'value'),'uncertainty':val(x,'uncertainty')} for x in child(af,'modelParameters')}
  for k,v in [('TPERIOD','orbitalPeriodDays'),('TDEPTH','transitDepthPpm'),('TDUR','transitDurationHours')]: assert dh[k]==m[v]['value']
  cc=child(e,'planetCandidate');assert abs(dh['MAXMES']-val(cc,'maxMultipleEventSigma'))<1e-5
  assert dh['NTRANS']==int(cc.get('observedTransitCount'))
  pix=di.findall('d:differenceImagePixelData',n); assert len(pix)==len({(x.get('ccdRow'),x.get('ccdColumn')) for x in pix})==121
  diffs=[]; units=[]
  for x in pix:
   a=quantity(x,'meanFluxInTransit'); b=quantity(x,'meanFluxOutOfTransit'); d=quantity(x,'meanFluxDifference')
   if a is None or b is None or d is None:continue
   diffs.append(abs(b['value']-a['value']-d['value']))
   units.append(abs(math.hypot(a['uncertainty'],b['uncertainty'])-d['uncertainty']))
  q=child(di,'qualityMetric')
  dxy=point(di,'differenceImageCentroid')
  rec={'tic':tic,'sector':s,'tce':pn,'official_url':url[0],'xml_sha256':h,'event_header_sha256':H(header_bytes),
   'header_primary_sector':full['DV Primary Header']['SECTOR'],'header_epoch_minus_xml_fit_seconds':(dh['TEPOCH']-m['transitEpochBtjd']['value'])*86400,
   'fit':{k:m[k] for k in ('orbitalPeriodDays','transitEpochBtjd','transitDepthPpm','transitDurationHours')},
   'suspected_eb_by_spoc':cc.get('suspectedEclipsingBinary'),'difference_image_transits':int(di.get('numberOfTransits')),
   'observed_transits_by_spoc':int(cc.get('observedTransitCount')),
   'diff_image_quality':dict(q.attrib),'difference_image_centroid_ccd_col_row':dxy,
   'difference_image_centroid_radec':[quantity(di,'differenceImageCentroid/'+k) for k in ('raDegrees','decDegrees')],
   'sector_local_tic_offset':quantity(di,'ticCentroidOffsets/skyOffset'),
   'summary_tic_offset_with_systematic':quantity(e,'centroidResults/differenceImageMotionResults/msTicCentroidOffsets/meanSkyOffset'),
   'summary_control_offset_with_systematic':quantity(e,'centroidResults/differenceImageMotionResults/msControlCentroidOffsets/meanSkyOffset'),
   'reported_pixel_count':len(pix),'finite_difference_arithmetic_pixels':len(diffs),
   'max_pixel_difference_rounding_residual':max(diffs) if diffs else None,
   'max_pixel_diagonal_error_residual':max(units) if units else None}
  if tic=='231717326':
   pr=next(x for x in prior['sectors'] if x['sector']==s)
   rec['conditional_gaia_nominal_geometry_not_source_exclusion']={'distance_to_target_pixels':math.dist(dxy,pr['conditional_target_raw_pixel']),'distance_to_neighbour_pixels':math.dist(dxy,pr['conditional_neighbor_raw_pixel'])}
  events.append(rec)
assert len(events)==8 and len({(x['tic'],x['sector'],x['tce']) for x in events})==8
print(json.dumps({'scope':'OFFICIAL_EVENT_SPECIFIC_DV_IMAGES_SAME_OBSERVATIONS_NOT_HUNTER_FAP_NOT_FPP_NOT_INDEPENDENT','source_sha256':files,'events':events,'no_source_exclusion':True,'no_new_raw_photometry':True,'protected_access':False,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2,allow_nan=False))
