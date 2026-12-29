"""Descriptive audit of eight previously bound official SPOC bootstrap distributions.
These are not Hunter's null laws, probabilities, or independent control units."""
import hashlib,json,math,sys,xml.etree.ElementTree as ET
from pathlib import Path
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();d=p/'dvr-metadata'
ref=d/'SPOC_DVR_RESULT.json';assert H(ref.read_bytes())=='3b378828ab1a34d881fde166b70c8284c942e62f99bcd3badb72854ca74fded3'
events=json.loads(ref.read_bytes())['events'];assert len(events)==8
n={'d':'http://www.nasa.gov/2018/TESS/DV'}
normal_7p1=.5*math.erfc(7.1/math.sqrt(2))
rows=[]
for event in events:
 name=event['official_url'].split('/')[-1]; f=d/name; raw=f.read_bytes();assert H(raw)==event['xml_sha256'] and b'<!DOCTYPE' not in raw and b'<!ENTITY' not in raw
 root=ET.fromstring(raw);assert root.get('ticId')==event['tic'] and root.get('simData')=='false'
 e=next(x for x in root.findall('d:planetResults',n) if int(x.get('planetNumber'))==event['tce'])
 assert int(e.find('d:differenceImageResults',n).get('sector'))==event['sector']
 b=e.find('d:bootstrapResults',n);h=b.find('d:histogram',n)
 x=list(map(float,h.find('d:statistics',n).text.split()));w=list(map(float,h.find('d:probabilities',n).text.split()))
 assert len(x)==len(w)>1 and all(math.isfinite(z) for z in x+w) and all(z>=0 for z in w) and all(a<c for a,c in zip(x,x[1:]))
 s=math.fsum(w);assert abs(s-1)<1e-6 # stored masses have printed precision, retain original total
 v=[j/s for j in w];mean=math.fsum(a*b for a,b in zip(x,v));sd=math.sqrt(math.fsum((a-mean)**2*b for a,b in zip(x,v)))
 skew=math.fsum(((a-mean)/sd)**3*b for a,b in zip(x,v))
 excess=math.fsum(((a-mean)/sd)**4*b for a,b in zip(x,v))-3
 lo=min(a for a,b in zip(x,w) if b>0);hi=max(a for a,b in zip(x,w) if b>0)
 thr=float(b.get('bootstrapThresholdForDesiredPfa'));mes=float(e.find('d:planetCandidate',n).get('maxMultipleEventSigma'));m_meta=float(b.get('mesMean'));sd_meta=float(b.get('mesStd'))
 mass=lambda threshold:math.fsum(b for a,b in zip(x,v) if a>=threshold)
 # For histogram bin-center tail totals, also give adjacent-bin midpoint
 # ambiguity band as an illustrative discretization enclosure, not a confidence interval.
 # Interior bin edges are midpoints of adjacent stored centers.
 edges=[x[0]-(x[1]-x[0])/2]+[(a+c)/2 for a,c in zip(x,x[1:])]+[x[-1]+(x[-1]-x[-2])/2]
 def bin_tail_band(t):
  return [math.fsum(q for a,q in zip(edges[:-1],v) if a>=t),math.fsum(q for a,q in zip(edges[1:],v) if a>=t)]
 row={'tic':event['tic'],'sector':event['sector'],'tce':event['tce'],'source_xml_sha256':H(raw),'official_bootstrap_transit_count':float(b.get('transitCount')),
 'histogram_bins':len(x),'positive_weight_bins':sum(a>0 for a in w),'stored_weight_sum':s,'weighted_bin_center_mean':mean,'weighted_bin_center_sd':sd,'weighted_bin_center_skew':skew,'weighted_bin_center_excess_kurtosis':excess,
 'official_mesMean_field':m_meta,'official_mesStd_field':sd_meta,'direct_histogram_mean_minus_field':mean-m_meta,'direct_histogram_sd_minus_field':sd-sd_meta,
 'official_bootstrap_threshold_for_desired_Pfa':thr,'standard_normal_7p1_tail_reference':normal_7p1,'stored_histogram_mass_centers_at_or_above_7p1':mass(7.1),'ratio_of_histogram_mass_to_standard_normal_7p1_tail_descriptive':mass(7.1)/normal_7p1,
 'midpoint_bin_ambiguity_band_at_7p1_not_statistical_interval':bin_tail_band(7.1),
 'stored_histogram_mass_centers_at_or_above_official_threshold':mass(thr),'midpoint_bin_ambiguity_band_at_official_threshold_not_statistical_interval':bin_tail_band(thr),
 'min_max_positive_histogram_support':[lo,hi],'official_observed_MAXMES':mes,'observed_MAXMES_above_stored_positive_support':mes>hi,'official_significance_field_raw_string_only_not_Hunter':b.get('significance'),
 'official_significance_reported_as_numeric_zero_not_proof_of_zero_probability':float(b.get('significance'))==0,'calibration_eligible_for_Hunter':False}
 rows.append(row)
assert len(rows)==len({(r['tic'],r['sector'],r['tce']) for r in rows})==8
print(json.dumps({'scope':'RETROSPECTIVE_OFFICIAL_EVENT_SPECIFIC_SPOC_BOOTSTRAP_HISTOGRAMS_NOT_HUNTER_NULL_LAW','input_event_binding_sha256':H(ref.read_bytes()),'all_eight_previously_bound_events':rows,'new_photometry':False,'protected_access':False,'no_transfer_of_official_significance':True,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,allow_nan=False,indent=2))
