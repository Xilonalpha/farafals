import dataclasses, unittest
import diagnose_units as d
import test_stage1_metadata as r

def fixture(unit="count",kind="lvcol",mod=lambda x:x):
    rows=r.extension(kind)
    for k,v in [("NAXIS1",274308),("NAXIS2",18944),("TFORM3","22858J"),("TFORM4","22858E"),("TFORM5","22858E"),("TDIM3","(11,2078)"),("TDIM4","(11,2078)"),("TDIM5","(11,2078)"),("TUNIT3",unit),("TNULL3",-1)]:
        rows=r.change(rows,k,v)
    rows += [("LVCSA",1),("LVCEA",11),("TVCSA",100, ),("TVCEA",110),("SCICOLHA",True)]
    rows=mod(rows)
    p=r.header(r.primary(kind));e=r.header(rows)
    while len(p)+len(e)<11520:
        rows.append(("COMMENT","fixture padding"));e=r.header(rows)
    assert len(p)+len(e)==11520
    b=p+e
    s=r.s.Source(kind,"/mock",5196507840,'"mock"','mock',r.s.sha(b[:8640]),'mock')
    sha=(r.s.sha(b[:8640]),r.s.sha(b[8640:]))
    return s,b,sha
class U(unittest.TestCase):
    def run_scan(self,s,b,sha):
        seen=[]
        def fetch(s,a,z):seen.append((a,z));return r.response(s,b,a,z)
        out=d.scan(s,fetch,sha);self.assertEqual(seen,list(d.RANGES));return out
    def test_count_exact_documented(self):
        for kind in ("lvcol","tvcol"):
            x=self.run_scan(*fixture(kind=kind));self.assertEqual(x["raw_unit_mapping"],"COUNT_DOCUMENTED_DIGITAL_NUMBERS_ADU_NO_RESCALE");self.assertEqual(x["metadata_blockers"],[])
    def test_adu(self):self.assertEqual(self.run_scan(*fixture(unit="ADU"))["raw_unit_mapping"],"ADU_AS_DECLARED")
    def test_wrong_unit_and_multiple_missing(self):
        x=self.run_scan(*fixture(unit="electrons",mod=lambda z:r.remove(r.remove(z,"TIMEUNIT"),"TIMEZERO")))
        self.assertIn("RAW_UNIT_NOT_DOCUMENTED_ADU_OR_COUNT",x["metadata_blockers"]);self.assertIn("CLOCK_GLOBAL_TIMEUNIT_UNVERIFIED",x["metadata_blockers"]);self.assertIn("CLOCK_TIMEZERO_MISSING",x["metadata_blockers"])
    def test_unrecognized_free_text_not_echoed(self):
        x=self.run_scan(*fixture(unit="arbitrary raw header text"))
        self.assertEqual(x["columns"]["LVCOL_RAW"]["unit"],"OTHER");self.assertNotIn("arbitrary",str(x))
    def test_mapping_not_physical_transport(self):
        x=self.run_scan(*fixture(mod=lambda z:r.change(z,"LVCEA",9)));self.assertIn("SERIAL_COLUMN_RANGE_MEMBERSHIP_UNVERIFIED",x["metadata_blockers"]);self.assertFalse(x["full_aperture_transport_verified"])
    def test_additional_clock_not_guessed(self):
        x=self.run_scan(*fixture(mod=lambda z:z+[("TIMEOFFS",1)]));self.assertIn("ADDITIONAL_CLOCK_CARD_REQUIRES_REVIEW:TIMEOFFS",x["metadata_blockers"])
    def test_unexpected_hash(self):
        s,b,sha=fixture();seen=[]
        def fetch(s,a,z):seen.append((a,z));return r.response(s,b,a,z)
        with self.assertRaisesRegex(r.s.Rejected,"V6_PREVIOUS_HEADER_SHA"):d.scan(s,fetch,("wrong",sha[1]))
        self.assertEqual(seen,[(0,8639)])
    def test_changed_second_hash(self):
        s,b,sha=fixture()
        with self.assertRaisesRegex(r.s.Rejected,"V6_PREVIOUS_HEADER_SHA"):d.scan(s,lambda s,a,z:r.response(s,b,a,z),(sha[0],"wrong"))
    def test_wrong_structure(self):
        s,b,sha=fixture(mod=lambda z:r.change(z,"NAXIS2",18943))
        with self.assertRaisesRegex(r.s.Rejected,"V6_PRIOR_STRUCTURE"):d.scan(s,lambda s,a,z:r.response(s,b,a,z),sha)
if __name__=="__main__":unittest.main()
