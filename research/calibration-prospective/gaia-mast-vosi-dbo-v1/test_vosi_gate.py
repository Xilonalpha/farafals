import contextlib,io,json,os,tempfile,unittest
from pathlib import Path
from unittest.mock import patch
from email.message import Message
import xml.etree.ElementTree as ET
import vosi_gate as g
def xml():
    root=ET.Element("{"+g.VOSI+"}tableset")
    schema=ET.SubElement(root,"schema")
    ET.SubElement(schema,"name").text="dbo"
    table=ET.SubElement(schema,"table")
    ET.SubElement(table,"name").text=g.TABLE
    cols={}
    for name,(types,units) in g.FIELDS.items():
        c=ET.SubElement(table,"column")
        ET.SubElement(c,"name").text=name
        ET.SubElement(c,"dataType").text=sorted(types)[0]
        if units!=g.DIM: ET.SubElement(c,"unit").text=sorted(units)[0]
        cols[name]=c
    return root,schema,table,cols
def encoded(root):return ET.tostring(root,encoding="utf-8")
class Fixture(unittest.TestCase):
    def passes(self,root):
        c=g.counters();g.schema(encoded(root),c)
        self.assertEqual(c["required_fields_total"],37)
        self.assertEqual(c["required_fields_present"],37)
        self.assertEqual(c["required_datatypes_verified"],37)
        self.assertEqual(c["required_units_verified"],37)
        self.assertEqual(c["source_id_exact_64bit_integer_declared"],1)
        self.assertEqual(c["metadata_schema_compatible"],1)
    def fails(self,data,code):
        c=g.counters()
        with self.assertRaises(g.Gate) as e:g.schema(data,c)
        self.assertEqual(e.exception.code,code)
        self.assertEqual(c["metadata_schema_compatible"],0)
    def test_valid(self):
        r,s,t,c=xml();self.passes(r)
        t.find("name").text="gaia_source";self.passes(r)
        for elem in [*r.iter()][1:]: elem.tag="{"+g.VS+"}"+elem.tag
        self.passes(r)
    def test_source_id(self):
        for valid in ("long","BIGINT","adql:BIGINT"):
            r,s,t,c=xml();c["source_id"].find("dataType").text=valid;self.passes(r)
        for invalid in ("int","INTEGER","DOUBLE","double","VARCHAR","char","unsignedByte"):
            r,s,t,c=xml();c["source_id"].find("dataType").text=invalid
            self.fails(encoded(r),"DATATYPE_INVALID")
    def test_array_and_extended(self):
        for key,value in (("arraysize","*"),("arraysize","2"),("size","8"),("extendedType","unexpected")):
            r,s,t,c=xml();c["source_id"].find("dataType").set(key,value)
            self.fails(encoded(r),"DATATYPE_INVALID")
    def test_count_and_table(self):
        r,s,t,c=xml();t.remove(c["ra_pmdec_corr"])
        self.fails(encoded(r),"REQUIRED_FIELD_MISSING")
        r,s,t,c=xml();t.append(c["ra"])
        self.fails(encoded(r),"COLUMN_DUPLICATE")
        r,s,t,c=xml();s.append(t)
        self.fails(encoded(r),"TABLE_IDENTITY")
        for wrong in ("gaiadr3","gaiadr4","public"):
            r,s,t,c=xml();s.find("name").text=wrong
            self.fails(encoded(r),"TABLE_IDENTITY")
        r,s,t,c=xml();t.find("name").text="gaiadr3.gaia_source"
        self.fails(encoded(r),"TABLE_IDENTITY")
    def test_units(self):
        for field in ("ra","pmra","ref_epoch","phot_rp_mean_flux","radial_velocity"):
            r,s,t,c=xml();c[field].remove(c[field].find("unit"));self.fails(encoded(r),"UNIT_INVALID")
        r,s,t,c=xml();c["ra"].find("unit").text="rad";self.fails(encoded(r),"UNIT_INVALID")
        r,s,t,c=xml();c["pmra"].find("unit").text="mas/d";self.fails(encoded(r),"UNIT_INVALID")
    def test_xml_and_raw_rows_rejected(self):
        for b in (b"<html/>",b"<invalid"):
            self.fails(b,"XML_INVALID")
        self.fails(b"<VOTABLE><TABLE><DATA/></TABLE></VOTABLE>","UNSOLICITED_ROW_CONTAINER")
        for b in (b"<!DOCTYPE foo><foo/>",b"<!ENTITY x>",b"\x00"):
            self.fails(b,"XML_UNSAFE")
    def test_unsolicited_row_containers_any_depth_and_namespace(self):
        for tag in ("DATA","TABLEDATA","TR","TD","BINARY","BINARY2","FITS","STREAM","VOTABLE","data"):
            for namespace in ("","{urn:unexpected}","{http://www.ivoa.net/xml/VOTable/v1.3}"):
                r,s,t,c=xml();other=ET.SubElement(c["ra"],"unknown")
                ET.SubElement(other,namespace+tag).text="NOT_PUBLIC"
                self.fails(encoded(r),"UNSOLICITED_ROW_CONTAINER")
    def test_xsi_type_namespace_binding(self):
        r,s,t,c=xml()
        d=c["source_id"].find("dataType")
        d.text="BIGINT"
        d.set("xmlns:vs",g.VS)
        d.set("{"+g.XSI+"}type","vs:TAPType")
        self.passes(r)
        for uri,value in (("urn:wrong","vs:TAPType"),(g.VS,"missing:TAPType"),(g.VS,"vs:Unknown"),(g.VS,"vs:TAPType:extra")):
            r,s,t,c=xml();d=c["source_id"].find("dataType")
            d.set("xmlns:vs",uri);d.set("{"+g.XSI+"}type",value)
            self.fails(encoded(r),"DATATYPE_INVALID")
        # Prefix declaration in ancestor, then malicious shadowing.
        r,s,t,c=xml();r.set("xmlns:vs",g.VS)
        d=c["source_id"].find("dataType")
        d.set("{"+g.XSI+"}type","vs:VOTableType")
        d.text="long"
        self.passes(r)
        d.text="BIGINT"
        self.fails(encoded(r),"DATATYPE_INVALID")
        d.text="long"
        c["source_id"].set("xmlns:vs","urn:wrong")
        self.fails(encoded(r),"DATATYPE_INVALID")
    def test_bounded_response(self):
        class R:
            status=200
            def __init__(self,length=2,media="application/xml",body=b"ok"):
                self.headers=Message();self.headers["Content-Type"]=media
                self.headers["Content-Length"]=str(length)
                self.body=body
            def read(self,n): self.n=n;return self.body
        r=R();self.assertEqual(g.response_bytes(r),b"ok");self.assertEqual(r.n,g.LIMIT+1)
        for obj,code in [(R(g.LIMIT+1),"SIZE_LIMIT"),(R(media="text/html"),"MEDIA_TYPE"),(R(body=b"a"),"TRANSPORT")]:
            with self.assertRaises(g.Gate) as e:g.response_bytes(obj)
            self.assertEqual(e.exception.code,code)
    def test_http_and_redirect(self):
        for status,expected in [(429,"RATE_LIMIT"),(404,"HTTP_404"),(401,"HTTP_AUTH"),(503,"HTTP_SERVER"),(302,"REDIRECT"),(400,"HTTP_OTHER")]:
            self.assertEqual(g.classify_http(status),expected)
        with self.assertRaises(g.Gate) as e:g.NoRedirect().redirect_request(None,None,None,None,None)
        self.assertEqual(e.exception.code,"REDIRECT")
    def test_main_sanitizes_and_preserves_partial(self):
        sink=io.StringIO()
        with patch.object(g,"live_guard"),patch.object(g,"fetch",side_effect=RuntimeError("PRIVATE_RAW_TEXT")),patch("sys.argv",["x","--live"]),contextlib.redirect_stdout(sink):
            self.assertEqual(g.main(),1)
        row=json.loads(sink.getvalue());self.assertNotIn("PRIVATE_RAW_TEXT",sink.getvalue())
        self.assertEqual(row["official_metadata_requests"],1)
        self.assertEqual(row["source_rows_requested"],0)
        self.assertEqual(row["outcome"],"LOCAL_FAIL")
        self.assertIsNone(row["required_fields_present"])
    def test_guard_rejects_non_ci_and_wrong_branch(self):
        for env in ({},{"GITHUB_REF":"refs/heads/main","GITHUB_REPOSITORY":"Xilonalpha/farafals","GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push"}):
            with patch.dict(os.environ,env,clear=True):
                with self.assertRaises(g.Gate):g.live_guard()
    def test_guard_single_added_trigger_only(self):
        with tempfile.TemporaryDirectory() as d:
            root=Path(d);base=root/"research"/"calibration-prospective"/"gaia-mast-vosi-dbo-v1";base.mkdir(parents=True)
            p="a"*40;h="b"*40;ref="refs/heads/research-calibration-prospective"
            (base/"SHA256SUMS.txt").write_text("fixture")
            z={"synthetic_sha":p,"synthetic_run_id":1234,"synthetic_workflow_id":5678,"manifest_sha256":g.sha(base/"SHA256SUMS.txt")}
            (base/"LIVE-ONCE-VOSI-DBO.json").write_text(json.dumps(z))
            trigger="research/calibration-prospective/gaia-mast-vosi-dbo-v1/LIVE-ONCE-VOSI-DBO.json"
            # Representative GitHub Actions event: no added/removed/modified keys.
            e={"before":p,"after":h,"ref":ref,"forced":False,"commits":[{"id":h}]}
            ev=root/"event.json";ev.write_text(json.dumps(e))
            env={"GITHUB_REF":ref,"GITHUB_REPOSITORY":"Xilonalpha/farafals","GITHUB_RUN_ATTEMPT":"1","GITHUB_EVENT_NAME":"push","GITHUB_SHA":h,"GITHUB_EVENT_PATH":str(ev)}
            def reply(stdout):return type("X",(),{"returncode":0,"stdout":stdout.encode()})()
            def git_results(parents=(p,),delta="A\t"+trigger+"\n",head=h):
                hdr="tree "+"c"*40+"\n"+"".join("parent "+v+"\n" for v in parents)+"\ncommit fixture\n"
                return [reply(head+"\n"),reply(hdr),reply(delta)]
            with patch.dict(os.environ,env,clear=True),patch.object(g,"BASE",base),patch.object(g.subprocess,"run") as m:
                m.side_effect=git_results();self.assertEqual(g.live_guard(),z)
                self.assertEqual(m.call_args_list[0].args[0],["git","rev-parse","HEAD"])
                self.assertEqual(m.call_args_list[1].args[0],["git","cat-file","-p",h])
                self.assertEqual(m.call_args_list[2].args[0],["git","diff","--name-status","--no-renames",p,h,"--"])
                # A changed trigger, extra change, merge, wrong parent, wrong HEAD,
                # wrong pushed commit or multi-commit event must all stop.
                for options in ({"delta":"M\t"+trigger+"\n"},
                                {"delta":"A\t"+trigger+"\nM\tsource_gate_v5a.py\n"},
                                {"parents":(p,"d"*40)},{"parents":("d"*40,)},{"head":"d"*40}):
                    m.side_effect=git_results(**options)
                    with self.assertRaises(g.Gate):g.live_guard()
                m.side_effect=git_results()
                e["commits"][0]["id"]="d"*40;ev.write_text(json.dumps(e))
                with self.assertRaises(g.Gate):g.live_guard()
                e["commits"]=[{"id":h},{"id":"d"*40}];ev.write_text(json.dumps(e))
                with self.assertRaises(g.Gate):g.live_guard()
if __name__=="__main__":unittest.main()
