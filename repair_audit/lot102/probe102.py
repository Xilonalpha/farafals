import sys
sys.path.insert(0,'../lot95')
from probe import *
u['targets']=nasa('select tid,toi,ra,dec,pl_orbper from toi where tid in (141913165,167418703)')
u['hosts102']=nasa("select distinct tic_id,ra,dec,hostname from pscomppars where tic_id in ('TIC 141913165','TIC 167418703')")
u['sim']=tap('simbad.u-strasbg.fr/simbad/sim-tap',"SELECT TOP 1 main_id,otype FROM basic")
u['vizier']=tap('tapvizier.u-strasbg.fr/TAPVizieR/tap','SELECT TOP 1 TIC FROM "IV/39/tic82"')
with concurrent.futures.ThreadPoolExecutor(4) as pool:list(pool.map(get,['targets','hosts102','sim','vizier','simbad','pht']))
