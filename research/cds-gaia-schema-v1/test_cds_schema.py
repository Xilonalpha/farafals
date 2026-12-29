import unittest
from unittest.mock import patch
import cds_schema as a
import test_public_gaia_proof as t
g=a.g

def fixture():
    meta=[]
    for alias,k in a.MAPPING.items():
        f=t.schema_field(k)
        meta.append({"table_name":a.TABLE,"column_name":alias,"datatype":f["datatype"],"unit":f.get("unit")})
    mf=[t.field(k,"char",size="*") for k in ("table_name","column_name","datatype","unit")]
    cf=[t.schema_field("candidate_count")]
    tf=[t.field("table_name","char",size="*")]
    return meta,mf,cf,tf

def replies():
    m,mf,cf,tf=fixture()
    return [t.as_xml([{"table_name":a.TABLE}],tf),t.as_xml([{"candidate_count":30}],cf),t.as_xml(m,mf)]

def run(c,rs):
    calls=[]
    def fake(endpoint,params,media,deadline,c):
        i=len(calls);calls.append((endpoint,params))
        g.need(i<len(rs),"EXCESS_REQUEST")
        c["official_requests"]+=1;c["verified_response_receipts"].append({"provider":"ESA_DR3_TAP"})
        return rs[i]
    return calls,patch.object(g,"post",side_effect=fake)

class CdsTest(unittest.TestCase):
    def test_exact_three_target_free_calls(self):
        c=a.counters();calls,ctx=run(c,replies())
        with ctx:a.conduct(c,1.)
        self.assertEqual(len(calls),3)
        self.assertEqual([x[1]["MAXREC"] for x in calls],["2","2","31"])
        self.assertTrue(all(x[0]==a.CDS and "TAP_SCHEMA." in x[1]["QUERY"] and str(g.TIC) not in x[1]["QUERY"] for x in calls))
        self.assertTrue(c["schema_complete"]);self.assertEqual(c["metadata_fields_verified"],30)
        self.assertEqual(c["source_queries"],0);self.assertEqual(c["source_rows_verified"],0)
        self.assertFalse(c["epoch_verified_per_row"]);self.assertFalse(c["candidate_identity_verified"])
        self.assertFalse(c["full_6d_covariance_verified"]);self.assertFalse(c["source_exclusivity_proven"])
        self.assertIsNone(c["fap"]);self.assertIsNone(c["fpp"]);self.assertIsNone(c["nfpp"])
    def test_table_strict_identity(self):
        m,mf,cf,tf=fixture()
        for bad in ([],[{"table_name":"I/350/gaiaedr3"}],[{"table_name":a.TABLE},{"table_name":a.TABLE}]):
            c=a.counters();calls,ctx=run(c,[t.as_xml(bad,tf)])
            with ctx:
                with self.assertRaises(g.Gate):a.conduct(c,1.)
            self.assertEqual(len(calls),1);self.assertFalse(c["schema_complete"])
    def test_count_rejects_mismatch_and_overflow(self):
        m,mf,cf,tf=fixture()
        bad=[t.as_xml([{"candidate_count":n}],cf) for n in (29,31)]
        bad.append(replies()[1].replace(b'value="OK"',b'value="OVERFLOW"'))
        for x in bad:
            c=a.counters();calls,ctx=run(c,[replies()[0],x])
            with ctx:
                with self.assertRaises(g.Gate):a.conduct(c,1.)
            self.assertEqual(len(calls),2);self.assertFalse(c["schema_complete"])
    def test_metadata_alias_duplicate_units_or_signed64_rejected(self):
        for kind in ("missing","duplicate","float_id","wrong_unit"):
            m,mf,cf,tf=fixture()
            if kind=="missing":m.pop()
            elif kind=="duplicate":m[-1]=dict(m[0])
            elif kind=="float_id":m[0]["datatype"]="double"
            else:next(x for x in m if x["column_name"]=="pmRA")["unit"]="arcsec/yr"
            c=a.counters();calls,ctx=run(c,[*replies()[:2],t.as_xml(m,mf)])
            with ctx:
                with self.assertRaises(g.Gate):a.conduct(c,1.)
            self.assertFalse(c["schema_complete"])
    def test_source_pure_validator_identity_and_covariance(self):
        src=t.source(t.E)
        row={alias.lower():src[k] for alias,k in a.MAPPING.items()}
        fs={alias.lower():t.schema_field(k) for alias,k in a.MAPPING.items()}
        row["dup"]=1;fs["dup"]={"datatype":"short","unit":""}
        result=a.source_result([row],fs,[t.bridge(t.E)])
        self.assertEqual(result[t.E]["ref_epoch"],2016.0)
        self.assertTrue(result[t.E]["duplicated_source"])
        self.assertTrue(g.covariance_valid(result[t.E]))
        row["radecor"]=1.5
        self.assertFalse(g.covariance_valid(a.source_result([row],fs,[t.bridge(t.E)])[t.E]))
        row["source"]=t.F
        with self.assertRaises(g.Gate):a.source_result([row],fs,[t.bridge(t.E)])
    def test_marker_guard_scope_restored(self):
        prev=g.BASE
        def fake():
            self.assertEqual(g.BASE,a.BASE)
            raise g.Gate("LOCAL_FAIL")
        with patch.object(g,"live_guard",side_effect=fake):
            with self.assertRaises(g.Gate):a.live_guard()
        self.assertEqual(g.BASE,prev)
