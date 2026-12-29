import dataclasses,math,struct,unittest
import paired_rows as v
r=v.r2

def row(i,value=None,*,null=False,t=None,c=None):
    val=i+5 if value is None else value
    raw=struct.pack(">i",val)*v.RAW
    if null:raw=struct.pack(">i",-1)+raw[4:]
    return struct.pack(">di",i/720 if t is None else t,i if c is None else c)+raw+b"\0"*(v.RAW*8)
def block(j,scale=1,offset=0):
    return b"".join(row(j*4+i,(j*4+i+5)*scale+offset) for i in range(4))
def fake(s,a,b,body,*,status=206,etag=None):
    h=(("Content-Range",f"bytes {a}-{b}/{s.total}"),("Content-Length",str(b-a+1)),("ETag",s.etag if etag is None else etag),("Last-Modified",s.modified))
    return r.Response(status,h,body)
class V7(unittest.TestCase):
    def failure(self,f,reason):
        with self.assertRaisesRegex(r.Rejected,reason):f()
    def test_exact_binding_schedule(self):v.check_binding();self.assertEqual(v.RANGES,v.EXPECTED_RANGES)
    def test_full_fixed_sample_and_holdout(self):
        report={"attempts":[]}
        seen=[]
        def fetch(s,a,b):
            j=v.RANGES.index((a,b));seen.append((s.kind,j));return fake(s,a,b,block(j,2 if s.kind=="tvcol" else 1,3 if s.kind=="tvcol" else 0))
        v.scan(fetch,report)
        self.assertEqual(seen,[(k,j) for j in range(8) for k in ("lvcol","tvcol")])
        self.assertEqual(report["result"]["paired_rows"],32)
        self.assertEqual(report["result"]["raw_members_examined_both"],2*32*22858)
        self.assertEqual(report["result"]["affine_total_sse"],0)
        self.assertTrue(report["result"]["descriptive_improves"])
        self.assertEqual(sum(x["requested_bytes"] for x in report["attempts"]),17_555_712)
        self.assertNotIn("training_mean_x",report["result"])
    def test_wrong_revision_aborts(self):
        report={"attempts":[]}
        self.failure(lambda:v.scan(lambda s,a,b:fake(s,a,b,b"",etag="wrong"),report),"HTTP_REVISION")
        self.assertEqual(len(report["attempts"]),1)
    def test_invalid_fetch_size(self):
        report={"attempts":[]}
        self.failure(lambda:v.scan(lambda s,a,b:fake(s,a,b,b"x"),report),"V7_HTTP_BODY_LENGTH")
        self.assertEqual(len(report["attempts"]),1)
    def test_http200_never_fallback(self):
        report={"attempts":[]}
        self.failure(lambda:v.scan(lambda s,a,b:fake(s,a,b,b"",status=200),report),"HTTP_NOT_206")
        self.assertEqual(len(report["attempts"]),1)
    def test_null_raw_stored(self):self.failure(lambda:v.decode_row(row(1,null=True)),"V7_RAW_STORED_TNULL")
    def test_zero_raw_is_valid(self):self.assertEqual(v.decode_row(row(1,0))[3],0)
    def test_nonfinite_time(self):self.failure(lambda:v.decode_row(row(1,t=float("nan"))),"V7_INVALID_STORED_TIME_OR_CADENCE")
    def test_negative_cadence(self):self.failure(lambda:v.decode_row(row(1,c=-1)),"V7_INVALID_STORED_TIME_OR_CADENCE")
    def test_stored_time_bits_mismatch(self):
        a=row(0,t=0.0)+b"".join(row(i) for i in range(1,4))
        b=row(0,t=-0.0)+b"".join(row(i) for i in range(1,4))
        self.failure(lambda:v.PairState().add(a,b),"V7_STORED_PAIR_MISMATCH")
    def test_cross_block_duplicate(self):
        s=v.PairState();a=block(0);s.add(a,a);self.failure(lambda:s.add(a,a),"V7_STORED_SAMPLE_ORDER_DUPLICATE")
    def test_incomplete(self):self.failure(v.PairState().finish,"V7_INCOMPLETE_SAMPLE")
    def test_null_aborts_no_new_block(self):
        report={"attempts":[]}
        def fetch(s,a,b):return fake(s,a,b,row(0,null=True)+b"".join(row(i) for i in range(1,4)))
        self.failure(lambda:v.scan(fetch,report),"V7_RAW_STORED_TNULL");self.assertEqual(len(report["attempts"]),2)
    def test_non_improvement(self):
        s=v.PairState()
        for j in range(8):
            a=block(j);b=block(j) if j%2==0 else block(j,-1,100)
            s.add(a,b)
        self.assertFalse(s.finish()["descriptive_improves"])
if __name__=="__main__":unittest.main()
