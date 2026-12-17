from probe import *
base=u['mast'].replace('tces/','')
q="SELECT TOP 1 basic.main_id, basic.otype FROM basic JOIN ident ON basic.oid = ident.oidref WHERE ident.id = 'TIC 150428135'"
u.clear()
u.update(info=base+'info/?tce=1&sector=s0001-s0003',table=base+'table/?tce=1&sector=s0001-s0003',details=nasa('select tid,toi,ra,dec,st_tmag,st_teff,st_rad,st_dist,pl_trandurh,pl_trandep,pl_rade,pl_orbper,tfopwg_disp from toi where tid in ('+ids+')'),hd=nasa("select pl_name,tic_id,hd_name,pl_orbper from pscomppars where tic_id='TIC 159159904' or hd_name='HD 115587'"),sim2=tap('simbad.cds.unistra.fr/simbad/sim-tap',q),sim3=tap('simbad.u-strasbg.fr/simbad/sim-tap',q),viz2=tap('tapvizier.u-strasbg.fr/TAPVizieR/tap','SELECT TOP 1 * FROM "J/MNRAS/501/4669/table1"'),hosts=nasa("SELECT TOP 1 ra,dec,sy_tmag,st_teff,st_rad,st_mass,st_lum,sy_dist FROM stellarhosts WHERE tic_id='TIC 150428135' OR tic_id='150428135'"))
with concurrent.futures.ThreadPoolExecutor(5) as pool:list(pool.map(get,u))
