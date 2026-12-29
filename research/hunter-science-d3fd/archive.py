"""Only the existing public development TIC and 25 pinned PRF rows. No survey or cone searches."""
from pathlib import Path
import urllib.request as web, urllib.parse as url,urllib.error as err
import hashlib,json,csv,io,sys,re,base64,zlib
if not __debug__:raise RuntimeError('Assertions required')
ids=json.loads(Path(__file__).with_name('dr2.json').read_text())
assert len(ids)==len(set(ids))==25 and all(re.fullmatch('[0-9]{17,19}',v) for v in ids)
def emit(tag,x):
    data=json.dumps(x,separators=(',',':'),allow_nan=False).encode()
    s=base64.b64encode(zlib.compress(data)).decode()
    for i in range(0,len(s),3500):
        print('PUBLIC_ROW',tag,i,len(s),hashlib.sha256(data).hexdigest(),s[i:i+3500],flush=True)

class Local(web.HTTPRedirectHandler):
    def redirect_request(self,req,fp,code,msg,headers,newurl):
        if url.urlparse(newurl).netloc!=url.urlparse(req.full_url).netloc or not newurl.startswith('https://'):
            raise ValueError('external redirect')
        return super().redirect_request(req,fp,code,msg,headers,newurl)
def fetch(uri,parser,tag,cap=512*1024):
    assert url.urlparse(uri).hostname in ('exoplanetarchive.ipac.caltech.edu','exo.mast.stsci.edu',
         'tapvizier.cds.unistra.fr','vizier.cfa.harvard.edu')
    try:
        with web.build_opener(Local).open(web.Request(uri,headers={'User-Agent':'SINTESYS-public-research/1'}),timeout=45) as r:
            raw=r.read(cap+1)
            assert len(raw)<=cap and r.status==200
            value=parser(raw.decode('utf-8-sig'))
            emit(tag,dict(uri=uri,date=r.headers.get('Date'),sha256=hashlib.sha256(raw).hexdigest(),value=value))
            return value
    except Exception as e:
        emit(tag,dict(uri=uri,error=type(e).__name__,http=getattr(e,'code',None)))
        return None

def catalog():
    dv='https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/388104525/'
    def listing(s):
        q=json.loads(s)['TCE']
        assert isinstance(q,list) and len(q)<=250 and all(re.fullmatch(r's[0-9]{4}-s[0-9]{4}:TCE_[1-9][0-9]{0,2}',v) for v in q)
        return s
    found=fetch(dv+'tces/',listing,'tces',65536)
    if found:
        assert hashlib.sha256(found.encode()).hexdigest()=="80beaaf3eda072a2550fd2544b439d5feb4f4d27dd5b78e708ed1602c63a7baa"
        for i,k in enumerate(dict.fromkeys(json.loads(found)['TCE'])):
            if i<24:continue
            assert i<38
            span,n=k.split(':TCE_')
            def ephem(s):
                h=json.loads(s)['DV Data Header']
                assert int(h['TICID'])==388104525 and h['SECTORS']==span and h['EXTNAME']=='TCE_'+n
                return s
            fetch(dv+'info/?tce='+n+'&sector='+span,ephem,'dv'+str(i))

def covariance():
    cols='source_id ra dec parallax pmra pmdec ra_error dec_error parallax_error pmra_error pmdec_error ra_dec_corr ra_parallax_corr ra_pmra_corr ra_pmdec_corr dec_parallax_corr dec_pmra_corr dec_pmdec_corr parallax_pmra_corr parallax_pmdec_corr pmra_pmdec_corr'.split()
    viz='Source RA_ICRS DE_ICRS Plx pmRA pmDE e_RA_ICRS e_DE_ICRS e_Plx e_pmRA e_pmDE RADEcor RAPlxcor RApmRAcor RApmDEcor DEPlxcor DEpmRAcor DEpmDEcor PlxpmRAcor PlxpmDEcor pmRApmDEcor'.split()
    def check(rows):
        assert len(rows)==len(ids) and set(q['source_id'] for q in rows)==set(ids)
        return rows
    def read_csv(s):
        return check([{k:v.strip() for k,v in zip(cols,row,strict=True)} for row in list(csv.reader(io.StringIO(s)))[1:]])
    query='SELECT '+','.join('"'+k+'"' for k in viz)+' FROM "I/345/gaia2" WHERE "Source" IN ('+','.join(ids)+')'
    ans=fetch('https://tapvizier.cds.unistra.fr/TAPVizieR/tap/sync?'+url.urlencode(dict(REQUEST='doQuery',LANG='ADQL',FORMAT='csv',QUERY=query)),read_csv,'tapviz')
    if ans is None:
        def tsv(s):
            rows=[l.split('\t') for l in s.splitlines() if '\t' in l and not l.startswith('#')]
            header=[k.strip() for k in rows[0]]
            assert set(viz)<=set(header)
            return check([{k:q[header.index(v)].strip() for k,v in zip(cols,viz,strict=True)} for q in rows[1:] if q[header.index('Source')].strip().isdigit()])
        fetch('https://vizier.cfa.harvard.edu/viz-bin/asu-tsv?'+url.urlencode({'-source':'I/345/gaia2','Source':','.join(ids),'-out':','.join(viz),'-out.max':'25'}),tsv,'dr2mirror')
if __name__=='__main__':
    covariance()
    catalog()
