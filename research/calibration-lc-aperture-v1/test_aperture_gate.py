import tempfile,unittest,struct
from pathlib import Path
import numpy as np
from astropy.io import fits
import aperture_gate as g
def make(path,edit=None,checksum=True):
    # Synthetic format-only fixtures, never astronomical observations.
    def mark(h,name):
        h["EXTNAME"]=name
        for k,v in {"EXTVER":1,"TELESCOP":"TESS","INSTRUME":"TESS Photometer","OBJECT":"TIC 42","TICID":42,
                    "SIMDATA":False,"RADESYS":"ICRS","RA_OBJ":9.0,"DEC_OBJ":-10.0}.items():h[k]=v
    p=fits.PrimaryHDU()
    mark(p.header,"PRIMARY")
    for k,v in {"SECTOR":1,"CAMERA":4,"CCD":3,"DATA_REL":42,"PROCVER":"synthetic","FILEVER":"1.0","ORIGIN":"synthetic",
                "DATE":"2020-01-01","DATE-OBS":"2018-01-01","DATE-END":"2018-01-02","TSTART":1000.0,"TSTOP":1001.0}.items():p.header[k]=v
    l=fits.BinTableHDU.from_columns([]);mark(l.header,"LIGHTCURVE")
    for k,v in {"INHERIT":True,"TIMESYS":"TDB","TIMEUNIT":"d","BJDREFI":2457000,"BJDREFF":0.0,"TIMEPIXR":.5,"TIMEDEL":120/86400,
                "TSTART":1000.0,"TSTOP":1001.0,"DATE-OBS":"2018-01-01","DATE-END":"2018-01-02"}.items():l.header[k]=v
    a=fits.ImageHDU(np.array([[259,261],[267,257]],dtype=np.int32));mark(a.header,"APERTURE")
    for k,v in {"INHERIT":True,"NPIXSAP":2,"NPIXMISS":0,"WCSAXES":2,"CTYPE1":"RA---TAN","CTYPE2":"DEC--TAN",
                "CUNIT1":"deg","CUNIT2":"deg","CRPIX1":1.0,"CRPIX2":1.0,"CRVAL1":9.0,"CRVAL2":-10.0,
                "CDELT1":-.006,"CDELT2":.006,"PC1_1":1.0,"PC1_2":0.0,"PC2_1":0.0,"PC2_2":1.0,
                "WCSNAMEP":"PHYSICAL","WCSAXESP":2,"CTYPE1P":"RAWX","CTYPE2P":"RAWY","CUNIT1P":"PIXEL","CUNIT2P":"PIXEL",
                "CRPIX1P":1,"CRPIX2P":1,"CRVAL1P":10,"CRVAL2P":20,"CDELT1P":1.0,"CDELT2P":1.0}.items():a.header[k]=v
    if edit:edit(p,l,a)
    fits.HDUList([p,l,a]).writeto(path,checksum=checksum)
    return {"tic":42,"sector":1,"bytes":path.stat().st_size,"sha256":g.raw.sha(path)}
