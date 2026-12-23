"""Scientific Gaia release cone verification; fixtures in self_test are synthetic."""
import csv, hashlib, http.client, io, json, math, ssl, time
import urllib.error, urllib.parse, urllib.request
from email.utils import parsedate_to_datetime
from datetime import timezone

ESA = 'https://gea.esac.esa.int/tap-server/tap/sync'
# Partner endpoints must pass the same complete release sweep before adoption.
# AIP (https://gaia.aip.de/tap/sync) returned HTTP 503; ARI timed out in
# the 2026-12-23 diagnostic. Do not mix mirrors, releases or page cursors.
providers = (ESA,)
columns = 'source_id, ra, dec, phot_g_mean_mag, ruwe, parallax'
cols = [c.strip() for c in columns.split(',')]
blocked_until = {}

def retry_after(value, now):
    if not value:
        return 0
    value = value.strip()
    if value.isascii() and value.isdigit():
        # A huge valid delta is beyond any audit deadline; never retry early.
        try:
            return min(int(value), 10**12)
        except ValueError:
            return 10**12
    try:
        d = parsedate_to_datetime(value)
        if d.tzinfo is None:
            d = d.replace(tzinfo=timezone.utc)
        return max(0, d.timestamp()-now)
    except (ValueError, TypeError, OverflowError):
        return 0

def query(endpoint, sql, fields, deadline):
    url=endpoint+'?'+urllib.parse.urlencode(dict(REQUEST='doQuery', LANG='ADQL', FORMAT='csv', QUERY=sql))
    for i in range(4):
        delay=max(0,blocked_until.get(endpoint,0)-time.monotonic())
        if time.monotonic()+delay >= deadline:
            raise TimeoutError('Provider cooldown exceeds audit budget')
        if delay:
            time.sleep(delay)
        try:
            request=urllib.request.Request(url,headers={'User-Agent':'SINTESYS/Gaia-scientific-audit','Accept':'text/csv'})
            with urllib.request.urlopen(request,timeout=min(60,max(1,deadline-time.monotonic()))) as r:
                assert r.status==200 and not r.headers.get('Content-Range'), 'Incomplete TAP transport'
                actual=urllib.parse.urlsplit(r.geturl())
                requested=urllib.parse.urlsplit(endpoint)
                assert actual.scheme=='https' and actual.netloc==requested.netloc, 'Unexpected provider redirect'
                raw=r.read()
                expected=r.headers.get('Content-Length')
                assert expected is None or int(expected)==len(raw), 'Incomplete response body'
                table=csv.reader(io.StringIO(raw.decode('utf-8-sig')),strict=True)
            assert [v.strip().lower() for v in next(table)]==fields, 'Unexpected TAP columns'
            rows=list(table)
            assert all(len(row)==len(fields) for row in rows), 'Malformed TAP rows'
            return rows
        except urllib.error.HTTPError as e:
            code=e.code
            retry=retry_after(e.headers.get('Retry-After'),time.time())
            e.close()
            if code not in (429,500,502,503,504):
                raise
            blocked_until[endpoint]=max(blocked_until.get(endpoint,0),time.monotonic()+max(retry,min(60,4*2**i)))
            if i==3:
                raise
        except urllib.error.URLError as e:
            if isinstance(e.reason,ssl.SSLError):
                raise
            blocked_until[endpoint]=max(blocked_until.get(endpoint,0),time.monotonic()+min(60,4*2**i))
            if i==3:
                raise
        except (TimeoutError,http.client.IncompleteRead):
            blocked_until[endpoint]=max(blocked_until.get(endpoint,0),time.monotonic()+min(60,4*2**i))
            if i==3:
                raise

