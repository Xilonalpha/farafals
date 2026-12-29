import dataclasses, decimal, hashlib, math, pathlib, struct, unittest
import stage1_metadata as s
D=decimal.Decimal

def card(k,v=None):
    if k=='END':t='END'
    elif k=='COMMENT':t='COMMENT '+str(v)
    else:
        vv=('T' if v else 'F') if type(v) is bool else ("'"+v.replace("'","''")+"'" if type(v) is str else str(v))
        t=k.ljust(8)+'= '+vv
    assert len(t)<=80
    return t.ljust(80).encode('ascii')
def header(rows):
    b=b''.join(card(*x) for x in rows)+card('END');return b+b' '*((-len(b))%2880)
def primary(kind):return [('SIMPLE',True),('BITPIX',8),('NAXIS',0),('EXTEND',True),('SIMDATA',False),('TELESCOP','TESS'),('SECTOR',5),('CAMERA',3),('CCD',4),('CCD_OUT','A'),('COLLTRAL',kind),('DATA_REL',42),('PROCVER','spoc-5.0.20-20201120'),('TSTART',D('1437.976928064489')),('TSTOP',D('1464.288028243709')),('DATE-OBS','2018-11-15T11:25:37.401'),('DATE-END','2018-12-11T18:53:36.456')]
def extension(kind):
    return [('XTENSION','BINTABLE'),('BITPIX',8),('NAXIS',2),('NAXIS1',36),('NAXIS2',64),('PCOUNT',0),('GCOUNT',1),('TFIELDS',5),('SIMDATA',False),('CAMERA',3),('CCD',4),('SECTOR',5),('CCD_OUT','A'),('EXTNAME',kind.upper()+'_3_4_A'),('TIMESYS','TDB'),('TIMEUNIT','d'),('JDREFI',2457000),('JDREFF',D(0)),('TIMEZERO',D(0)),('TIMEPIXR',D('.5')),('TIMEDEL',D('.0013888888888888889')),('TSTART',D('1437.976928064489')),('TSTOP',D('1464.288028243709')),('TTYPE1','TIME'),('TFORM1','D'),('TUNIT1','JD - 2457000, days'),('TTYPE2','CADENCENO'),('TFORM2','J'),('TZERO2',2147483648),('TTYPE3',kind.upper()+'_RAW'),('TFORM3','2J'),('TDIM3','(2)'),('TUNIT3','ADU'),('TNULL3',-2147483648),('TTYPE4',kind.upper()+'_CAL'),('TFORM4','2E'),('TDIM4','(2)'),('TUNIT4','DN/sec'),('TTYPE5',kind.upper()+'_ERR'),('TFORM5','2E'),('TDIM5','(2)'),('TUNIT5','DN/sec')]
def fixture(kind='lvcol',mod=lambda x:x,pmod=lambda x:x,extra=0):
    p=header(pmod(primary(kind)));e=header(mod(extension(kind))+[('COMMENT','metadata fixture')]*extra);data=b'\0'*(36*64);data+=b'\0'*((-len(data))%2880);b=p+e+data
    src=s.Source(kind,'/mock',len(b),'"mock"','mock',s.sha(b[:8640]),'mock')
    return src,b,len(p)+len(e)
def change(rows,k,v):return [(a,v if a==k else b) for a,b in rows]
def remove(rows,k):return [(a,b) for a,b in rows if a!=k]
def response(src,body,start,end,status=206,edit=lambda h:h):
    h=[('Content-Range',f'bytes {start}-{end}/{src.total}'),('Content-Length',str(end-start+1)),('ETag',src.etag),('Last-Modified',src.modified)]
    return s.Response(status,tuple(edit(h)),body[start:end+1])
