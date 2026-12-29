import dataclasses
import unittest
import diagnose_hdus as d
import test_stage1_metadata as r

def cosmic(n=10):
    return [("XTENSION","BINTABLE"),("BITPIX",8),("NAXIS",2),("NAXIS1",12),("NAXIS2",n),("PCOUNT",0),("GCOUNT",1),("TFIELDS",4),("EXTNAME","COSMIC_RAY"),("EXTVER",1),("INHERIT",True),("SIMDATA",False),("TTYPE1","CADENCENO"),("TFORM1","J"),("TTYPE2","RAWX"),("TFORM2","I"),("TTYPE3","RAWY"),("TFORM3","I"),("TTYPE4","COSMIC_RAY"),("TFORM4","E")]
def fixture(kind="lvcol",n=10,cmod=lambda x:x,fmod=lambda x:x,pmod=lambda x:x,extra=0,tail=b""):
    s,b,off=r.fixture(kind,mod=fmod,pmod=pmod)
    cr=r.header(cmod(cosmic(n))+[("COMMENT","cosmic fixture")]*extra)
    cut=len(b);b+=cr+b"\0"*d.padded(12*n)+tail
    s=dataclasses.replace(s,total=len(b),first_sha=r.s.sha(b[:8640]))
    return s,b,off,cut,cut+len(cr)
class T(unittest.TestCase):
    def run_scan(self,s,b):
        seen=[]
        def fetch(s,a,z):
            seen.append((a,z))
            return r.response(s,b,a,z)
        return d.scan(s,fetch),seen
    def fail(self, f, reason):
        with self.assertRaisesRegex(r.s.Rejected,reason):f()
    def test_exact_two_hdu_positive(self):
        for kind in ("lvcol","tvcol"):
            s,b,off,cut,cstart=fixture(kind)
            x,seen=self.run_scan(s,b)
            self.assertEqual(seen,[(0,8639),(cut,cut+2879)])
            self.assertEqual(x["collateral"]["data_start"],off)
            self.assertEqual(x["cosmic"]["data_start"],cstart)
            self.assertEqual(x["cosmic"]["padded_object_end"],len(b))
            self.assertEqual(x["row_readiness"],"R2_DECLARED_FIRST_HDU_LAYOUT_READY_NOT_AUTHORIZED")
    def test_empty_cosmic(self):
        s,b,_,_,cstart=fixture(n=0);x,seen=self.run_scan(s,b)
        self.assertEqual(x["cosmic"]["rows"],0);self.assertEqual(cstart,len(b))
    def test_cosmic_header_multiblock(self):
        s,b,_,cut,cstart=fixture(extra=40);x,seen=self.run_scan(s,b)
        self.assertEqual(seen,[(0,8639),(cut,cut+2879),(cut+2880,cut+5759)])
        self.assertEqual(x["cosmic"]["data_start"],cstart)
    def test_wrong_extname(self):
        s,b,*_=fixture(cmod=lambda x:r.change(x,"EXTNAME","PIXELLIST"))
        self.fail(lambda:self.run_scan(s,b),"V5_COSMIC_IDENTITY")
    def test_wrong_width_form(self):
        s,b,*_=fixture(cmod=lambda x:r.change(x,"TFORM3","J"))
        self.fail(lambda:self.run_scan(s,b),"V5_COLUMN_FORM")
    def test_scope_conflict(self):
        s,b,*_=fixture(cmod=lambda x:x+[("CAMERA",1)])
        self.fail(lambda:self.run_scan(s,b),"V5_COSMIC_SCOPE_CONFLICT")
    def test_extra_extension(self):
        s,b,*_=fixture(tail=r.header(cosmic(0)))
        self.fail(lambda:self.run_scan(s,b),"V5_EXTRA_OR_TRUNCATED_HDU")
    def test_truncated_cosmic(self):
        s,b,*_=fixture();b=b[:-2880];s=dataclasses.replace(s,total=len(b))
        self.fail(lambda:self.run_scan(s,b),"V5_TABLE_(OVERFLOW|TRUNCATED)")
    def test_bad_first_extent_no_arbitrary_range(self):
        s,b,*_=fixture(fmod=lambda x:r.change(x,"NAXIS2",1000))
        seen=[]
        def fetch(s,a,z):seen.append((a,z));return r.response(s,b,a,z)
        self.fail(lambda:d.scan(s,fetch),"V5_TABLE_OVERFLOW");self.assertEqual(seen,[(0,8639)])
    def test_first_short_overlap(self):
        s,b,*_=fixture(fmod=lambda x:[(k,v) for k,v in x if k not in ("TUNIT1","TUNIT3","TUNIT4","TUNIT5","TDIM3","TDIM4","TDIM5")])
        self.fail(lambda:self.run_scan(s,b),"V5_INITIAL_RANGE_OVERLAPS_TABLE")
    def test_missing_cosmic(self):
        s,b,_=r.fixture();self.fail(lambda:self.run_scan(s,b),"V5_MISSING_COSMIC_HDU")
    def test_extra_advertised_primary_extensions(self):
        s,b,*_=fixture(pmod=lambda x:x+[("NEXTEND",3)])
        self.fail(lambda:self.run_scan(s,b),"V5_PRIMARY_NEXTEND")
    def test_reject_duplicate_card(self):
        s,b,*_=fixture(cmod=lambda x:x+[("EXTNAME","COSMIC_RAY")])
        self.fail(lambda:self.run_scan(s,b),"FITS_DUPLICATE_KEY")
    def test_metadata_only_clock_not_ready(self):
        s,b,*_=fixture(fmod=lambda x:r.remove(x,"TIMEZERO"));x,_=self.run_scan(s,b)
        self.assertIn("FITS_CLOCK_FIELD_MISSING",x["row_readiness"])
        self.assertEqual(x["cosmic"]["padded_object_end"],len(b))
    def test_http_changed_second_revision(self):
        s,b,_,cut,_=fixture()
        def fetch(s,a,z):return r.response(s,b,a,z,edit=lambda h:r.change(h,"ETag","bad") if a==cut else h)
        self.fail(lambda:d.scan(s,fetch),"HTTP_REVISION")
    def test_cosmic_budget(self):
        s,b,*_=fixture(extra=170);self.fail(lambda:self.run_scan(s,b),"V5_COSMIC_HEADER_BUDGET")
    def test_overlap_ledger(self):
        s,b,*_=fixture();budget=d.MetadataBudget(s,lambda s,a,z:r.response(s,b,a,z))
        budget.read(0,8639);self.fail(lambda:budget.read(5760,8639),"V5_REQUEST_OVERLAP")
if __name__=="__main__":unittest.main()
