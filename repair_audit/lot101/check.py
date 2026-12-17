from pathlib import Path
import struct, math, hashlib
for file,sector in [('sample.fits',1),('sector3.fits',3)]:
    b=Path(__file__).with_name(file).read_bytes()
    pos=0
    print(file,hashlib.sha256(b).hexdigest())
    for n in range(2):
        start=pos
        h={}
        while True:
            c=b[pos:pos+80].decode('ascii')
            pos+=80
            k=c[:8].strip()
            if k=='END':break
            if c[8:10]=='= ':
                v=c[10:].split(' /')[0].strip().strip("'").strip()
                assert h.setdefault(k,v)==v,k
        data=(pos+2879)//2880*2880
        size=0 if not n else int(h['NAXIS1'])*int(h['NAXIS2'])
        pos=(data+size+2879)//2880*2880
        assert pos<=len(b) and 'CHECKSUM' in h
        assert sum(x for x, in struct.iter_unpack('>I',b[start:pos]))%4294967295==0
        if not n:
            assert h['TICID']=='150428135' and int(h['SECTOR'])==sector and h['SIMDATA']=='F'
    assert h['TIMESYS']=='TDB' and h['TIMEREF']=='SOLARSYSTEM'
    assert h['TUNIT1']=='BJD - 2457000, days' and h['TIMEUNIT']=='d'
    assert int(h['BJDREFI'])==2457000 and float(h['BJDREFF'])==float(h.get('TIMEZERO',0))==0
    assert h['NAXIS1']=='100' and [h['TTYPE'+str(i)] for i in [1,8,9,10]]==['TIME','PDCSAP_FLUX','PDCSAP_FLUX_ERR','QUALITY']
    rows=int(h['NAXIS2'])
    t=[a for i in range(rows) for a,f,e,q in [struct.unpack_from('>d24xffi',b,data+i*100)] if q==0 and math.isfinite(a) and math.isfinite(f)]
    print(data,rows,len(t),min(t),max(t))
    assert (rows,len(t))=={1:(20076,18279),3:(19692,12370)}[sector]
    assert t==sorted(t)
    damaged=bytearray(b[start:pos])
    damaged[data-start]^=1
    assert sum(x for x, in struct.iter_unpack('>I',damaged))%4294967295!=0
