"""Verify already retained public source metadata and exact FITS primary headers. No provider queries."""
from pathlib import Path
from decimal import Decimal as D
import hashlib,zipfile,json,collections,re,struct,sys,math
p=Path(sys.argv[1]);H=lambda b:hashlib.sha256(b).hexdigest();meta=p/'residual-public-metadata.zip';assert H(meta.read_bytes())=='9940c749d132b7bd3b540efc3228212e113d4bf1b64eba32971ebb131194f874'
source=p/'HunterExoMast.kt';assert H(source.read_bytes())=='4fb5cf5f85cb928af79666da7f7e37f25ba61f3a82378b81932a3813c3dc2e04'
assert 'val header = JSONObject(body).getJSONObject("DV Data Header")' in source.read_text()
inputs=[('231717326','public-terminal-231717326-52347294161.zip','cec3f599f28d527463127e935f89907997e77f823d65b83a046ec22ea2673a32'),('259377017','public-terminal-259377017-52355857752.zip','4bf4a64596436808c388661d3135554506e96690c2e037f8b955f7fdbf933675')]
# FITS primary HDU has zero axes (verified); its checksum covers the primary header only.
def primary(b):
 c={};end=None
 for i in range(0,min(len(b),28800),80):
  card=b[i:i+80].decode('ascii');k=card[:8].strip()
  if k=='END':end=((i+80+2879)//2880)*2880;break
  if card[8:10]!='= ':continue
  q=card[10:].lstrip();v=(q.split("'",2)[1].strip() if q.startswith("'") else q.split('/',1)[0].strip());assert k not in c;c[k]=v
 assert end is not None and c['NAXIS']=='0' and c['SIMPLE']=='T' and 'CHECKSUM' in c
 total=sum(x[0] for x in struct.iter_unpack('>I',b[:end]))
 while total>>32:total=(total&0xffffffff)+(total>>32)
 assert total==0xffffffff
 return c

def as_float32(n):return struct.pack('>f',float(n))
result={'scope':'EXACT_RETAINED_PUBLIC_EVENT_METADATA_AND_PRIMARY_FITS_COORDINATE_LOCATOR_NOT_SPATIAL_VETTING','event_parser_source_sha256':H(source.read_bytes()),'metadata_sha256':H(meta.read_bytes()),'protected_access':False,'new_provider_requests':0,'physical_source_uncertainty_propagated':False,'certified_nulls':0,'fap':None,'cases':{}}
with zipfile.ZipFile(meta) as m:
 for t,fn,h in inputs:
  f=p/fn;assert H(f.read_bytes())==h;pre=t+'/'
  man=json.loads(m.read(pre+'input-manifest.json'));rows={r['name']:r for r in man['source_rows']};assert len(rows)==len(man['source_rows'])
  with zipfile.ZipFile(f) as z:
   assert z.read('public-fixture/input-manifest.json')==m.read(pre+'input-manifest.json')
   headers=[]
   for name,row in rows.items():
    if not name.endswith('.fits'):continue
    b=z.read('terminal-output/custody/fits/'+row['sha256']+'.fits');assert H(b)==row['sha256'] and len(b)==row['bytes'];q=primary(b);assert int(q['TICID'])==int(t) and q['RADESYS']=='ICRS' and q['TICVER']=='8.2' and 0<=D(q['RA_OBJ'])<360 and -90<=D(q['DEC_OBJ'])<=90
    headers.append({k:q[k] for k in ['TICID','SECTOR','RADESYS','RA_OBJ','DEC_OBJ','PMRA','PMDEC','PMTOTAL','EQUINOX','TICVER']})
   assert len(headers)==2 and {int(x['SECTOR']) for x in headers}=={97,98};a=headers[0];b=headers[1];assert all(a[k]==b[k] for k in a if k!='SECTOR')
   lst=json.loads(m.read(pre+'list.json'))['TCE'];assert len(lst)==len(set(lst))==man['known_tce_count']
   out=[];primary_json=set();spans=collections.Counter();coords=collections.Counter()
   for ref in lst:
    match=re.fullmatch(r'(s\d{4}-s\d{4}):TCE_(\d+)',ref);assert match;span,num=match.groups();lo,hi=map(int,[span[1:5],span[7:11]]);assert 0<lo<=hi
    n=span+'-tce'+num+'.json';raw=m.read(pre+n);assert H(raw)==rows[n]['sha256'] and len(raw)==rows[n]['bytes'];x=json.loads(raw,parse_float=D);P=x['DV Primary Header'];Dheader=x['DV Data Header'];R=x['DV Data'];primary_json.add(H(json.dumps(P,sort_keys=True,default=str).encode()));
    # Replicate only actual parser's explicit event/header identity predicates and independent row identity.
    assert Dheader['TICID']==int(t) and Dheader['EXTNAME']=='TCE_'+num and Dheader['SECTORS']==span and Dheader['SIMDATA']=='0' and Dheader['TIMESYS']=='TDB' and Dheader['TIMEUNIT']=='d' and Dheader['TIMEREF']=='SOLARSYSTEM' and Dheader['BJDREFI']==2457000 and Dheader['BJDREFF']==0
    assert R['TICID']==int(t) and R['EXTNAME']=='TCE_'+num and R['SECTORS']==span
    assert P['TICID']==int(t) and P['RADESYS']==Dheader['RADESYS']==a['RADESYS'] and D(P['EQUINOX'])==D(Dheader['EQUINOX'])==D(a['EQUINOX'])
    primary_lc_equal=all(D(P[k])==D(a[k]) for k in ['RA_OBJ','DEC_OBJ']);assert primary_lc_equal
    coord_equal=all(D(Dheader[k])==D(a[k]) for k in ['RA_OBJ','DEC_OBJ'])
    ra1,dec1,ra2,dec2=map(math.radians,map(float,[Dheader['RA_OBJ'],Dheader['DEC_OBJ'],a['RA_OBJ'],a['DEC_OBJ']]))
    hav=math.sin((dec1-dec2)/2)**2+math.cos(dec1)*math.cos(dec2)*math.sin((ra1-ra2)/2)**2
    separation=math.degrees(2*math.asin(math.sqrt(max(0,min(1,hav)))))*3600
    # PMRA/PMDEC are declared R4 in SPOC LC primary spec; compare same IEEE-754 single precision, not an arbitrary matching tolerance.
    pm_equal=all(as_float32(P[k])==as_float32(a[k]) for k in ['PMRA','PMDEC']);assert pm_equal
    contains=lo<=int(P['SECTOR'])<=hi;spans['primary_sector_inside' if contains else 'primary_sector_outside']+=1;coords['primary_locator_matches_LC_exactly']+=primary_lc_equal;coords['event_header_locator_matches_LC_exactly']+=coord_equal;coords['PMRA_PMDEC_binary32_agreement']+=pm_equal
    out.append({'event':ref,'primary_displayed_sector':int(P['SECTOR']),'primary_sector_in_requested_span':contains,'event_specific_header_and_row_identity_verified':True,'event_coordinate_exact_match':coord_equal,'event_coordinate_separation_arcsec':separation,'event_RA_OBJ':str(Dheader['RA_OBJ']),'event_DEC_OBJ':str(Dheader['DEC_OBJ']),'source_sha256':H(raw)})
   result['cases'][t]={'events':len(lst),'primary_header_distinct_payloads':len(primary_json),'sector_assertions':dict(spans),'coordinate_assertions':dict(coords),'lc_primary_checksums_valid':2,'locators':headers,'event_rows':out,'reference_epoch_for_proper_motion':None,'astrometric_covariance':None,'eligibility':'HEADER_LOCATOR_ONLY_NO_INDEPENDENT_GAIA_NEIGHBOUR_OR_SOURCE_VETTING'}
assert sum(v['events'] for v in result['cases'].values())==31
assert sum(v['coordinate_assertions']['event_header_locator_matches_LC_exactly'] for v in result['cases'].values())==28
print(json.dumps(result,indent=2,sort_keys=True,allow_nan=False))
