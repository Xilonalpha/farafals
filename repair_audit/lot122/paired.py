from stats import a,binomtest
def keep(r,mode,cut,step):
 z=r[mode]
 return (z['passes'] if mode=='null' else z['recovered']) and z['sde']>=cut and all(c>0 and h==0 for c,h in z['hits'][step::step])
for mode in ['null','injected']:
 for title,cut,step in [('seven',3,1),('higher',4.0560455766475,2)]:
  pairs=[(keep(r,mode,3,2),keep(r,mode,cut,step)) for r in a]
  lost=pairs.count((True,False));gain=pairs.count((False,True))
  print(mode,title,'lost',lost,'gain',gain,'exact paired p',binomtest(lost,lost+gain).pvalue if lost+gain else 1)
