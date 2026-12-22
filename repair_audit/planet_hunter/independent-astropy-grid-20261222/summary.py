import csv,collections,pathlib
root=pathlib.Path(__file__).parent
for d in (root,root/'fresh',root/'weak',root/'regression'):
 m={r['tic']:r for r in csv.DictReader(open(d/'manifest.tsv'),delimiter='\t')}
 nom={(r['tic'],r['method']):r for r in csv.DictReader(open(d/'nominees.tsv'),delimiter='\t')}
 h={tuple(r[:2]):r for r in [x.split('\t') for x in (d/'heldout-alias.tsv').read_text().splitlines()]}
 print(d.name)
 for method in ('KOTLIN','JNI_SHORTLIST','FIXED_DUR_SHORTLIST','FIXED_DUR_FULL'):
  cnt=collections.Counter()
  for tic,r in m.items():
   a=nom.get((tic,method));b=h.get((tic,method))
   if not a or not b:cnt['unavailable']+=1;continue
   if r['class']=='CATALOG_EVENT_AMBIGUOUS':cnt['single_sector_no_B']+=1;continue
   p=float(a['period']);eb=r['class'].startswith('EB')
   match=bool(r['reference_period']) and abs(p/float(r['reference_period'])-1)<.01
   repeat=b[6]=='true'
   morph=b[11:13]==['true','true'] and b[13]=='false'
   cnt['eb' if eb else 'planet']+=1
   cnt['ebRepeatMorph' if eb else 'planetRepeatMorph']+=bool(repeat and morph and (eb or match))
   cnt['ebRepeat' if eb else 'planetCorrectRepeat']+=bool(repeat and (eb or match))
   if not eb:cnt['planetMatch']+=match
  print(method,dict(cnt))
