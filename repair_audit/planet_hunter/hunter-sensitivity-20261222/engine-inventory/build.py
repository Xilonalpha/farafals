import json,pathlib,re,csv,collections,hashlib
base=pathlib.Path(__file__).parent;src=base/'snapshot';out=base/'evidence';out.mkdir(exist_ok=True)
man=json.loads((base/'source-manifest.json').read_text());main=[x for x in man if x['path'].startswith('app/src/main/')];tests=[x for x in man if not x['path'].startswith('app/src/main/')]; texts={m['path']:(src/m['path']).read_text(errors='replace') for m in man}
# Lexical scanner, deliberately not a semantic compiler/call graph; comments and declaration references may appear.
pat=re.compile(r'^\s*(?:(?:public|private|internal|protected|data|sealed|abstract|open|enum|annotation|expect|actual|value|inline|tailrec|suspend|operator|override|external|infix|crossinline|final|lateinit)\s+)*(?:(class|object|interface|fun|typealias)\s+)(?:<[^>]+>\s+)?([A-Za-z_][\w.]*)',re.M)
decls={p:[(m.group(1),m.group(2).split('.')[-1],txt.count('\n',0,m.start())+1)for m in pat.finditer(txt)] for p,txt in texts.items()}
# A broad candidate index covers all production source regardless of filenames; human report narrows the engine families.
scientific=re.compile(r'(?i)\b(?:sin|cos|tan|atan2|sqrt|log10|ln|exp|pow|median|variance|chiSquared|chiSquare|covariance|likelihood|periodogram|detrend|photometr\w*|ephemer\w*|microlens\w*|spectroscop\w*|astrometr\w*|hydrostatic\w*|gravity|gravitational|scientific|transit\w*)\s*\(')
worker_paths=[p for p in texts if '/src/main/' in p and '/service/worker/' in p and re.search(r'/(:?AutonomousPlanetHunter|Hunter|PlanetHunter)',p)]
engines=[m for m in main if '/engine/' in m['path'] or '/cpp/' in m['path']]
refs=[];file_rows=[];sym_index=[]
byname=collections.Counter(s for p in texts for k,s,l in decls[p] if k in ('class','object','interface'))
for m in main:
 p=m['path']; txt=texts[p]; lines=txt.splitlines(); ds=decls[p]; candidates=[i for i,l in enumerate(lines,1) if scientific.search(l)]
 types=[s for k,s,l in ds if k in ('class','object','interface') and len(s)>4 and byname[s]==1]; stem=pathlib.Path(p).stem
 if not types and len(stem)>4:types=[stem]
 # Include distinctive functions where no unique type exists (top-level helpers).
 fns=[s for k,s,l in ds if k=='fun' and len(s)>=12 and sum(1 for ps in decls.values() for _,ss,_ in ps if ss==s)==1]
 syms=sorted(set(types+fns)); matcher=re.compile(r'\b(?:'+'|'.join(map(re.escape,syms))+r')\b') if syms else None
 matches=[]
 if matcher and (m in engines or candidates):
  for q,other in texts.items():
   if q==p: continue
   for i,line in enumerate(other.splitlines(),1):
    found=matcher.findall(line)
    if found:
     kind='HUNTER_WORKER' if q in worker_paths else ('TEST' if '/src/main/' not in q else 'OTHER_PRODUCTION')
     matches.append((q,i,kind,','.join(sorted(set(found))),line.strip()[:300]))
  for q,i,k,s,l in matches:refs.append((p,q,i,k,s,l))
 file_rows.append((p,m['blob'],m['sha256'],m['bytes'],len(lines),'ENGINE_PACKAGE_NATIVE' if m in engines else ('OTHER_SCIENTIFIC_CANDIDATE' if candidates else 'OTHER_PRODUCTION'),len(candidates),','.join(map(str,candidates[:100])),','.join(types),','.join(fns),sum(1 for x in matches if x[2]=='HUNTER_WORKER'),sum(1 for x in matches if x[2]=='OTHER_PRODUCTION'),sum(1 for x in matches if x[2]=='TEST')))
 for k,s,l in ds:sym_index.append((p,l,k,s))
def tsv(name,header,rows):
 with (out/name).open('w',newline='') as f:w=csv.writer(f,delimiter='\t');w.writerow(header);w.writerows(rows)
tsv('PRODUCTION_INVENTORY.tsv',['path','git_blob','sha256','bytes','lines','scope','scientific_call_pattern_hits','pattern_lines_first100','unique_types','unique_long_functions','hunter_worker_lexical_references','other_production_lexical_references','test_lexical_references'],file_rows)
tsv('SYMBOLS.tsv',['path','line','kind','symbol'],sym_index)
tsv('REFERENCE_INDEX.tsv',['declaring_file','referencing_file','line','scope','symbols','snippet'],refs)
(out/'SOURCE_MANIFEST.json').write_text(json.dumps(man,indent=2)+'\n')
(out/'inventory-summary.json').write_text(json.dumps(dict(commit='19c053834f363ba76e9f25e46f530fc3adff3dc4',totalSource=len(man),mainSource=len(main),engineSource=len(engines),otherPatternCandidates=sum(r[5]=='OTHER_SCIENTIFIC_CANDIDATE' for r in file_rows),testSource=len(tests),typesAndFunctions=len(sym_index),references=len(refs),workerPaths=worker_paths),indent=2)+'\n')
print((out/'inventory-summary.json').read_text())
