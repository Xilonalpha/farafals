import csv,re,sys,collections,subprocess
from pathlib import Path
src=Path(sys.argv[1]);out=Path(sys.argv[2])
files=subprocess.check_output(['git','-C',str(src),'ls-files'],text=True).splitlines()
byname=collections.defaultdict(list)
for f in files:
 if f.endswith(('.kt','.py','.sh')): byname[Path(f).stem.casefold()].append(f)
rules=[
 ('observatory_safety',r'alpaca|telescop|nexstar|montur|slew|ascom'),
 ('android_release_ui',r'android|screen|viewmodel|billing|compose|dialog|lifecycle|keystore|localiz|permis|camera|ar sky|appnavigation|keyboard|webview|interface|interfa|epo[c]?a sdk'),
 ('hunter_detection',r'hunter|bls|tce|toi|transit|photomet|spoc|fap|vetting|eblast|sde|pdcsap|lightcurve|light curve|kepler|wasp|tess'),
 ('catalog_persistence_transport',r'catalog|gaia|sqlite|mast|offset|pagin|database|retrofit|workmanager|archive|sim[b]?ad|horizons|doi|cache|simbad|room|dto|dao|api|evidence|\bsha\b|\bjson\b|download|transport'),
 ('science_models_and_ingest',r'roman|planet|paczyn|microlens|fits|spectr|star|fizic|atmos|gwosc|terra|ne[o]? |geomagnet|seismic|ocean|astro|cosmo|ephemer|inferen|eonet|usgs|noaa|orbital|lucr|roche|redshift|chi2|infer|gw|esa|lensing|observa'),
 ('export_provenance',r'export|report|pdf|provenien|surs|unit|incertitud|valid|verif|protect|test|fixture')
]
grp={}
for line in (src/'repair_audit/audit_registry/grouped-intake.md').read_text().splitlines():
 m=re.match(r'- \*\*(SCI-\d+–\d+):\*\*\s*(.*)',line)
 if m: grp[m[1]]=m[2]
def group(s):
 for name,p in rules:
  if re.search(p,s,re.I): return name
 return 'manual_source_route'
stat=collections.Counter()
with (src/'repair_audit/audit_registry/science-audit.tsv').open() as f,out.open('w') as o:
 w=csv.writer(o,delimiter='\t',lineterminator='\n')
 w.writerow(['id','source_resolution','triage_subsystem','shared_intake_group','lexical_path_hints_not_verdict','review_state','intake_text'])
 ids=set()
 for r in csv.DictReader(f,delimiter='\t'):
  if r['verification_state']!='PENDING_RECONCILIATION':continue
  kind=r['source_resolution']; ident=r['id']; assert ident not in ids; ids.add(ident)
  desc=r['intake_description']; g=desc if kind=='GROUP_ONLY' else ''
  descfull=grp.get(g,desc)
  # Lexical exact-basename linker, not proof the file/line still implements the item.
  anchors=list(dict.fromkeys(f for token in re.findall(r'\b[A-Za-z][A-Za-z0-9_]+\b',descfull)
                    for f in byname.get(token.casefold(),[])))
  lane=group(descfull)
  stat[(kind,lane)]+=1
  w.writerow([ident,kind,lane,g,';'.join(anchors),r['verification_state'],desc])
 assert len(ids)==976
print('unique',len(ids))
for k,v in sorted(stat.items()):print(*k,v,sep='\t')
