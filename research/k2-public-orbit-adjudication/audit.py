import collections,csv,gzip,hashlib,io,json,re,decimal,pathlib,sys
p=pathlib.Path(__file__).resolve().parent
def read(path,sha):
 b=path.read_bytes();assert hashlib.sha256(b).hexdigest()==sha;return b
plan=json.loads((p/'PLAN.json').read_bytes())
rows=lambda b:list(csv.DictReader(io.StringIO(b.decode())))
n=int(rows(read(p/'COUNT.csv',plan['count_sha256']))[0]['n'])
r=rows(read(p/'ROWS.csv',plan['rows_sha256']));assert len(r)==n and len({tuple(x.values())for x in r})==n
def ident(s,prefix=''):
 if not s:return None
 m=re.fullmatch(prefix+r'([1-9][0-9]*)',s.strip(),re.I)
 if not m:return None
 return int(m[1])
def num(s):
 try:
  x=decimal.Decimal(s);return x if x.is_finite() else None
 except decimal.InvalidOperation:return None
def geometry(x):
 p,e,d=map(num,(x['pl_orbper'],x['pl_tranmid'],x['pl_trandur']))
 return p is not None and p>0 and e is not None and e>0 and d is not None and d>0
def err(x):
 a,b,c,d=map(num,(x['pl_orbpererr1'],x['pl_orbpererr2'],x['pl_tranmiderr1'],x['pl_tranmiderr2']))
 return all(y is not None for y in (a,b,c,d)) and a>0>b and c>0>d
def TIC(s):return ident(s,r'TIC\s+')
def EPIC(s):return ident(s,r'EPIC\s+')
byplanet=collections.defaultdict(list)
for x in r:
 assert x['pl_name'] and x['default_flag'] in ('0','1')
 assert x['disposition'] in ('CONFIRMED','CANDIDATE','FALSE POSITIVE','REFUTED')
 byplanet[x['pl_name']].append(x)
defs={}
for k,g in byplanet.items():
 dd=[x for x in g if x['default_flag']=='1'];assert len(dd)==1;defs[k]=dd[0]
# Avoid reading any partition other than exact hash-bound reference file.
refs={};alias_owners=collections.defaultdict(set)
for line in read(pathlib.Path(sys.argv[1]),plan['reference_sha256']).splitlines():
 x=json.loads(line);assert x['partition']=='REFERENCE'
 ids={int(i['identifier'])for i in x['aliases'] if i['namespace']=='TIC' and i['relation']=='IDENTITY'}
 maybe={int(i['identifier'])for i in x['aliases'] if i['namespace']=='TIC' and i['relation']=='POSSIBLE'}
 old={int(i['identifier'])for i in x['aliases'] if i['namespace']=='EPIC'}
 assert len(ids)==1;t=next(iter(ids));assert t not in refs;refs[t]={'maybe':maybe,'old':old}
 for k in ids|maybe:alias_owners[k].add(t)
assert len(refs)==10000
mapping=collections.defaultdict(set);direct_mapping=collections.defaultdict(set);epi_notes=collections.Counter();reverse={}
c=read(p.parent/'exofop-crossmission-identity/k2ticxmatch_20210831.csv.gz',plan['crossmatch_sha256'])
for q in csv.DictReader(io.StringIO(gzip.decompress(c).decode())):
 e=ident(q['epic']);assert e and e not in reverse;v=ident(q['tid']);reverse[e]=v
 for t in alias_owners.get(v,set()):mapping[e].add(t);epi_notes[q['notes']]+=1
 if v in refs:direct_mapping[e].add(v)
assert len(reverse)==362863
for t,x in refs.items():
 for e in x['old']:mapping[e].add(t)