class Tests(unittest.TestCase):
    def check(self,edit=None,checksum=True):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic-format.fits";r=make(p,edit,checksum)
            return g.audit(p,r)
    def reject(self,edit,code,checksum=True):
        with self.assertRaises((g.Gate,g.raw.Gate)) as e:self.check(edit,checksum)
        self.assertEqual(e.exception.code,code)
    def test_exact_mask_and_physical_order(self):
        r=self.check()
        self.assertEqual(r["geometry"]["selected_zero_based_xy"],[(0,0),(0,1)])
        self.assertEqual(r["geometry"]["selected_physical_rawx_rawy"],[(10,20),(10,21)])
        self.assertEqual(r["verified_core_checksums"],3)
        self.assertFalse(r["physical_vetting"])
        self.assertIsNone(r["matching_tpf_aperture_equality"])
        self.assertIsNone(r["actual_cadence_time_coverage"])
        self.assertIsNone(r["celestial_wcs_uncertainty"])
    def test_extension_identity(self):
        self.reject(lambda p,l,a:a.header.__setitem__("TICID",43),"HEADER_IDENTITY")
        self.reject(lambda p,l,a:a.header.__setitem__("SIMDATA",True),"HEADER_IDENTITY")
        self.reject(lambda p,l,a:p.header.__setitem__("CCD",5),"HEADER_IDENTITY")
        for k,bad in (("SECTOR",2),("CAMERA",3),("CCD",4),("DATA_REL",43)):
            self.reject(lambda p,l,a:a.header.__setitem__(k,bad),"HEADER_IDENTITY")
            self.reject(lambda p,l,a:l.header.__setitem__(k,bad),"HEADER_IDENTITY")
        r=self.check(lambda p,l,a:a.header.__setitem__("CCD",3))
        self.assertEqual(r["headers"][2]["CCD"],"3")
    def test_time_reference_and_interval(self):
        self.reject(lambda p,l,a:l.header.__setitem__("TIMESYS","UTC"),"TIME_DECLARATION")
        self.reject(lambda p,l,a:l.header.__setitem__("TSTART",999.0),"TIME_DECLARATION")
        self.reject(lambda p,l,a:l.header.__setitem__("TIMEDEL",60/86400),"TIME_DECLARATION")
    def test_mask_flag_and_counts(self):
        self.reject(lambda p,l,a:a.data.__setitem__((0,0),2),"MASK_FLAGS")
        self.reject(lambda p,l,a:a.data.__setitem__((0,0),1027),"MASK_FLAGS")
        self.reject(lambda p,l,a:a.header.__setitem__("NPIXSAP",3),"MASK_COUNT")
        self.reject(lambda p,l,a:a.header.__setitem__("NPIXMISS",1),"MASK_COUNT")
    def test_wcs_declarations(self):
        self.reject(lambda p,l,a:a.header.__delitem__("PC1_1"),"WCS_DECLARATION")
        self.reject(lambda p,l,a:a.header.__setitem__("PC2_2",0.0),"WCS_DECLARATION")
        self.reject(lambda p,l,a:a.header.__setitem__("CTYPE1P","RA---TAN"),"WCS_DECLARATION")
        self.reject(lambda p,l,a:a.header.__setitem__("WCSAXESP",3),"WCS_DECLARATION")
        for k,v in (("PC1_2P",.1),("CD1_1P",2.),("CROTA2P",45.0),("CD1_1",.001),("PC3_1",.5),("CROTA2",45.),("A_ORDER",2),("A_1_1",.01),("PV1_0",.1)):
            self.reject(lambda p,l,a:a.header.__setitem__(k,v),"WCS_DECLARATION")
    def test_missing_checksums_not_waived(self):
        self.reject(None,"DECLARED_INTEGRITY",checksum=False)
    def test_modified_bytes_blocked(self):
        with tempfile.TemporaryDirectory() as d:
            p=Path(d)/"synthetic-format.fits";r=make(p)
            b=bytearray(p.read_bytes());b[-1]^=1;p.write_bytes(b)
            with self.assertRaises(g.Gate) as e:g.audit(p,r)
            self.assertEqual(e.exception.code,"SOURCE_IDENTITY")
            r["sha256"]=g.raw.sha(p)
            with self.assertRaises(g.Gate) as e:g.audit(p,r)
            self.assertEqual(e.exception.code,"DECLARED_INTEGRITY")
    def test_primary_extension_coordinate_difference_preserved(self):
        r=self.check(lambda p,l,a:a.header.__setitem__("RA_OBJ",9.01))
        self.assertEqual(r["headers"][0]["RA_OBJ"],"9.0")
        self.assertNotEqual(r["headers"][0]["RA_OBJ"],r["headers"][2]["RA_OBJ"])
        self.assertFalse(r["physical_source_identity_verified"])
if __name__=="__main__":unittest.main()
