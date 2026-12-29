import sys,csv,pathlib
from astroquery.mast import Catalogs
from astropy.coordinates import SkyCoord
from astropy import units as u
from astropy.io import fits
r=next(x for x in csv.DictReader(open('frozen.tsv'),delimiter='\t') if x['tic']==sys.argv[1]);
with fits.open('fits/'+r['fileA']) as h:ra,dec=h[0].header['RA_OBJ'],h[0].header['DEC_OBJ']
Catalogs.TIMEOUT=25;q=Catalogs.query_region(SkyCoord(ra,dec,unit='deg'),radius=202.5*u.arcsec,catalog='TIC');assert str(r['tic']) in [str(x) for x in q['ID']];print(len(q),str(q['ID'][0]),ra,dec,flush=True);q.write('tic-'+r['tic']+'.ecsv',format='ascii.ecsv',overwrite=True)
