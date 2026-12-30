#!/usr/bin/env python3
"""Reconcile public McBee (2026) CTOI tables; no Hunter calibration or protected data."""
import csv, json, hashlib, collections, sqlite3, statistics, pathlib
BASE=pathlib.Path(__file__).resolve().parent
P={'classification':'singles/results/final_classification_2026-10-11_rnaas.csv','counts':'singles/revision_search/control_false_alarms.csv','events':'singles/revision_search/extra_events.csv','recovery':'singles/revision_search/recovery_check.csv','summary':'singles/revision_search/per_star_summary.csv','duplicates':'singles/revision/audit_34.csv'}
TREESHA='608118a8520f80d72d1b75a04f6926a73bb55031'
tree=json.loads((BASE/'TREE.json').read_text()); assert tree['sha']==TREESHA and not tree['truncated']; index={i['path']:i for i in tree['tree']}
rows={}; sources={}
for k,p in P.items():
 b=(BASE/p).read_bytes(); assert hashlib.sha1(f'blob {len(b)}\0'.encode()+b).hexdigest()==index[p]['sha']; sources[k]={'path':p,'blob':index[p]['sha'],'sha256':hashlib.sha256(b).hexdigest()}; rows[k]=list(csv.DictReader((BASE/p).open()))
C={r['TIC']:r for r in rows['classification']}; F={r['TIC']:r for r in rows['counts']}; R={r['TIC']:r for r in rows['recovery']}; S={r['TIC']:r for r in rows['summary']}
assert len(C)==len(F)==len(R)==len(S)==306 and C.keys()==F.keys()==R.keys()==S.keys()
assert all(C[t]['cls']==F[t]['note_cls']==R[t]['note_cls']==S[t]['note_cls'] for t in C)
# Author's published deduplication (three truncated TICs, separately documented in revision audit).
excluded={'1461133','3181884','4689632'}
assert excluded<=C.keys() and all(C[t]['cls']=='event-not-recovered' for t in excluded)
for r in rows['duplicates']:
 if r['TIC'] in excluded: assert 'truncat' in ' '.join(r.values()).lower() or 'duplicat' in ' '.join(r.values()).lower(),r
pub=set(C)-excluded; recovered={t for t in pub if C[t]['cls']!='event-not-recovered'}
e=[r for r in rows['events'] if r['TIC'] in recovered]; passing=[r for r in e if int(r['n_reductions'])>=2 and int(r['n_other_stars_same_time'])<2]
assert len(pub)==303 and len(recovered)==272 and len(e)==467 and len(passing)==150
assert all(sum(r['TIC']==t for r in e)==int(F[t]['extra_raw']) for t in recovered)
count_control={t:int(F[t]['control_passing_filters']) for t in recovered}; count_real=collections.Counter(r['TIC'] for r in passing); den=sum(int(F[t]['n_star_sectors']) for t in recovered)
assert den==1623 and sum(count_control.values())==138 and sum(count_real.values())==150

def stat(count):
 c=sorted((count.get(t,0) for t in recovered),reverse=True);return {'events':sum(c),'host_count_ge1':sum(x>0 for x in c),'host_count_ge2':sum(x>=2 for x in c),'max_events_per_host':max(c),'top5_host_events':sum(c[:5]),'top10_host_events':sum(c[:10]),'events_per_star_sector':sum(c)/den,'host_fraction_ge1':sum(x>0 for x in c)/len(c),'kish_concentration_descriptive':sum(c)**2/sum(x*x for x in c)}
bins=[(8,10),(10,15),(15,20),(20,50),(50,float('inf'))]; real_bins=[sum(lo<=float(r['snr'])<hi for r in passing) for lo,hi in bins];assert real_bins==[51,31,7,14,47]
inv_bins=[46,52,21,12,7] # authors' REPORT.txt aggregate, event-level inverted file not released in tree
assert sum(inv_bins)==sum(count_control.values())
labels=collections.Counter(C[t]['cls'] for t in pub); assert labels['event-not-recovered']==31 and labels['single']==193
rec_ok=sum(R[t]['event_recovered']=='True' for t in recovered); assert rec_ok==234
pairs=collections.Counter(('both' if count_control[t]>0 and count_real[t]>0 else 'inverted_only' if count_control[t]>0 else 'real_only' if count_real[t]>0 else 'neither') for t in recovered)
# Independent SQLite reconstruction from all raw source rows.
db=sqlite3.connect(':memory:');db.execute('create table f (tic text primary key, sector int, ctl int, filtered int, eligible int)');db.executemany('insert into f values (?,?,?,?,?)',[(t,int(v['n_star_sectors']),int(v['control_passing_filters']),int(v['extra_passing_filters']),int(t in recovered)) for t,v in F.items()]);db.execute('create table e (tic text, nred int, common int, snr real)');db.executemany('insert into e values (?,?,?,?)',[(r['TIC'],int(r['n_reductions']),int(r['n_other_stars_same_time']),float(r['snr'])) for r in rows['events']]);q=db.execute('select count(*),sum(sector),sum(ctl),sum(ctl>0),sum(filtered) from f where eligible=1').fetchone(); assert q==(272,1623,138,71,117),q
q=db.execute('select count(*),count(distinct e.tic) from e join f using(tic) where eligible=1 and nred>=2 and common<2').fetchone();assert q==(150,46),q
assert [db.execute('select count(*) from e join f using(tic) where eligible=1 and nred>=2 and common<2 and snr>=? and snr<?',(lo,hi)).fetchone()[0] for lo,hi in bins]==real_bins
out={'source_tree':TREESHA,'sources':sources,'published_unique_hosts':len(pub),'published_classes':dict(labels),'initial_event_recovered':len(recovered),'free_search_recovered':rec_ok,'independent_repeats':None,'star_sectors':den,'raw_extra_events':len(e),'inverted_identical_search_filtered':stat(count_control),'real_two_reduction_commonmode':stat(count_real),'paired_host_event_presence':dict(pairs),'real_stricter_filtered_count':sum(int(F[t]['extra_passing_filters']) for t in recovered),'real_snr_bins_reproduced':real_bins,'inverted_snr_bins_author_aggregate_only':inv_bins,'status':'EXTERNAL_EVENT_SELECTED_CTOI_PANEL_NOT_HUNTER_NULL_OR_CALIBRATION','FAP':None,'FPP':None,'NFPP':None}
print(json.dumps(out,sort_keys=True,indent=2))