class Tests(unittest.TestCase):
 def scan(self,src,b):return s.scan(src,lambda src,a,z:response(src,b,a,z))
 def expect(self,fn,msg):
  with self.assertRaisesRegex(s.Rejected,msg):fn()
 def test_prior_receipts(self):s.check_previous_receipts()
 def test_valid_layout(self):
  src,b,offset=fixture();v,rr=self.scan(src,b);self.assertEqual((v.table_start,v.row_width,v.nrows,v.theap),(offset,36,64,2304));self.assertEqual(len(v.row_ranges),8);self.assertTrue(all(z-a+1==144 for a,z in v.row_ranges));self.assertEqual(rr[0]['sha256'],src.first_sha)
 def test_initial_range_overlaps_table(self):
  src,b,off=fixture(mod=lambda r:remove(remove(remove(remove(remove(remove(remove(r,'TUNIT1'),'TUNIT3'),'TUNIT4'),'TUNIT5'),'TDIM3'),'TDIM4'),'TDIM5'));self.assertEqual(off,5760);self.expect(lambda:self.scan(src,b),'INITIAL_RANGE_OVERLAPS_TABLE_NO_GO')
 def test_extra_hdu_or_trailing_bytes_rejected(self):
  src,b,_=fixture();extra=b+b' '*2880;src=dataclasses.replace(src,total=len(extra),first_sha=s.sha(extra[:8640]));self.expect(lambda:self.scan(src,extra),'FITS_SINGLE_BINTABLE_EXTENT_UNVERIFIED')
 def test_additional_header_only_fetch(self):
  src,b,offset=fixture(extra=45);seen=[]
  def fetch(src,a,z):seen.append((a,z));return response(src,b,a,z)
  v,rr=s.scan(src,fetch);self.assertEqual(v.table_start,offset);self.assertGreater(len(seen),1);self.assertTrue(all(z<offset for a,z in seen));self.assertEqual(seen[0],(0,8639));self.assertTrue(all(z-a+1==2880 for a,z in seen[1:]))
 def test_header_budget_exhaustion(self):
  src,b,_=fixture(extra=300);self.expect(lambda:self.scan(src,b),'HEADER_BLOCK_BUDGET')
 def test_http200(self):
  src,b,_=fixture();self.expect(lambda:s.scan(src,lambda src,a,z:response(src,b,a,z,status=200)),'HTTP_NOT_206')
 def test_http_wrong_range(self):
  src,b,_=fixture();self.expect(lambda:s.scan(src,lambda src,a,z:response(src,b,a,z,edit=lambda h:change(h,'Content-Range','bytes 1-8640/99'))),'HTTP_RANGE')
 def test_http_duplicate_length(self):
  src,b,_=fixture();self.expect(lambda:s.scan(src,lambda src,a,z:response(src,b,a,z,edit=lambda h:h+[('content-length','8640')])),'HTTP_HEADER_MISSING_DUPLICATE')
 def test_http_changed_rev(self):
  src,b,_=fixture();self.expect(lambda:s.scan(src,lambda src,a,z:response(src,b,a,z,edit=lambda h:change(h,'ETag','"changed"'))),'HTTP_REVISION')
 def test_http_encoding(self):
  src,b,_=fixture();self.expect(lambda:s.scan(src,lambda src,a,z:response(src,b,a,z,edit=lambda h:h+[('Content-Encoding','gzip')])),'HTTP_ENCODING')
 def test_http_transfer_encoding(self):
  src,b,_=fixture();self.expect(lambda:s.scan(src,lambda src,a,z:response(src,b,a,z,edit=lambda h:h+[('Transfer-Encoding','chunked')])),'HTTP_TRANSFER_ENCODING')
 def test_http_short_body(self):
  src,b,_=fixture();self.expect(lambda:s.scan(src,lambda src,a,z:dataclasses.replace(response(src,b,a,z),body=b[:100])),'HTTP_BODY_LENGTH')
 def test_initial_sha(self):
  src,b,_=fixture();self.expect(lambda:self.scan(dataclasses.replace(src,first_sha='x'),b),'INITIAL_PRIMARY_SHA')
 def test_primary_keyword_exact(self):
  src,b,_=fixture(pmod=lambda r:change(r,'COLLTRAL','wrong'));self.expect(lambda:self.scan(src,b),'FITS_PRIMARY_SCOPE')
 def test_primary_bad_padding(self):
  src,b,_=fixture();bad=b[:2000]+b'X'+b[2001:];src=dataclasses.replace(src,first_sha=s.sha(bad[:8640]));self.expect(lambda:self.scan(src,bad),'FITS_HEADER_PADDING')
 def test_duplicate_keyword(self):
  src,b,_=fixture(mod=lambda r:r+[('NAXIS1',36)]);self.expect(lambda:self.scan(src,b),'FITS_DUPLICATE_KEY')
 def test_duplicate_field_identity(self):
  src,b,_=fixture(mod=lambda r:change(r,'TTYPE4','LVCOL_RAW'));self.expect(lambda:self.scan(src,b),'FITS_TTYPE_IDENTITY')
 def test_variable_length_reject(self):
  src,b,_=fixture(mod=lambda r:change(r,'TFORM3','1PJ(2)'));self.expect(lambda:self.scan(src,b),'FITS_TFORM_UNSUPPORTED')
 def test_bad_tdim(self):
  src,b,_=fixture(mod=lambda r:change(r,'TDIM3','(3)'));self.expect(lambda:self.scan(src,b),'FITS_TDIM_PRODUCT')
 def test_bad_theap(self):
  src,b,_=fixture(mod=lambda r:r+[('THEAP',2303)]);self.expect(lambda:self.scan(src,b),'FITS_HEAP_TABLE_BOUNDS')
 def test_row_width_mismatch(self):
  src,b,_=fixture(mod=lambda r:change(r,'NAXIS1',37));self.expect(lambda:self.scan(src,b),'FITS_(ROW_LAYOUT_SHAPE|HEAP_TABLE_BOUNDS)')
 def test_compressed_reject(self):
  src,b,_=fixture(mod=lambda r:r+[('ZTABLE',True)]);self.expect(lambda:self.scan(src,b),'FITS_COMPRESSED_TABLE')
 def test_clock_missing(self):
  src,b,_=fixture(mod=lambda r:remove(r,'TIMEZERO'));self.expect(lambda:self.scan(src,b),'FITS_CLOCK_FIELD_MISSING')
 def test_clock_conflict(self):
  src,b,_=fixture(mod=lambda r:r+[('BJDREFI',2450000),('BJDREFF',0)]);self.expect(lambda:self.scan(src,b),'FITS_CLOCK_REFERENCE')
 def test_wrong_cadence(self):
  src,b,_=fixture(mod=lambda r:change(r,'TIMEDEL',D('.00023148148')));self.expect(lambda:self.scan(src,b),'FITS_CLOCK_CADENCE')
 def test_clock_pixr(self):
  src,b,_=fixture(mod=lambda r:change(r,'TIMEPIXR',1.5));self.expect(lambda:self.scan(src,b),'FITS_CLOCK_CADENCE')
 def test_tnull_bad_range(self):
  src,b,_=fixture(mod=lambda r:change(r,'TNULL3',2147483648));self.expect(lambda:self.scan(src,b),'FITS_TNULL_INVALID')
 def test_tnull_before_scale(self):
  src,b,_=fixture();v,_=self.scan(src,b);f=dataclasses.replace(v.fields[2],zero=D(999999999999999999999));self.expect(lambda:s.decode_mock_field(struct.pack('>2i',-2147483648,1),f),'MOCK_NULL_PRE_SCALE')
 def test_big_endian_cadence_offset(self):
  src,b,_=fixture();v,_=self.scan(src,b);self.assertEqual(s.decode_mock_field(struct.pack('>i',-2147483647),v.fields[1]),(1,));self.assertEqual(s.decode_mock_field(struct.pack('>2i',-2,3),v.fields[2]),(D(-2),D(3)))
 def test_layout_compatibility(self):
  a,b,_=fixture();v,_=self.scan(a,b);a,b,_=fixture('tvcol');w,_=self.scan(a,b);s.compatible(v,w);self.expect(lambda:s.compatible(v,dataclasses.replace(w,nrows=65)),'PAIRED_LAYOUT_CLOCK_MISMATCH')
 def row(self,i,raw1=None,cal_bad=False):return struct.pack('>di2i2f2f',1438+i/720,-2147483648+i,raw1 if raw1 is not None else i,i+2,float('nan') if cal_bad else 1,2,1,1)
 def paired_layout(self):
  src,b,_=fixture();a,_=self.scan(src,b);src,b,_=fixture('tvcol');c,_=self.scan(src,b);return a,c
 def test_stable_complete_raw(self):
  a,b=self.paired_layout();rr=[self.row(i) for i in range(32)];x,y=s.paired_mock(rr,rr,a,b);self.assertEqual(x,[i+1 for i in range(32)]);bad=list(rr);bad[20]=self.row(20,-2147483648);self.expect(lambda:s.paired_mock(bad,rr,a,b),'MOCK_NULL_PRE_SCALE')
 def test_global_cadence_duplicate(self):
  a,b=self.paired_layout();rr=[self.row(i) for i in range(32)];rr[20]=self.row(4);self.expect(lambda:s.paired_mock(rr,rr,a,b),'MOCK_CADENCE_TIME_DUPLICATE')
 def test_diagnostic_failure_separate(self):
  a,b=self.paired_layout();rr=[self.row(i,cal_bad=(i==4)) for i in range(32)];s.paired_mock(rr,rr,a,b);self.expect(lambda:s.decode_mock_row(rr[4],a),'MOCK_NONFINITE_RAW')
 def test_centered_ols_training_holdout(self):
  x=list(map(float,range(32)));y=[2*i+5 for i in x];a=s.centered_ols_mock(x,y);self.assertAlmostEqual(a['slope'],2);self.assertTrue(a['descriptive_improves']);z=[(10000 if (i//4)%2 else y[i]) for i in range(32)];b=s.centered_ols_mock(x,z);self.assertEqual(a['slope'],b['slope']);self.assertFalse(b['descriptive_improves'])
 def test_ols_rank_zero(self):self.expect(lambda:s.centered_ols_mock([1.]*32,[2.]*32),'MOCK_OLS_RANK')
 def test_http_overlong_body(self):
  src,b,_=fixture();self.expect(lambda:s.scan(src,lambda src,a,z:dataclasses.replace(response(src,b,a,z),body=b[:8641])),'HTTP_BODY_LENGTH')
 def test_no_nonfinite_header(self):
  self.expect(lambda:s.val('NaN'),'FITS_VALUE_INVALID')
 def test_row_budget_rejected(self):
  self.expect(lambda:s.schedule(2880,600000,64,100000000),'ROW_PLAN_BOUNDS')
 def test_time_duplicate_not_cadence_duplicate(self):
  a,b=self.paired_layout();rr=[self.row(i) for i in range(32)];rr[20]=rr[19][:8]+rr[20][8:];self.expect(lambda:s.paired_mock(rr,rr,a,b),'MOCK_CADENCE_TIME_DUPLICATE')
 def test_no_live_cli_default(self):
  import subprocess,sys
  r=subprocess.run([sys.executable,str(pathlib.Path(s.__file__))],capture_output=True,timeout=3);self.assertNotEqual(r.returncode,0);self.assertIn(b'no data-row mode exists',r.stderr)
if __name__=='__main__':unittest.main()