assert len(set().union(*mapping.values()))==82
stats=collections.Counter();scopes=collections.defaultdict(collections.Counter);hosts=collections.defaultdict(set)
globalstats=collections.Counter();timet=collections.Counter();timejoined=collections.Counter();conflicts=collections.Counter()
# Use all solutions for identity completeness. Distinguish default from alternatives.
matched_direct={}
for k,g in byplanet.items():
 d=defs[k];label=d['disposition']
 ep={EPIC(x['epic_hostname'])for x in g}-{None}
 ti={TIC(x['tic_id'])for x in g}-{None}
 globalstats['distinct_planet_names']+=1;globalstats['default_'+label]+=1;globalstats['multiple_publication_solutions']+=len(g)>1
 globalstats['disposition_conflicting_within_name']+=len({x['disposition']for x in g})>1;globalstats['multiple_EPIC_ids_within_name']+=len(ep)>1;globalstats['multiple_TIC_ids_within_name']+=len(ti)>1
 globalstats['default_geometry_complete']+=geometry(d);globalstats['default_explicit_BJD_TDB']+=d['pl_tsystemref']=='BJD-TDB';globalstats['default_explicit_BJD_TDB_geometry_errors']+=d['pl_tsystemref']=='BJD-TDB' and geometry(d) and err(d)
 timet[d['pl_tsystemref'] or 'UNSPECIFIED']+=1
 eo=set().union(*(mapping.get(e,set())for e in ep));to=set().union(*(alias_owners.get(t,set())for t in ti))
 direct_e=set().union(*(direct_mapping.get(e,set())for e in ep));direct_t=ti&set(refs)
 owners=eo|to
 if not owners:continue
 if len(direct_e&direct_t)==1 and len(owners)==1:
  owner=next(iter(owners));matched_direct.setdefault(owner,[]).append(d)
 stats['joined_distinct_planet_names']+=1;stats['joined_EPIC_names']+=bool(eo);stats['joined_NASA_TIC_names']+=bool(to);stats['both_routes_same_reference']+=bool(eo&to);stats['multiple_reference_owners']+=len(owners)>1
 stats['both_direct_routes_same_reference']+=bool(direct_e&direct_t);stats['EPIC_only']+=bool(eo and not to);stats['NASA_TIC_only']+=bool(to and not eo)
 stats['crossmatch_other_TIC']+=bool(eo and ti and any(reverse.get(e) is not None and reverse[e] not in ti for e in ep))
 stats['joined_conflicting_disposition']+=len({x['disposition']for x in g})>1
 stats['joined_alternative_solutions']+=len(g)-1;stats['joined_geometry_complete']+=geometry(d)
 stats['joined_explicit_BJD_TDB_geometry_errors']+=d['pl_tsystemref']=='BJD-TDB' and geometry(d) and err(d)
 timejoined[d['pl_tsystemref'] or 'UNSPECIFIED']+=1
 c=scopes[label];c['names']+=1;c['parameter_rows']+=len(g);c['explicit_BJD_TDB']+=d['pl_tsystemref']=='BJD-TDB';c['default_complete_geometry']+=geometry(d);c['default_complete_errors']+=err(d);c['default_transiting']+=d['tran_flag']=='1';c['default_TTV_flag']+=d['ttv_flag']=='1'
 for t in owners:hosts[label].add(t)
 # Verify each candidate owner via a direct brute-force look-up of this planet's public IDs.
 brute={t for t,x in refs.items() if bool(({t}|x['maybe'])&ti) or any((reverse.get(e) in {t}|x['maybe']) or e in x['old'] for e in ep)}
 assert brute==owners
 stats['brute_force_verified_joined_planet_names']+=1
for k,g in hosts.items():scopes[k]['distinct_reference_hosts']=len(g)
out={'scope':plan['scope'],'catalog_rows':len(r),'catalog_default_rows':len(defs),'catalog_nondefault_rows':len(r)-len(defs),'catalog_summary':dict(globalstats),'default_time_system_counts':dict(timet),'reference_rows':len(refs),'reference_EPIC_linked_hosts':len(set().union(*mapping.values())),'reference_match_methods':dict(epi_notes),'reference_orbital_join':dict(stats),'reference_join_default_time_system_counts':dict(timejoined),'reference_hosts_with_any_catalogued_event':len(set().union(*hosts.values())),'joined_by_archive_disposition':scopes,'protected_access':False,'targeted_private_requests':0,'photometry_downloads':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2,allow_nan=False))