def sweep(release,endpoint):
    deadline=time.monotonic()+420
    ra,dec=97.0957165,-65.5786149
    region=f"FROM {release}.gaia_source WHERE 1=CONTAINS(POINT('ICRS',ra,dec),CIRCLE('ICRS',{ra},{dec},{60/3600}))"
    def count():
        rows=query(endpoint,'SELECT COUNT(*) AS n '+region,['n'],deadline)
        assert len(rows)==1 and rows[0][0].isascii() and rows[0][0].isdigit()
        return int(rows[0][0])
    n=count()
    assert n>1,'Fixture must exercise multi-page retrieval'
    # Below the documented ESA synchronous row cap and guaranteed multiple pages.
    page=min(500,(n+1)//2)
    last=seen=pages=0
    first=None
    digest=hashlib.sha256()
    while True:
        rows=query(endpoint,f'SELECT TOP {page} {columns} {region} AND source_id > {last} ORDER BY source_id',cols,deadline)
        assert len(rows)<=page
        if not rows:
            break
        pages+=1
        for row in rows:
            assert row[0].isascii() and row[0].isdigit(),'Non-integral source_id'
            sid,r,d=int(row[0]),float(row[1]),float(row[2])
            assert last<sid<2**63 and 0<=r<360 and -90<=d<=90
            a,b=map(math.radians,(dec,d))
            h=math.sin((b-a)/2)**2+math.cos(a)*math.cos(b)*math.sin(math.radians(r-ra)/2)**2
            assert math.degrees(2*math.asin(math.sqrt(min(1,max(0,h)))))*3600<=60.001
            if first is None:
                first=str(sid)
            digest.update((str(sid)+'\n').encode('ascii'))
            last=sid
            seen+=1
            assert seen<=n
    assert pages>=2 and seen==n==count(),'Incomplete or changed provider table cone'
    return dict(release=release,status='verified',provider=endpoint,
        scope=f'{release}.gaia_source 60 arcsec at catalog epoch',
        rows=seen,pages=pages,first_source_id=first,last_source_id=str(last),
        source_id_sha256=digest.hexdigest(),terminal_page_verified=True)

def self_test():
    from unittest.mock import patch
    from email.utils import formatdate
    now=1800000000
    clock=[0.0]
    sleeps=[]
    urls=[]
    assert retry_after('12',now)==12
    assert retry_after(formatdate(now+31,usegmt=True),now)==31
    assert retry_after(formatdate(now-1,usegmt=True),now)==0
    assert retry_after('bad',now)==0
    def sleep(n):
        sleeps.append(n)
        clock[0]+=n
    class Response:
        status=200
        headers={}
        def __init__(self,b):
            self.b=b
        def geturl(self):
            return ESA
        def read(self):
            return self.b
        def __enter__(self):
            return self
        def __exit__(self,*args):
            pass
    def fake(*items):
        seq=iter(items)
        def open_(r,timeout):
            urls.append(r.full_url)
            item=next(seq)
            if isinstance(item,Exception):
                raise item
            return Response(item)
        return open_
    def err(code,headers):
        return urllib.error.HTTPError(ESA,code,'test',headers,None)
    with patch.object(time,'monotonic',lambda:clock[0]), patch.object(time,'time',lambda:now+clock[0]), patch.object(time,'sleep',sleep):
        with patch.object(urllib.request,'urlopen',fake(err(429,{'Retry-After':'12'}),err(503,{'Retry-After':formatdate(now+40,usegmt=True)}),TimeoutError('read'),b'n\n23\n')):
            assert query(ESA,'Q',['n'],100)==[['23']]
        assert sleeps==[12,28,16] and len(set(urls))==1
        with patch.object(urllib.request,'urlopen',fake(err(429,{'Retry-After':'120'}),b'n\n1\n')):
            try:
                query(ESA,'Q',['n'],70)
                raise RuntimeError('early retry')
            except TimeoutError:
                pass
        assert clock[0]==56
        blocked_until.clear()
        for malformed in (b'n\n1,2\n',b'wrong\n1\n',b'n\n"oops\n'):
            with patch.object(urllib.request,'urlopen',fake(malformed)):
                try:
                    query(ESA,'Q',['n'],100)
                    raise RuntimeError('malformed passed')
                except (AssertionError,csv.Error):
                    pass
        with patch.object(urllib.request,'urlopen',fake(b'source_id\n6329297646743821313\n6329297646743821314\n')):
            ids=[int(row[0]) for row in query(ESA,'Q',['source_id'],100)]
            assert ids[1]-ids[0]==1
        with patch.object(urllib.request,'urlopen',fake(b'source_id\n')):
            assert query(ESA,'Q',['source_id'],100)==[]
    source_ids=[6329297646743821313+i for i in range(3)]
    def mocked_sweep(ids):
        def fake_query(ep,sql,fields,deadline):
            if fields==['n']:
                return [['3']]
            last=int(sql.split('source_id > ')[1].split(' ')[0])
            size=int(sql.split('TOP ')[1].split(' ')[0])
            return [[str(i),'97.0957165','-65.5786149','','',''] for i in ids if i>last][:size]
        with patch.dict(globals(),{'query':fake_query}):
            return sweep('gaiadr3',ESA)
    ok=mocked_sweep(source_ids)
    assert ok['rows']==3 and ok['pages']==2 and ok['terminal_page_verified']
    for ids in ([source_ids[0],source_ids[0],source_ids[2]], [source_ids[1],source_ids[0],source_ids[2]]):
        try:
            mocked_sweep(ids)
            raise RuntimeError('duplicate/nonmonotonic passed')
        except AssertionError:
            pass
    blocked_until.clear()
    print('Deterministic Gaia retry/pagination regression passed')

def main():
    self_test()
    results=[]
    for release in ('gaiadr3','gaiadr4'):
        attempts=[]
        for endpoint in providers:
            try:
                result=sweep(release,endpoint)
                result['attempts']=attempts
                break
            except Exception as exc:
                attempts.append(dict(provider=endpoint,error=str(exc)))
                result=dict(release=release,status='unverified',attempts=attempts)
        results.append(result)
    print(json.dumps(results,indent=2))
    with open('gaia-live-results.json','w') as f:
        json.dump(results,f,indent=2)
    assert all(r['status']=='verified' for r in results),'One or more release cones not verified'

if __name__=='__main__':
    main()
