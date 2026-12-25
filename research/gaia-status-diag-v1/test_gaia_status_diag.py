import hashlib,json,os,pathlib,tempfile,unittest,urllib.parse
from unittest.mock import patch
import gaia_status_diag as d
import public_gaia_proof as g

def info(value,text=""):
    return '<INFO name="QUERY_STATUS" value="'+value+'">'+text+'</INFO>'
def xml(body):
    return ('<VOTABLE xmlns="http://www.ivoa.net/xml/VOTable/v1.3"><RESOURCE type="results">'+body+'</RESOURCE></VOTABLE>').encode()
def valid_metadata(missing=False):
    fields=''.join('<FIELD name="'+k+'" datatype="char" arraysize="*"/>' for k in ("table_name","column_name","datatype","unit"))
    rows=[]
    for table,names in g.TABLES.items():
        for name in names:
            types,units=g.expectation(name)
            ty=sorted(types)[0];unit="" if "" in units else sorted(units)[0]
            rows.append([table,name,ty,unit])
    if missing:rows=rows[:-1]
    td="".join("<TR>"+"".join("<TD>"+v+"</TD>" for v in r)+"</TR>" for r in rows)
    return xml(info("OK")+"<TABLE>"+fields+"<DATA><TABLEDATA>"+td+"</TABLEDATA></DATA></TABLE>")

class StatusTest(unittest.TestCase):
    def test_error_overflow_and_safe_category(self):
        for body,expected,family in (
            (info("ERROR","ADQL parse error with private text"),"STATUS_ERROR","QUERY_PARSE_WORDING"),
            (info("OK")+"<TABLE/>"+info("OVERFLOW","MAXREC limit"),"STATUS_OVERFLOW","ROW_LIMIT_WORDING"),
            (info("ERROR","unknown column fieldname"),"STATUS_ERROR","COLUMN_WORDING"),
            (info("ERROR")+info("OVERFLOW"),"STATUS_ERROR_AND_OVERFLOW","NO_MESSAGE")):
            c=d.report()
            self.assertEqual(d.inspect(xml(body),c),expected)
            self.assertIn(family,c["status_text_families"])
            self.assertFalse(c["original_status_predicate_satisfied"])
            self.assertNotIn("private text",json.dumps(c))
            self.assertNotIn("fieldname",json.dumps(c))
    def test_missing_other_and_pre_table_layout(self):
        for body,expected in (
            ("<TABLE/>","STATUS_MISSING"),
            (info("PENDING")+"<TABLE/>","STATUS_OTHER"),
            ("<TABLE/>"+info("OK"),"STATUS_PRE_TABLE_LAYOUT"),
            (info("OK")+info("OK")+"<TABLE/>","STATUS_PRE_TABLE_LAYOUT"),
            ("<TABLE>"+info("OK")+"</TABLE>","STATUS_PRE_TABLE_LAYOUT"),
            (info("OK")+"<TABLE/>"+info("OK"),"STATUS_OK")):
            c=d.report();self.assertEqual(d.inspect(xml(body),c),expected)
            self.assertEqual(c["original_status_predicate_satisfied"],expected=="STATUS_OK")
        self.assertEqual(d.inspect(b"<!DOCTYPE x><x/>",d.report()),"XML_UNSAFE")
    def test_exact_frozen_request_and_unmodified_schema_gate(self):
        c=d.report()
        def fake(endpoint,params,media,deadline,c):
            self.assertEqual(endpoint,g.ESA)
            self.assertEqual(hashlib.sha256(urllib.parse.urlencode(params).encode("ascii")).hexdigest(),
                "1e00a5676e8b69547754c5ac82d6c61f0d264725b2ab17a989d3648d8a6c847d")
            self.assertEqual(params["MAXREC"],"41")
            self.assertEqual(params["QUERY"],g.metadata_query())
            self.assertNotIn(str(g.TIC),params["QUERY"])
            c["official_requests"]+=1
            return valid_metadata()
        with patch.object(g,"post",side_effect=fake) as m:
            d.conduct(c,100.);self.assertEqual(m.call_count,1)
        self.assertEqual(c["official_requests"],1);self.assertEqual(c["metadata_fields_verified"],41)
        self.assertEqual(c["outcome"],"METADATA_SCHEMA_PASS")
        self.assertEqual(c["source_rows_requested"],0);self.assertEqual(c["target_lookups"],0);self.assertIsNone(c["fap"])
    def test_no_followup_and_fail_closed_schema(self):
        c=d.report()
        with patch.object(g,"post",return_value=xml(info("ERROR","syntax error"))) as m:
            d.conduct(c,100.);self.assertEqual(m.call_count,1)
        self.assertEqual(c["outcome"],"STATUS_ERROR");self.assertEqual(c["metadata_fields_verified"],0)
        c=d.report()
        with patch.object(g,"post",return_value=valid_metadata(missing=True)) as m:
            with self.assertRaises(g.Gate) as e:d.conduct(c,100.)
            self.assertEqual(e.exception.code,"TAP_SCHEMA");self.assertEqual(m.call_count,1)
        self.assertEqual(c["metadata_fields_verified"],0)
    def test_exact_guard_single_new_marker(self):
        with tempfile.TemporaryDirectory() as x:
            root=pathlib.Path(x);base=root/"research"/"gaia-status-diag-v1";base.mkdir(parents=True)
            manifest=base/"SHA256SUMS.txt";manifest.write_text("synthetic")
            parent="a"*40;head="b"*40
            marker=base/"LIVE-ONCE-STATUS.json";marker.write_text(json.dumps({"synthetic_sha":parent,"synthetic_run_id":1,
                "synthetic_workflow_id":2,"manifest_sha256":hashlib.sha256(manifest.read_bytes()).hexdigest()}))
            event=root/"event.json";event.write_text(json.dumps({"before":parent,"after":head,"ref":"refs/heads/research-calibration-prospective",
                "forced":False,"commits":[{"id":head}]}))
            env={"GITHUB_REF":"refs/heads/research-calibration-prospective","GITHUB_REPOSITORY":"Xilonalpha/farafals",
                "GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push","GITHUB_SHA":head,"GITHUB_EVENT_PATH":str(event)}
            delta=("A\t"+str(marker.relative_to(root))+"\n").encode()
            def git(*args):
                if args[0]=="rev-parse":return (head+"\n").encode()
                if args[0]=="cat-file":return ("tree "+("c"*40)+"\nparent "+parent+"\n\nx").encode()
                if args[0]=="diff":return delta
                raise AssertionError("unexpected git")
            with patch.dict(os.environ,env,clear=True),patch.object(d,"BASE",base),patch.object(d,"ROOT",root),patch.object(d,"git",side_effect=git):
                self.assertEqual(d.live_guard()["synthetic_sha"],parent)
                delta+=b"M\tother\n"
                with self.assertRaises(g.Gate):d.live_guard()

if __name__=="__main__":unittest.main()
