"""V4b R2 bounded collateral header-layout reader. Live CLI is metadata-only.
No row retrieval API, no target IDs, no full FITS, no raw output. Default refuses live.
"""
from __future__ import annotations
import argparse, base64, dataclasses, decimal, hashlib, http.client, json, math, pathlib, re, signal, ssl, struct, sys, time
from typing import Callable
D=decimal.Decimal
ROOT=pathlib.Path(__file__).parent
TOTAL=5_196_507_840
MAX_HEADER_REQUESTS=4
MAX_HEADER_BYTES=64*1024
MAX_BLOCK=2*1024*1024
MAX_ROW_PLAN=32*1024*1024
HEAD_receipt_sha='9bcb1e648a0d54db7ed75d1daa7bf92b56cc7116a10f4054035d262619f60cb2'
class Rejected(ValueError): pass
class NeedHeader(Exception): pass
def req(ok,reason):
    if not ok: raise Rejected(reason)
def sha(b):return hashlib.sha256(b).hexdigest()
@dataclasses.dataclass(frozen=True)
class Source:
    kind:str; path:str; total:int; etag:str; modified:str; first_sha:str; previous_header_sha:str
FROZEN=(
 Source('lvcol','/missions/tess/ffi/s0005/2018/319/3-4/tess2018319095959-s0005-lvcol-3-4-a-0125-s_col.fits',TOTAL,'"135bc6ac0-5c5da0a67a0df"','Mon, 28 Jun 2021 21:19:11 GMT','82384696dd45f12deddc46efe03f20b4548d1c45dba183fba4fbdac992bad54c','96ac8e158463d9e3d384445c097914ff491afb8a936f65fe4f62a09ccb4ec555'),
 Source('tvcol','/missions/tess/ffi/s0005/2018/319/3-4/tess2018319095959-s0005-tvcol-3-4-a-0125-s_col.fits',TOTAL,'"135bc6ac0-5c5da09e9e6f9"','Mon, 28 Jun 2021 21:19:03 GMT','39507809c5970040f7dadc1b10ce18b87610afa1024c7ab6c0cb78c79e1950f6','d60131bb0908a7cb949d105ee7f5b8cbe739328fcee15864ae50d556b95c5095'))
@dataclasses.dataclass(frozen=True)
class Response:
    status:int; headers:tuple[tuple[str,str],...]; body:bytes

def unique_header(headers,key,required=True):
    v=[b.strip() for a,b in headers if a.lower()==key.lower()]
    req(len(v)==1 if required else len(v)<=1,'HTTP_HEADER_MISSING_DUPLICATE')
    return v[0] if v else None

def validate_http(s,start,end,status,headers):
    req(type(start) is int and type(end) is int and 0<=start<=end<s.total,'RANGE_BOUNDS')
    req(status==206,'HTTP_NOT_206')
    n=end-start+1
    req(sum(len(a)+len(b)+4 for a,b in headers)<=16_384,'HTTP_HEADERS_CAP')
    req(unique_header(headers,'Content-Range')==f'bytes {start}-{end}/{s.total}','HTTP_RANGE_MISMATCH')
    req(unique_header(headers,'Content-Length')==str(n),'HTTP_LENGTH_MISMATCH')
    req(unique_header(headers,'ETag')==s.etag and unique_header(headers,'Last-Modified')==s.modified,'HTTP_REVISION_MISMATCH')
    req(unique_header(headers,'Content-Encoding',False) in (None,'identity'),'HTTP_ENCODING')
    req(unique_header(headers,'Transfer-Encoding',False) is None,'HTTP_TRANSFER_ENCODING')
    return n

def check_previous_receipts(path=ROOT/'V4-RAW-HTTP-HEADERS.json'):
    b=path.read_bytes();req(sha(b)==HEAD_receipt_sha,'PRIOR_RECEIPT_SHA')
    x=json.loads(b);req(set(x)=={s.kind for s in FROZEN},'PRIOR_RECEIPT_ROSTER')
    for s in FROZEN:
        q=x[s.kind];raw=base64.b64decode(q['base64_raw_http_headers'],validate=True)
        req(len(raw)==q['bytes']==492 and sha(raw)==q['sha256']==s.previous_header_sha,'PRIOR_HTTP_BYTES')
        blocks=[z for z in raw.decode('ascii').split('\r\n\r\n') if z.startswith('HTTP/')]
        req(len(blocks)==2 and blocks[0].startswith('HTTP/1.1 200 OK') and blocks[-1].startswith('HTTP/2 206 '),'PRIOR_HTTP_STATUS')
        lines=blocks[-1].split('\r\n');req(all(':' in l for l in lines[1:]),'PRIOR_HTTP_SYNTAX')
        h=tuple(tuple(l.split(':',1)) for l in lines[1:]);validate_http(s,0,8639,206,h)

