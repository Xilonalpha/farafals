import sys
sys.path.insert(0,'../lot95')
from probe import *
u['refs']=nasa("select hostname,tic_id,pl_name,pl_orbper,pl_trandur from pscomppars where tic_id in ('TIC 25155310','TIC 388104525','TIC 100100827')")
with concurrent.futures.ThreadPoolExecutor(4) as pool:list(pool.map(get,['refs','simbad','viz','pht']))
