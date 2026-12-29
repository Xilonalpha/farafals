import json, hashlib, pathlib,struct
D=pathlib.Path(__file__).resolve().parent; ROOT=D.parent.parent
sha=lambda p: hashlib.sha256(p.read_bytes()).hexdigest()
rows=[]
for tic,folder,run in [(231717326,'public-regression-231717326','actual-52347294161'),(259377017,'public-regression-toi270','actual-52355857752')]:
 base=ROOT/folder; f=base/run/'terminal-output/custody/terminal-receipt.json'; o=json.loads(f.read_text()); m=base/'inputs/input-manifest.json'; inp=json.loads(m.read_text()); src={r['name']:r['sha256'] for r in inp['source_rows']}
 g=next(x['detail'] for x in o['analysisLaneTrace']['lanes'] if x['pass']==1 and x['lane']=='STANDARD')
 cat=next(x['detail'] for x in o['analysisLaneTrace']['lanes'] if x['pass']==1 and x['lane']=='CATALOG_ASSOCIATION')
 series=[]
 for side in ['FITS_A','FITS_B']:
  a=D.parent/'morphology-lanes'/f'{tic}-1-{side}.bin'; series.append({'file':str(a.relative_to(ROOT)),'sha':sha(a),'side':side})
 listing=base/'inputs/list.json'; assert sha(listing)==src['list.json']; labels=json.loads(listing.read_text())['TCE']; assert len(labels)==cat['exoMastTce']
 sources=[]
 for label in labels:
  span,number=label.split(':TCE_'); name=f'{span}-tce{number}.json'; p=base/'inputs'/name; assert sha(p)==src[name]; sources.append({'label':label,'file':str(p.relative_to(ROOT)),'sha':sha(p)})
 confirmed=base/'inputs/confirmed.json'; assert sha(confirmed)==src['confirmed.json']
 rows.append({'tic':tic,'receipt':str(f.relative_to(ROOT)),'receiptSHA':sha(f),'source_manifest_sha':sha(m),'geometry':[g[k] for k in ('winnerPeriodDays','winnerEpochBtjd','winnerDurationHours')],'series':series,'listing':str(listing.relative_to(ROOT)),'listingSHA':sha(listing),'sources':sources,'confirmed':str(confirmed.relative_to(ROOT)),'confirmedSHA':sha(confirmed),'coverage':cat})
plan={'scope':'REPLAY_ONLY_ACTUAL_ARCHIVED_STANDARD_A_CATALOG_ASSOCIATION_NOT_FAP','sourceBlobs':{'HunterTceMatch.kt':'d7078aec6bbab238d564238210d6b308e6048957','HunterExoMast.kt':'964a08bcfe0eebc772b0512568d7387468a9752a','CatalogEphemerisEvidence.kt':'4de2fcf5f647e32819d0eedd11c36ec7f7d29ae9'},'rows':rows,'protectedAccess':False,'fap':None}
(D/'PLAN.json').write_text(json.dumps(plan,indent=2,sort_keys=True)+'\n')
print(sha(D/'PLAN.json'),len(rows),sum(len(x['sources']) for x in rows))
