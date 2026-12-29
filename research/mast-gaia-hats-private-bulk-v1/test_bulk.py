import os,sqlite3,sys,unittest,unittest.mock as mock
import bulk as b
import test_partition_row as old
q=b.q;h=b.h
def memory_journal():
    j=b.Journal.__new__(b.Journal);j.db=sqlite3.connect(":memory:")
    j.db.executescript("create table meta(k text primary key,v text not null);create table units(k text primary key,payload text not null,sha text not null);insert into meta values('bytes','0');insert into meta values('requests','0');")
    j.byte_limit=10**9;j.request_limit=10000;return j
class T(unittest.TestCase):
    def test_multi_id_native_arrow_one_chunk_per_group(self):
        t=old.Fake();md,sc,_,_=q.footer(t,q.INDEX+"_metadata",True)
        groups=q.summary_paths(md,sc)
        path,gs=next(iter(groups.items()))
        ids=[q.ID-1,q.ID,q.ID+1]
        rows=b.index_unit(t,path,gs,ids)
        self.assertEqual(sorted(x["source_id"] for x in rows),ids)
        self.assertEqual(len(rows),3)
    def test_complete_resume_no_requery(self):
        j=memory_journal()
        with mock.patch.object(b,"Transport",side_effect=lambda _:old.Fake()) as ctor:
            r=b.execute(j,[q.ID]);self.assertEqual(r["counts"],{"ROW_RETRIEVED":1})
            self.assertEqual(r["covariance_verified"],1);n=ctor.call_count
            self.assertEqual(b.execute(j,[q.ID]),r);self.assertEqual(ctor.call_count,n)
        self.assertEqual(j.get("final")[0]["source_id"],str(q.ID))
    def test_budget_and_tamper(self):
        j=memory_journal();j.reserve(1);j.byte_limit=1
        with self.assertRaises(h.Fail):j.reserve(1)
        self.assertEqual(j.usage(),(1,1))
        j.put("probe",{"x":1});j.db.execute("update units set payload='{}' where k='probe'")
        with self.assertRaises(h.Fail):j.get("probe")
    def test_missing_duplicate_and_bad_identity_no_qualification(self):
        t=old.Fake();r=b.main_unit(t,1,2,[q.ID-1,q.ID,q.ID+1])
        self.assertEqual(len(r["rows"]),3)
        self.assertEqual(sum(x["quality"].get("covariance_5x5_positive_definite") is True for x in r["rows"]),1)
if __name__=="__main__":
    def audit(event,args):
        if event.startswith(("socket.","subprocess.","os.system","os.exec","os.spawn")):raise RuntimeError("SYNTHETIC_NO_IO")
    sys.addaudithook(audit);unittest.main()