# Live transport is private and can only be reached by stage1 scanner with the two frozen objects.
# Linux runner hard 20s deadline (including DNS/connect), connection timeout 12s.
def live_fetch(s,start,end):
    req(s in FROZEN,'LIVE_SOURCE_NOT_FROZEN')
    req((start==0 and end==8639) or (start>=8640 and start%2880==0 and end==start+2879),'LIVE_NOT_METADATA_BLOCK')
    req(end<MAX_HEADER_BYTES,'LIVE_METADATA_CAP')
    req(hasattr(signal,'setitimer'),'LIVE_DEADLINE_UNAVAILABLE')
    def timeout(*_):raise TimeoutError()
    old=signal.signal(signal.SIGALRM,timeout);signal.setitimer(signal.ITIMER_REAL,20)
    conn=None
    try:
        conn=http.client.HTTPSConnection('archive.stsci.edu',timeout=12,context=ssl.create_default_context())
        conn.request('GET',s.path,headers={'Range':f'bytes={start}-{end}','If-Range':s.etag,'Accept-Encoding':'identity','Connection':'close','User-Agent':'SINTESYS-research-metadata-V4b'})
        r=conn.getresponse();h=tuple(r.getheaders());n=validate_http(s,start,end,r.status,h)
        buf=bytearray()
        while len(buf)<n:
            part=r.read(min(4096,n-len(buf)));req(bool(part),'HTTP_BODY_SHORT');buf.extend(part)
        req(len(buf)==n,'HTTP_BODY_LENGTH')
        return Response(r.status,h,bytes(buf))
    except Rejected:raise
    except (TimeoutError,OSError,http.client.HTTPException,ValueError) as e:raise Rejected('HTTP_TRANSPORT_FAILURE') from None
    finally:
        if conn:conn.close()
        signal.setitimer(signal.ITIMER_REAL,0);signal.signal(signal.SIGALRM,old)

def val(s):
    s=s.strip()
    if s.startswith("'"):
        out=[];i=1
        while i<len(s):
            c=s[i];i+=1
            if c=="'":
                if i<len(s) and s[i]=="'":out.append("'");i+=1;continue
                req(not s[i:].strip() or s[i:].lstrip().startswith('/'),'FITS_STRING_TRAILING')
                return ''.join(out).strip()
            out.append(c)
        raise Rejected('FITS_STRING_UNCLOSED')
    t=s.split('/',1)[0].strip()
    if t in ('T','F'):return t=='T'
    if re.fullmatch(r'[+-]?\d+',t):return int(t)
    req(re.fullmatch(r'[+-]?(?:\d+(?:\.\d*)?|\.\d+)(?:[EeDd][+-]?\d+)?',t) is not None,'FITS_VALUE_INVALID')
    x=D(t.replace('D','E').replace('d','e'));req(x.is_finite(),'FITS_NONFINITE');return x

