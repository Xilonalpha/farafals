import pathlib,sys,tempfile,unittest
import pyarrow as pa,pyarrow.parquet as pq
import yaml
import forensic as f
h=f.h

def fixture(unit):
    fields=[pa.field("_healpix_29",pa.int64())]
    items=[]
    for name in h.FIELDS:
        fields.append(pa.field(name,h.expected_type(name),metadata={b"unit":b"arcsec"} if name=="dec" else None))
        items.append({"name":name,**({"unit":unit} if name=="ra" else {})})
    while len(fields)<153:fields.append(pa.field("unused_"+str(len(fields)),pa.int32()))
    s=pa.schema(fields,metadata={b"table_meta_yaml":yaml.safe_dump({"datatype":items}).encode()})
    out=pa.BufferOutputStream();pq.write_metadata(s,out);return out.getvalue().to_pybytes()

class T(unittest.TestCase):
    def test_strict_failure_retained_and_all_conflicts(self):
        raw=fixture("arcsec")
        with tempfile.TemporaryDirectory() as td:
            out=pathlib.Path(td)/"capture"
            r=f.capture(raw,"a"*64,out)
            self.assertEqual(r["original_strict_gate"]["status"],"UNIT_CONFLICT")
            got={x["field"]:x for x in r["diagnostic"]["fields"]}
            for name in ("ra","dec"):
                self.assertEqual(got[name]["status"],"UNIT_CONFLICT")
                self.assertEqual(got[name]["declarations"][0]["unit"],"arcsec")
            self.assertEqual((out/"_common_metadata").read_bytes(),raw)
            self.assertEqual(len((out/"SHA256SUMS.txt").read_text().splitlines()),3)
            with self.assertRaises(FileExistsError):f.capture(raw,"a"*64,out)
            self.assertEqual((out/"_common_metadata").read_bytes(),raw)
    def test_reject_row_object_and_redact(self):
        out=pa.BufferOutputStream();pq.write_table(pa.table({"source_id":[42]}),out)
        with tempfile.TemporaryDirectory() as td:
            dest=pathlib.Path(td)/"bad"
            with self.assertRaises(h.Fail):f.capture(out.getvalue().to_pybytes(),"a"*64,dest)
            self.assertFalse(dest.exists())
        for s in (b"123456789012345",b"a\nsecret",b"z"*65,b"\xff"):
            self.assertNotIn("unit",f.label(s))

if __name__=="__main__":
    def audit(event,args):
        if event.startswith(("socket.","subprocess.","os.system","os.exec","os.spawn")):raise RuntimeError("SYNTHETIC_NO_IO")
    sys.addaudithook(audit)
    unittest.main()
