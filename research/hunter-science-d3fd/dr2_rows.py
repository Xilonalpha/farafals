"""Exact identifier-only DR2 retrieval for the TIC join. Stop at first missing row."""
import csv,io,time,json,urllib.parse,urllib.request,urllib.error,ssl
from pathlib import Path
from archive import ids,emit,Local
if not __debug__:raise RuntimeError('Assertions required')
cols='source_id ra dec parallax pmra pmdec ra_error dec_error parallax_error pmra_error pmdec_error ra_dec_corr ra_parallax_corr ra_pmra_corr ra_pmdec_corr dec_parallax_corr dec_pmra_corr dec_pmdec_corr parallax_pmra_corr parallax_pmdec_corr pmra_pmdec_corr'.split()
viz='Source RA_ICRS DE_ICRS Plx pmRA pmDE e_RA_ICRS e_DE_ICRS e_Plx e_pmRA e_pmDE RADEcor RAPlxcor RApmRAcor RApmDEcor DEPlxcor DEpmRAcor DEpmDEcor PlxpmRAcor PlxpmDEcor pmRApmDEcor'.split()
def get(uri):
    with urllib.request.build_opener(Local).open(urllib.request.Request(uri,headers={'User-Agent':'SINTESYS-public-research/1'}),timeout=23) as r:
        raw=r.read(128001)
        assert len(raw)<=128000 and r.status==200
        return raw.decode('utf-8-sig')
def status(tag,e):
    emit(tag,dict(error=type(e).__name__,http=getattr(e,'code',None),reason=type(getattr(e,'reason',None)).__name__))
def run():
    for table,site in [('gaiadr2.gaia_source','https://gaia.ari.uni-heidelberg.de/tap/sync'),('gaiadr2.gaia_source','https://gaia.aip.de/tap/sync')]:
        try:
            q='SELECT '+','.join(cols)+' FROM '+table+' WHERE source_id IN ('+','.join(ids)+')'
            uri=site+'?'+urllib.parse.urlencode(dict(REQUEST='doQuery',LANG='ADQL',FORMAT='csv',QUERY=q))
            rows=[{k.lower():v.strip() for k,v in row.items()} for row in csv.DictReader(io.StringIO(get(uri)))]
            assert len(rows)==len(ids) and set(q['source_id'] for q in rows)==set(ids)
            emit('dr2public',dict(uri=uri,value=rows))
            return
        except Exception as e:status('tap'+site.split('.')[1],e)
    for site in ('vizier.cfa.harvard.edu','vizier.u-strasbg.fr'):
        rows=[]
        try:
            for src in ids:
                uri='https://'+site+'/viz-bin/asu-tsv?-source=I/345/gaia2&-out.max=1&Source='+src+'&-out.all'
                s=get(uri)
                table=[line.split('\t') for line in s.splitlines() if '\t' in line and not line.startswith('#')]
                header=[k.strip() for k in table[0]]
                assert set(viz)<=set(header)
                r,=[{k:q[header.index(v)].strip() for k,v in zip(cols,viz,strict=True)} for q in table[1:] if q[header.index('Source')].strip()==src]
                rows.append(r)
                time.sleep(1)
            emit('dr2single',dict(site=site,value=rows))
            return
        except Exception as e:
            status('asu'+site.split('.')[1],e)
            if rows:
                emit('partial',dict(site=site,value=rows))
                break
if __name__=='__main__':run()
