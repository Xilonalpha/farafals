import collections,hashlib,json,pathlib,sqlite3
P=pathlib.Path(__file__).resolve().parent;R=P.parent;H=lambda b:hashlib.sha256(b).hexdigest();raw=(P/'PLAN.json').read_bytes();plan=json.loads(raw);b=(R/'public-frame-restoration/LOCAL_PUBLIC_COMPLETE_ALIAS_MAP.json').read_bytes();assert H(b)==plan['full_map_sha256'];rows=json.loads(b);assert len(rows)==len({r['tic']for r in rows})==6406;w=(R/'LOCAL_RECOVERED_FROZEN_WEAK_50PPM.json').read_bytes();assert H(w)==plan['weak_roster_sha256'];weak=set(json.loads(w));assert len(weak)==25
single={r['tic']:(r['dr2'][0],r['dr3'][0])for r in rows if len(r['dr2'])==len(r['dr3'])==1};assert len(single)==6312;d2={g:t for t,(g,h)in single.items()};d3={h:t for t,(g,h)in single.items()};assert len(d2)==len(d3)==len(single);common=d2.keys()&d3.keys();cross={g for g in common if d2[g]!=d3[g]};same={g for g in common if d2[g]==d3[g]};edges=collections.defaultdict(set)
for t,(a,b)in single.items():
 edges[a].add(b);edges[b].add(a)
# Numeric graph components are diagnostic only. Merging namespaces would lose release information.
components=[];seen=set()
for x in edges:
 if x in seen:continue
 st=[x];part=set()
 while st:
  y=st.pop()
  if y in part:continue
  part.add(y);st.extend(edges[y]-part)
 seen.update(part);components.append(part)
wt=weak&single.keys();assert len(wt)==23;wt_cross={t for t in wt if any(g in cross for g in single[t])};all_cross_t={d2[g]for g in cross}|{d3[g]for g in cross};assert wt_cross==wt&all_cross_t
with sqlite3.connect(':memory:')as db:
 db.execute('create table x(t integer primary key,d2 integer unique,d3 integer unique,w integer)');db.executemany('insert into x values(?,?,?,?)',[(t,a,b,int(t in weak))for t,(a,b)in single.items()]);assert db.execute('select count(*) from x where d2=d3').fetchone()[0]==len(same);assert db.execute('select count(*) from x a join x b on a.d2=b.d3 where a.t!=b.t').fetchone()[0]==len(cross)
assert len(same)==5985 and len(single)-len(same)==327
# Prepare immutable public-only input digest, no query dispatched. Existing source schema retained by prior MAST metadata audit.
selected=[{'tic':t,'dr2':single[t][0],'dr3':single[t][1]}for t in sorted(wt)];canon=(json.dumps(selected,sort_keys=True,separators=(',',':'))+'\n').encode();out=P/'LOCAL_PUBLIC_23_BRIDGE_INPUT.json';out.write_bytes(canon);out.chmod(0o600)
print(json.dumps({'scope':plan['scope'],'plan_sha256':H(raw),'whole_public_tics':len(rows),'paired_single_nominal':len(single),'single_same_numeric_same_TIC':len(same),'single_different_numeric':len(single)-len(same),'cross_release_numeric_reuse_different_TIC':len(cross),'TICs_in_cross_release_numeric_reuse':len(all_cross_t),'numeric_graph_component_sizes':dict(sorted(collections.Counter(map(len,components)).items())),'frozen_weak_hosts':25,'frozen_weak_paired_aliases':23,'weak_same_numeric':sum(a==b for t,(a,b)in single.items()if t in wt),'weak_different_numeric':sum(a!=b for t,(a,b)in single.items()if t in wt),'weak_TICs_cross_release_conflict':len(wt_cross),'prepared_public_bridge_input_sha256':H(canon),'independent_SQLite_count_parity':True,'protected_access':False,'target_requests':0,'physical_cross_release_bridge_certified':0,'scientific_eligible_hosts':0,'certified_independent_nulls':0,'FAP':None,'FPP':None,'NFPP':None},sort_keys=True,indent=2))
