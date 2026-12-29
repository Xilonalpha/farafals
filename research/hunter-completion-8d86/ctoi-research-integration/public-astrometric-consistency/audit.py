#!/usr/bin/env python3
"""Catalog-wide public metadata geometry; not source identity certification."""
from pathlib import Path
import math,csv,hashlib,json,collections,itertools
import numpy as np
from scipy.spatial import cKDTree
d=Path(__file__).resolve().parent
sha=lambda b:hashlib.sha256(b).hexdigest()
plan=json.loads((d/'PLAN.json').read_text())
tables={}
def fnum(v):
    try:
        x=float(v); return x if math.isfinite(x) else None
    except (ValueError,TypeError):return None
def vector(ra,dec):
    ra,dec=map(math.radians,(ra,dec))
    return np.array([math.cos(dec)*math.cos(ra),math.cos(dec)*math.sin(ra),math.sin(dec)])
def separation(a,b):return math.degrees(2*math.asin(min(1,float(np.linalg.norm(a-b))/2)))*3600
stars=collections.defaultdict(list)
for tag,filename in [('CTOI','ctois.csv'),('TOI','tois.csv')]:
    p=d.parent/filename
    assert sha(p.read_bytes())==plan['source_sha256'][tag]
    records=list(csv.DictReader(p.open()))
    tables[tag]=len(records)
    for r in records:
        tic=int(r['TIC ID'])
        ra,dec,pmra,pmdec,epmra,epmdec=[fnum(r[k]) for k in ('RA','Dec','PM RA (mas/yr)','PM Dec (mas/yr)','PM RA err (mas/yr)','PM Dec err (mas/yr)')]
        valid=ra is not None and dec is not None and 0<=ra<360 and -90<=dec<=90
        stars[tic].append((tag,vector(ra,dec) if valid else None,pmra,pmdec,epmra,epmdec))
bins=plan['angular_bins_arcsec']
def counts(xs):return {str(z):sum(x<=z for x in xs) for z in bins}
r={'source_rows':tables,'hosts':len(stars),'both_catalogues':0,'all_rows_valid_position':0,'all_rows_finite_pm':0,'all_rows_positive_pm_uncertainties':0,'within_host_multiple_distinct_positions':0,'different_host_close_pairs':{},'cross_catalogue_max_sep_arcsec':[]}
pos=[]; pos_tic=[]; max_internal=[]; any_distinct=set()
for tic,rows in sorted(stars.items()):
    coords=[x[1] for x in rows if x[1] is not None]
    r['all_rows_valid_position']+=len(coords)==len(rows)
    r['all_rows_finite_pm']+=all(x[2] is not None and x[3] is not None for x in rows)
    r['all_rows_positive_pm_uncertainties']+=all(x[4] is not None and x[5] is not None and x[4]>0 and x[5]>0 for x in rows)
    if len(coords)>1:
        mi=max(separation(a,b) for a,b in itertools.combinations(coords,2))
        max_internal.append(mi)
        if mi>0:any_distinct.add(tic)
    if len({x[0] for x in rows})==2:
        r['both_catalogues']+=1
        pairs=[separation(x[1],y[1]) for x in rows for y in rows if x[0]=='CTOI' and y[0]=='TOI' and x[1] is not None and y[1] is not None]
        if pairs:r['cross_catalogue_max_sep_arcsec'].append(max(pairs))
    # Retain ALL distinct public catalog positions, never choose one post hoc.
    seen=set()
    for c in coords:
        key=tuple(c.tolist())
        if key not in seen:pos.append(c);pos_tic.append(tic);seen.add(key)
r['within_host_multiple_distinct_positions']=len(any_distinct)
r['within_host_max_sep_arcsec']=max(max_internal,default=0)
r['within_host_multirecord_max_separation_cumulative']=counts(max_internal)
r['cross_catalogue_comparable_hosts']=len(r['cross_catalogue_max_sep_arcsec'])
r['cross_catalogue_max_separation_cumulative']=counts(r.pop('cross_catalogue_max_sep_arcsec'))
r['unique_positions_per_host_total']=len(pos)
pairmins={}
for i,j in cKDTree(np.array(pos)).query_pairs(2*math.sin(math.radians(max(bins)/3600)/2)):
    x,y=pos_tic[i],pos_tic[j]
    if x==y:continue
    k=tuple(sorted((x,y)));dist=separation(pos[i],pos[j]);pairmins[k]=min(pairmins.get(k,math.inf),dist)
r['different_host_close_pairs_cumulative']=counts(list(pairmins.values()))
r['different_host_close_hosts_cumulative']={str(z):len({x for k,xs in pairmins.items() if xs<=z for x in k}) for z in bins}
r['different_host_position_equals_exactly']=sum(x==0 for x in pairmins.values())
r['valid_astrometric_full_covariance_rows']=0
r['source_identity_certification_count']=0
r['aperture_contamination_certification_count']=0
r['protected_access']=False
r['scope']='Geometry only, not a match, source independence, target exclusion, or FAP. No known CSV coordinate reference epoch/covariance transfer.'
print(json.dumps(r,sort_keys=True,indent=2,allow_nan=False))
