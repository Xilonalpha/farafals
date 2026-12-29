#!/usr/bin/env python3
"""Synthetic only: independent FITS CHECKSUM-only mechanism and references."""
import ctypes, hashlib, os, struct, sys, tempfile, unittest
from pathlib import Path
import numpy as np
from astropy.io import fits
BASE=Path(__file__).resolve().parent
sys.path.insert(0,str(BASE.parent/"fits-integrity-v1"))
import integrity_gate as raw
MASK=0xffffffff
BLOCK=2880
def ones(b):
    # Independent stdlib arithmetic for manually generated fixture, not numpy or Astropy.
    assert len(b)%4==0
    z=sum(v[0] for v in struct.iter_unpack(">I",b))
    while z>>32:z=(z&MASK)+(z>>32)
    return z
def allowed(c):return 48<=c<=57 or 65<=c<=90 or 97<=c<=122
def encode_complement(v):
    cls=[]
    for shift in (24,16,8,0):
        byte=(v>>shift)&255;q,r=divmod(byte,4);q+=48
        a=[q+r,q,q,q]
        for j in (0,2):
            while not (allowed(a[j]) and allowed(a[j+1])):
                a[j]+=1;a[j+1]-=1
                assert 0<=a[j+1] and a[j]<=127
        cls.append(a)
    out=[cls[i][j] for j in range(4) for i in range(4)]
    return bytes(out[-1:]+out[:-1])
def card(k,v=None):
    if v is None:s=k
    elif isinstance(v,str):s=f"{k:<8}= '{v:<8}'"
    elif isinstance(v,bool):s=f"{k:<8}= {('T' if v else 'F'):>20}"
    else:s=f"{k:<8}= {v:>20}"
    assert len(s)<=80
    return s.ljust(80).encode("ascii")
def make(path,payload,check=True,datasum=False):
    data=payload+b"\0"*((-len(payload))%BLOCK)
    cs=ones(data)
    cards=[card("SIMPLE",True),card("BITPIX",8),card("NAXIS",1 if payload else 0)]
    if payload:cards.append(card("NAXIS1",len(payload)))
    cards.extend([card("EXTEND",True),card("TICID",123),card("SECTOR",1),card("TELESCOP","TESS")])
    if datasum:cards.append(card("DATASUM",str(cs)))
    if check:cards.append(card("CHECKSUM","0000000000000000"))
    cards.append(card("END"))
    hdr=b"".join(cards);hdr+=b" "*((-len(hdr))%BLOCK)
    if check:
        total=ones(hdr+data)
        enc=encode_complement(MASK^total)
        hdr=hdr.replace(b"0000000000000000",enc,1)
        assert ones(hdr+data)==MASK
    path.write_bytes(hdr+data)
    return cs
def cf(path):
    # Exact official CFITSIO 4.8.0 library compiled at pinned tag commit by workflow.
    lib=ctypes.CDLL(os.environ["CFITSIO_REFERENCE_LIB"])
    ip=ctypes.POINTER(ctypes.c_int); vp=ctypes.c_void_p
    lib.ffopen.argtypes=[ctypes.POINTER(vp),ctypes.c_char_p,ctypes.c_int,ip];lib.ffopen.restype=ctypes.c_int
    lib.ffvcks.argtypes=[vp,ip,ip,ip];lib.ffvcks.restype=ctypes.c_int
    lib.ffclos.argtypes=[vp,ip];lib.ffclos.restype=ctypes.c_int
    h=vp();status=ctypes.c_int();d=ctypes.c_int();f=ctypes.c_int()
    assert lib.ffopen(ctypes.byref(h),os.fsencode(path),0,ctypes.byref(status))==0 and status.value==0
    try:
        assert lib.ffvcks(h,ctypes.byref(d),ctypes.byref(f),ctypes.byref(status))==0 and status.value==0
        return d.value,f.value
    finally:
        st=ctypes.c_int()
        assert lib.ffclos(h,ctypes.byref(st))==0 and st.value==0
def audit(path):
    before=hashlib.sha256(path.read_bytes()).hexdigest()
    rows=raw.raw_scan(path,dict(tic=123,sector=1));assert len(rows)==1
    r=rows[0];assert r["hdr"]==0 and r["dat"]==BLOCK and r["dat"]+r["span"]==path.stat().st_size
    with fits.open(path,mode="readonly",memmap=True) as hd:
        checksum=hd[0].verify_checksum()
    with fits.open(path,mode="readonly",memmap=True) as hd:
        datasum=hd[0].verify_datasum()
    ref=cf(path)
    assert hashlib.sha256(path.read_bytes()).hexdigest()==before
    return r["raw_checksum"],r["raw_datasum"],checksum,datasum,ref
class ChecksumOnly(unittest.TestCase):
    def run_fixture(self,data,check,datasum,expected):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";value=make(p,data,check,datasum)
            self.assertEqual(audit(p),expected)
            return value
    def test_published_encoding(self):
        self.assertEqual(encode_complement(0xCC3FDFE2),b"hcHjjc9ghcEghc9g")
    def test_checksum_only_nonzero_data_and_exact_mechanism(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";nonzero=make(p,b"\x01\x02\x03\x04\x05",True,False)
            self.assertEqual(nonzero,0x06020304)
            self.assertEqual(audit(p),("PASS","MISSING",0,2,(0,1)))
            with fits.open(p,mode="readonly",memmap=True) as hd:
                h=hd[0];orig=h.header["CHECKSUM"]
                self.assertNotEqual(h._calculate_checksum(np.uint32(0)),orig)
            with fits.open(p,mode="readonly",memmap=True) as hd:
                h=hd[0];orig=h.header["CHECKSUM"]
                self.assertEqual(h._calculate_checksum(np.uint32(nonzero)),orig)
            # Diagnostic of exact original Astropy branch only. No library patch.
    def test_checksum_only_empty_primary(self):
        self.assertEqual(self.run_fixture(b"",True,False,("PASS","MISSING",1,2,(0,1))),0)
    def test_checksum_only_nonempty_zero_data(self):
        self.assertEqual(self.run_fixture(b"\0"*5,True,False,("PASS","MISSING",1,2,(0,1))),0)
    def test_missing_both(self):
        self.run_fixture(b"\x01",False,False,("MISSING","MISSING",2,2,(0,0)))
    def test_explicit_datasum(self):
        self.run_fixture(b"\x01\x02\x03\x04\x05",True,True,("PASS","PASS",1,1,(1,1)))
    def test_datasum_only(self):
        self.run_fixture(b"\x01\x02",False,True,("MISSING","PASS",2,1,(1,0)))
    def test_one_bit_payload_change(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";make(p,b"\x01\x02\x03\x04\x05")
            a=bytearray(p.read_bytes());a[BLOCK]^=1;p.write_bytes(a)
            self.assertEqual(audit(p),("FAIL","MISSING",0,2,(0,-1)))
    def test_one_bit_padding_change(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";make(p,b"\x01\x02\x03\x04\x05")
            a=bytearray(p.read_bytes());a[-1]^=1;p.write_bytes(a)
            # Raw and CFITSIO must catch padding mutation; Astropy CHECKSUM-only
            # already fails because of omitted DATASUM, not a valid corruption test.
            self.assertEqual(audit(p),("FAIL","MISSING",0,2,(0,-1)))
    def test_truncation(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic.fits";make(p,b"\x01")
            p.write_bytes(p.read_bytes()[:-1])
            with self.assertRaises(raw.Gate):raw.raw_scan(p,dict(tic=123,sector=1))
if __name__=="__main__":unittest.main()
