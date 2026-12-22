import os,runpy,json,pathlib,numpy as np,subprocess
r=pathlib.Path(os.environ.get('WEAK_STUDY','/tmp/sint-weak-study'))
parse=runpy.run_path(os.environ.get('SWEET_REPLAY','repo/repair_audit/planet_hunter/priority-hunter-20261222/sweet/replay.py'))['parse']
for l in open(os.environ.get('RESULTS','/tmp/leo-exo/results.jsonl')):
 x=json.loads(l)
 _,t,f=parse((r/'fits'/x['fn']).read_bytes())
 assert len(t)==x['n'], "Parity requires identical PDCSAP error mask"
 out=subprocess.check_output(['java','-cp',os.environ.get('KOTLIN_CP','/tmp/leo-exo/cover.jar:/tmp/sint-hunter-science/jars/kotlin-stdlib-2.0.21.jar'),'CoverKt',str(x['p']),str(x['en']),str(x['d']/24)],input='\n'.join(map(str,t)),text=True).splitlines()
 assert list(map(int,out[0].split(',')))==x['hh']
 print(x['tic'],x['side'],x['n'],'HIST_EXACT',end=' ')
 if 'DMM' in x:
  np.testing.assert_array_equal(np.array(list(map(float,out[1].split(',')))),x['rubble'])
  print('RUBBLE_EXACT',*[round(x[k],4) for k in ['DMM','med_chases','CHI','MES']],round(min(x['rubble']),4))
 else: print('RUBBLE_NOT_RUN')
