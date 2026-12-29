import unittest,time,io,xml.etree.ElementTree as ET
from email.message import Message
from unittest.mock import patch
import asu_schema as a
import test_public_gaia_proof as t
g=a.g

def fixture():
    root=ET.Element("VOTABLE");res=ET.SubElement(root,"RESOURCE",type="meta")
    table=ET.SubElement(res,"TABLE",name=a.cds.TABLE)
    for alias,k in a.cds.MAPPING.items():
        spec=t.schema_field(alias,k)
        ET.SubElement(table,"FIELD",{key:str(val) for key,val in spec.items() if val is not None})
    ET.SubElement(table,"FIELD",{"name":"additional_metadata","datatype":"char","arraysize":"*"})
    return root,res,table

class AsuTest(unittest.TestCase):
    def test_exact_single_metadata_call(self):
        root,_,_=fixture();c=a.counters()
        with patch.object(a,"fetch",return_value=ET.tostring(root)) as fetch:a.conduct(c,1.)
        fetch.assert_called_once_with(c,1.)
        self.assertEqual(a.BODY,b"-source=I%2F355%2Fgaiadr3&-meta.all&-meta.max=2")
        self.assertEqual(a.ASU,"https://vizier.cds.unistra.fr/viz-bin/votable")
        self.assertTrue(c["schema_complete"]);self.assertEqual(c["metadata_fields_verified"],30)
        self.assertEqual(c["metadata_count"],31);self.assertEqual(c["source_queries"],0)
        self.assertFalse(c["epoch_verified_per_row"]);self.assertFalse(c["candidate_identity_verified"])
        self.assertIsNone(c["fap"]);self.assertIsNone(c["fpp"]);self.assertIsNone(c["nfpp"])
    def test_no_data_even_empty_or_binary(self):
        for name in ("DATA","TABLEDATA","TR","BINARY2","STREAM"):
            root,res,table=fixture();ET.SubElement(table,name);c=a.counters()
            with self.assertRaises(g.Gate) as cm:a.metadata(ET.tostring(root),c)
            self.assertEqual(cm.exception.code,"ASU_DATA_FORBIDDEN")
        root,res,table=fixture();table.set("nrows","1")
        with self.assertRaises(g.Gate):a.metadata(ET.tostring(root),a.counters())
    def test_table_identity_scope(self):
        for kind in ("wrong","duplicate","extra_resource"):
            root,res,table=fixture()
            if kind=="wrong":table.set("name","I/350/gaiaedr3")
            elif kind=="duplicate":ET.SubElement(res,"TABLE",name=a.cds.TABLE)
            else:ET.SubElement(root,"RESOURCE")
            with self.assertRaises(g.Gate):a.metadata(ET.tostring(root),a.counters())
    def test_field_unique_exact_signed64_and_units(self):
        for kind in ("missing","duplicate","float_id","wrong_unit","hidden_field"):
            root,res,table=fixture()
            if kind=="missing":table.remove(table[0])
            elif kind=="duplicate":ET.SubElement(table,"FIELD",name="source",datatype="long")
            elif kind=="float_id":table[0].set("datatype","double")
            elif kind=="wrong_unit":next(f for f in table if f.get("name")=="pmRA").set("unit","arcsec/yr")
            else:ET.SubElement(root,"FIELD",name="hidden",datatype="long")
            with self.assertRaises(g.Gate):a.metadata(ET.tostring(root),a.counters())
    def test_non_tap_error_overflow_and_xml(self):
        for key,value in (("QUERY_STATUS","OVERFLOW"),("status","ERROR"),("Warning","truncated"),("Error","bad")):
            root,res,table=fixture();ET.SubElement(res,"INFO",name=key,value=value)
            with self.assertRaises(g.Gate):a.metadata(ET.tostring(root),a.counters())
        for data in (b"<bad",b"<!DOCTYPE VOTABLE><VOTABLE/>",b"<!ENTITY unsafe><VOTABLE/>"):
            with self.assertRaises(g.Gate):a.metadata(data,a.counters())
    def test_exact_bounded_transport(self):
        root,_,_=fixture();data=ET.tostring(root)
        class Response(io.BytesIO):
            status=200
            headers=Message()
            def geturl(self):return a.ASU
            def read(self,n):
                self.limit=n
                return super().read(n)
        class Opener:
            def open(self,req,timeout):
                self.calls+=1
                self.req=req;self.timeout=timeout
                return response
            calls=0
        response=Response(data);response.headers["Content-Type"]="application/x-votable+xml"
        response.headers["Content-Length"]=str(len(data))
        op=Opener();c=a.counters()
        with patch.object(a.urllib.request,"build_opener",return_value=op):
            a.conduct(c,time.monotonic()+10)
        self.assertEqual(op.calls,1);self.assertEqual(op.req.get_method(),"POST")
        self.assertEqual(op.req.data,a.BODY);self.assertEqual(op.req.full_url,a.ASU)
        self.assertLessEqual(op.timeout,10);self.assertEqual(response.limit,g.LIMIT+1)
        self.assertEqual(c["official_requests"],1);self.assertTrue(c["schema_complete"])
        self.assertEqual(c["verified_response_receipts"][0]["response_bytes"],len(data))
    def test_no_retry_and_guard_restoration(self):
        c=a.counters()
        with patch.object(a,"fetch",side_effect=g.Gate("TIMEOUT")) as f:
            with self.assertRaises(g.Gate):a.conduct(c,1.)
        f.assert_called_once_with(c,1.)
        prev=g.BASE
        def fake():
            self.assertEqual(g.BASE,a.BASE)
            raise g.Gate("LOCAL_FAIL")
        with patch.object(g,"live_guard",side_effect=fake):
            with self.assertRaises(g.Gate):a.live_guard()
        self.assertEqual(g.BASE,prev)