def header(data,offset):
    req(offset>=0 and offset%2880==0,'FITS_HEADER_ALIGNMENT')
    h={};order=[];i=offset
    while i+80<=len(data):
        c=data[i:i+80];i+=80;req(all(32<=v<=126 for v in c),'FITS_CARD_ASCII')
        s=c.decode('ascii');key=s[:8].rstrip()
        if key=='END':
            req(s[8:]==' '*72,'FITS_END_CARD');end=((i+2879)//2880)*2880
            if end>len(data):raise NeedHeader()
            req(data[i:end]==b' '*(end-i),'FITS_HEADER_PADDING')
            return h,order,end
        if key in ('','COMMENT','HISTORY'):continue
        req(re.fullmatch(r'[A-Z0-9_-]{1,8}',key) is not None and key not in ('CONTINUE','HIERARCH'),'FITS_KEY_UNSUPPORTED')
        req(s[:8]==key.ljust(8) and s[8:10]=='= ','FITS_CARD_LAYOUT')
        req(key not in h,'FITS_DUPLICATE_KEY');h[key]=val(s[10:]);order.append(key)
    raise NeedHeader()

def integer(v):return type(v) is int

def dec(v):
    req(type(v) in (int,D),'FITS_EXPECT_NUMERIC');x=D(v);req(x.is_finite() and len(x.as_tuple().digits)<=80 and abs(x.as_tuple().exponent)<=200,'FITS_NUMERIC_UNSUPPORTED');return x

def require_primary(s,h,o):
    req(o[:3]==['SIMPLE','BITPIX','NAXIS'] and h.get('SIMPLE') is True and integer(h.get('BITPIX')) and integer(h.get('NAXIS')) and h.get('BITPIX')==8 and h.get('NAXIS')==0,'FITS_PRIMARY_LAYOUT')
    req(h.get('EXTEND') is True and h.get('SIMDATA') is False,'FITS_PRIMARY_DOMAIN')
    expect={'TELESCOP':'TESS','SECTOR':5,'CAMERA':3,'CCD':4,'CCD_OUT':'A','COLLTRAL':s.kind,'DATA_REL':42,'PROCVER':'spoc-5.0.20-20201120','TSTART':D('1437.976928064489'),'TSTOP':D('1464.288028243709'),'DATE-OBS':'2018-11-15T11:25:37.401','DATE-END':'2018-12-11T18:53:36.456'}
    req(all(h.get(k)==v and (not integer(v) or integer(h.get(k))) for k,v in expect.items()),'FITS_PRIMARY_SCOPE_MISMATCH')
    req(not any(re.fullmatch(r'NAXIS\d+',k) for k in h),'FITS_PRIMARY_DATA_PRESENT')

@dataclasses.dataclass(frozen=True)
class Field:
    name:str; code:str; repeat:int; offset:int; width:int; dims:tuple[int,...]; scale:D; zero:D; null:int|None; unit:str
@dataclasses.dataclass(frozen=True)
class Layout:
    source_kind:str; table_start:int; row_width:int; nrows:int; pcount:int; theap:int; table_end:int; fields:tuple[Field,...]; clock:tuple; row_ranges:tuple[tuple[int,int],...]

def dimensions(v,repeat):
    if v is None:
        req(repeat==1,'FITS_TDIM_REQUIRED');return (1,)
    req(type(v) is str and re.fullmatch(r'\(\s*\d+(?:\s*,\s*\d+)*\s*\)',v) is not None,'FITS_TDIM_SYNTAX')
    ds=tuple(int(a) for a in v[1:-1].split(','));req(0<len(ds)<=8 and all(0<a<=repeat for a in ds) and math.prod(ds)==repeat,'FITS_TDIM_PRODUCT');return ds

def clock(h):
    req(h.get('TIMESYS')=='TDB' and type(h.get('TIMEUNIT')) is str and h['TIMEUNIT'].lower() in ('d','day','days'),'FITS_CLOCK_SYSTEM')
    ref=[]
    for a,b in [('JDREFI','JDREFF'),('BJDREFI','BJDREFF')]:
        if a in h or b in h:
            req(a in h and b in h and integer(h[a]),'FITS_CLOCK_REFERENCE');ref.append((h[a],dec(h[b])))
    req(bool(ref) and all(x==ref[0] for x in ref) and ref[0]==(2457000,D(0)),'FITS_CLOCK_REFERENCE')
    req(all(k in h for k in ('TIMEZERO','TIMEPIXR','TIMEDEL','TSTART','TSTOP')),'FITS_CLOCK_FIELD_MISSING')
    z,p,dt,t0,t1=(dec(h[k]) for k in ('TIMEZERO','TIMEPIXR','TIMEDEL','TSTART','TSTOP'))
    req(D(0)<=p<=D(1) and D(0)<dt<D(1) and (dt*D(86400)).quantize(D(1),rounding=decimal.ROUND_HALF_UP)==D(120),'FITS_CLOCK_CADENCE')
    req(t0==D('1437.976928064489') and t1==D('1464.288028243709') and t0<t1,'FITS_CLOCK_SCOPE')
    return ('TDB','d',ref[0][0],str(ref[0][1]),str(z),str(p),str(dt),str(t0),str(t1))

def schedule(start,width,n,total):
    req(n>=32 and width>0,'ROW_PLAN_DIMENSIONS');ranges=[];seen=set()
    for j in range(8):
        center=(2*j+1)*n//16;a=max(0,min(n-4,center-1));ix=set(range(a,a+4));req(not seen&ix,'ROW_PLAN_OVERLAP');seen|=ix
        lo=start+a*width;hi=lo+4*width-1;req(0<=lo<=hi<start+width*n<=total and hi-lo+1<=MAX_BLOCK,'ROW_PLAN_BOUNDS');ranges.append((lo,hi))
    req(sum(b-a+1 for a,b in ranges)<=MAX_ROW_PLAN//2,'ROW_PLAN_CAP'); return tuple(ranges)

def layout(s,h,o,start):
    req(o[:8]==['XTENSION','BITPIX','NAXIS','NAXIS1','NAXIS2','PCOUNT','GCOUNT','TFIELDS'] and h.get('XTENSION')=='BINTABLE' and integer(h.get('BITPIX')) and integer(h.get('NAXIS')) and h.get('BITPIX')==8 and h.get('NAXIS')==2,'FITS_BINTABLE_LAYOUT')
    req(h.get('ZTABLE') in (None,False) and h.get('ZIMAGE') in (None,False),'FITS_COMPRESSED_TABLE')
    req(h.get('SIMDATA') is False and h.get('CAMERA')==3 and h.get('CCD')==4 and h.get('SECTOR')==5 and h.get('CCD_OUT')=='A' and type(h.get('EXTNAME')) is str and h['EXTNAME'].upper()==f'{s.kind.upper()}_3_4_A','FITS_EXTENSION_SCOPE')
    for k in ('NAXIS1','NAXIS2','PCOUNT','GCOUNT','TFIELDS'):req(integer(h.get(k)),'FITS_TABLE_INTEGER')
    w,n,p,g,nf=(h[k] for k in ('NAXIS1','NAXIS2','PCOUNT','GCOUNT','TFIELDS'));req(w>0 and n>=32 and p>=0 and g==1 and nf==5,'FITS_TABLE_DIMENSIONS')
    req(w<=s.total and n<=s.total and p<=s.total and 0<=start<s.total and start%2880==0,'FITS_TABLE_BOUNDS')
    tb=w*n;heap=h.get('THEAP',tb);req(integer(heap) and tb<=heap<=tb+p and 0<=start<start+tb+p<=s.total,'FITS_HEAP_TABLE_BOUNDS')
    req(start>=8640,'INITIAL_RANGE_OVERLAPS_TABLE_NO_GO')
    req(((start+tb+p+2879)//2880)*2880==s.total,'FITS_SINGLE_BINTABLE_EXTENT_UNVERIFIED')
    expected=['TIME','CADENCENO',s.kind.upper()+'_RAW',s.kind.upper()+'_CAL',s.kind.upper()+'_ERR'];codes=['D','J','J','E','E'];fields=[];off=0
    for k in h:
        m=re.fullmatch(r'(TTYPE|TFORM|TUNIT|TDIM|TSCAL|TZERO|TNULL)(\d+)',k)
        if m:req(1<=int(m[2])<=nf,'FITS_FIELD_INDEX')
    for i,(name,code) in enumerate(zip(expected,codes),1):
        req(h.get(f'TTYPE{i}')==name,'FITS_TTYPE_IDENTITY')
        f=h.get(f'TFORM{i}');req(type(f) is str,'FITS_TFORM_MISSING');m=re.fullmatch(r'(\d*)([JED])',f);req(m is not None and m[2]==code,'FITS_TFORM_UNSUPPORTED')
        rep=int(m[1] or '1');req(0<rep<=w,'FITS_TFORM_REPEAT');req(i>2 or rep==1,'FITS_SCALAR_REPEAT')
        width=rep*({'J':4,'E':4,'D':8}[code]);req(off+width<=w,'FITS_COLUMN_BOUNDS')
        ds=dimensions(h.get(f'TDIM{i}'),rep);req(i<=2 or f'TDIM{i}' in h,'FITS_TDIM_REQUIRED')
        scale=dec(h.get(f'TSCAL{i}',1));zero=dec(h.get(f'TZERO{i}',0));req(scale!=0,'FITS_SCALE_ZERO')
        nul=h.get(f'TNULL{i}');req(nul is None or (code=='J' and integer(nul) and -2**31<=nul<2**31),'FITS_TNULL_INVALID')
        u=h.get(f'TUNIT{i}','');req(type(u) is str,'FITS_UNIT_INVALID')
        if i==1:req(re.fullmatch(r'(?:B?JD\s*-\s*2457000(?:\.0)?\s*,?\s*)?days?',u,flags=re.I) is not None or u.lower()=='d','FITS_TIME_COLUMN_UNIT')
        if i==2:req(u in ('','count','counts'),'FITS_CADENCE_COLUMN_UNIT')
        if i==3:req(u.upper()=='ADU','FITS_RAW_UNIT')
        if i>=4:req(u.lower() in ('dn/sec','dn/s'),'FITS_CAL_ERR_UNIT')
        fields.append(Field(name,code,rep,off,width,ds,scale,zero,nul,u));off+=width
    req(off==w and len({f.name for f in fields})==5 and fields[2].dims==fields[3].dims==fields[4].dims,'FITS_ROW_LAYOUT_SHAPE')
    return Layout(s.kind,start,w,n,p,heap,start+tb,tuple(fields),clock(h),schedule(start,w,n,s.total))

def scan(s,fetch:Callable):
    buf=b'';receipts=[]
    for j in range(MAX_HEADER_REQUESTS):
        lo=len(buf);hi=8639 if j==0 else lo+2879;req(hi+1<=MAX_HEADER_BYTES,'HEADER_CAP')
        r=fetch(s,lo,hi);n=validate_http(s,lo,hi,r.status,r.headers);req(type(r.body) is bytes and len(r.body)==n,'HTTP_BODY_LENGTH');d=sha(r.body)
        if j==0:req(d==s.first_sha,'INITIAL_PRIMARY_SHA')
        receipts.append({'start':lo,'end':hi,'sha256':d});buf+=r.body
        try:
            ph,po,end=header(buf,0);require_primary(s,ph,po);eh,eo,start=header(buf,end);v=layout(s,eh,eo,start)
            # Only headers examined. If the already-authorized first range incidentally
            # included data bytes, layout rejects before return; no such bytes are interpreted.
            # Raw buffer never returned or serialized.
            return v,receipts
        except NeedHeader:continue
    raise Rejected('HEADER_BLOCK_BUDGET_EXHAUSTED')

def compatible(a,b):
    req(a.nrows==b.nrows and a.clock==b.clock and a.fields[0].scale==b.fields[0].scale and a.fields[0].zero==b.fields[0].zero and a.fields[1].scale==b.fields[1].scale and a.fields[1].zero==b.fields[1].zero,'PAIRED_LAYOUT_CLOCK_MISMATCH')
    req(sum(j-i+1 for v in (a,b) for i,j in v.row_ranges)<=MAX_ROW_PLAN,'PAIRED_ROW_BUDGET')

# Pure synthetic-fixture functions only: no live data-row transport exists.
def decode_mock_field(data,f:Field):
    req(len(data)==f.width,'MOCK_FIELD_TRUNCATED');code={'J':'i','E':'f','D':'d'}[f.code];v=struct.unpack('>'+str(f.repeat)+code,data);out=[]
    for raw in v:
        if f.code=='J':
            if f.null is not None and raw==f.null:raise Rejected('MOCK_NULL_PRE_SCALE')
            with decimal.localcontext() as ctx:
                ctx.prec=512;x=D(raw)*f.scale+f.zero
            if f.name=='CADENCENO':req(x==x.to_integral_value(),'MOCK_CADENCE_NONINTEGER');out.append(int(x));continue
        else:
            req(math.isfinite(raw),'MOCK_NONFINITE_RAW')
            with decimal.localcontext() as ctx:
                ctx.prec=512;x=D.from_float(raw)*f.scale+f.zero
        req(x.is_finite(),'MOCK_NONFINITE_SCALED');out.append(x)
    return tuple(out)

def decode_mock_row(b,lay,primary_only=False):
    req(len(b)==lay.row_width,'MOCK_ROW_TRUNCATED');return {f.name:decode_mock_field(b[f.offset:f.offset+f.width],f) for f in (lay.fields[:3] if primary_only else lay.fields)}

def paired_mock(raw_a,raw_b,a,b):
    """Only synthetic tests: globally unique sampled cadence across blocks, complete stable membership."""
    req(len(raw_a)==len(raw_b)==32,'MOCK_PAIRED_ROW_COUNT');xa=[];yb=[];seen=set();prev=None;prev_time=None
    for ra,rb in zip(raw_a,raw_b):
        x=decode_mock_row(ra,a,True);y=decode_mock_row(rb,b,True);ca=x['CADENCENO'][0];cb=y['CADENCENO'][0];ta=x['TIME'][0];tb=y['TIME'][0]
        req(ca==cb and ta==tb and ca not in seen and (prev is None or ca>prev) and (prev_time is None or ta>prev_time),'MOCK_CADENCE_TIME_DUPLICATE_MISMATCH');seen.add(ca);prev=ca;prev_time=ta
        # All full arrays were decoded or rejected; never choose a posthoc membership mask.
        for rows,k,dst in ((x,a.source_kind.upper()+'_RAW',xa),(y,b.source_kind.upper()+'_RAW',yb)):
            z=sorted(rows[k]);n=len(z);req(n>0,'MOCK_EMPTY_RAW');med=(z[(n-1)//2]+z[n//2])/2;req(med.is_finite() and math.isfinite(float(med)),'MOCK_RAW_MEDIAN_INVALID');dst.append(float(med))
    return xa,yb

def centered_ols_mock(x,y):
    req(len(x)==len(y)==32 and all(math.isfinite(z) for z in x+y),'MOCK_OLS_INCOMPLETE');train=[i for i in range(32) if (i//4)%2==0]
    mx=math.fsum(x[i] for i in train)/len(train);my=math.fsum(y[i] for i in train)/len(train);sxx=math.fsum((x[i]-mx)**2 for i in train);sxy=math.fsum((x[i]-mx)*(y[i]-my) for i in train)
    req(math.isfinite(sxx) and sxx>0 and math.isfinite(sxy),'MOCK_OLS_RANK');b=sxy/sxx;req(math.isfinite(b),'MOCK_OLS_SLOPE')
    rows=[]
    for j in (1,3,5,7):
        affine=math.fsum((y[i]-(my+b*(x[i]-mx)))**2 for i in range(j*4,j*4+4));base=math.fsum((y[i]-my)**2 for i in range(j*4,j*4+4));req(math.isfinite(affine) and math.isfinite(base),'MOCK_OLS_SSE');rows.append((affine,base))
    return {'slope':b,'training_mean_x':mx,'training_mean_y':my,'holdout_sse':rows,'descriptive_improves':math.fsum(a for a,b in rows)<math.fsum(b for a,b in rows) and all(a<=b for a,b in rows)}

def main():
    ap=argparse.ArgumentParser();ap.add_argument('--metadata-only-live',action='store_true');args=ap.parse_args()
    if not args.metadata_only_live:raise SystemExit('REFUSED: stage1 live requires explicit independently approved invocation; no data-row mode exists.')
    try:
        check_previous_receipts();out=[scan(s,live_fetch) for s in FROZEN];compatible(out[0][0],out[1][0]);
        report={'scope':'DET_COMPONENT_METADATA_ONLY_NO_ROW_NO_H0','layouts':[{'kind':v.source_kind,'table_start':v.table_start,'row_width':v.row_width,'rows':v.nrows,'pcount':v.pcount,'theap':v.theap,'table_end':v.table_end,'clock':v.clock,'fields':[{**dataclasses.asdict(f),'scale':str(f.scale),'zero':str(f.zero)} for f in v.fields],'planned_row_range_bytes':sum(j-i+1 for i,j in v.row_ranges),'planned_blocks':len(v.row_ranges),'metadata_ranges':rs} for v,rs in out],'scientific_H0':False,'targeted_row_range_requests':0,'raw_output':False,'stage2_authorized':False}
        report.update(status='METADATA_LAYOUT_VERIFIED_NOT_SCIENTIFIC',single_bintable_extent_verified=True)
        print(json.dumps(report,indent=2,allow_nan=False))
    except (decimal.DecimalException,OverflowError,UnicodeError,TypeError,KeyError) as e:
        print(json.dumps({'scope':'DET_COMPONENT_METADATA_ONLY_NO_ROW_NO_H0','status':'NO_GO','reason':'UNSUPPORTED_MALFORMED_LAYOUT','targeted_row_range_requests':0,'stage2_authorized':False}));raise SystemExit(2)
    except Rejected as e:
        print(json.dumps({'scope':'DET_COMPONENT_METADATA_ONLY_NO_ROW_NO_H0','status':'NO_GO','reason':str(e),'targeted_row_range_requests':0,'stage2_authorized':False}));raise SystemExit(2)
if __name__=='__main__':main()
