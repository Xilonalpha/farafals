#!/usr/bin/env python3
import importlib.util
import gzip
import json
from pathlib import Path
import unittest

spec = importlib.util.spec_from_file_location("caom", Path(__file__).with_name("audit-tess-target-coverage.py"))
m = importlib.util.module_from_spec(spec)
spec.loader.exec_module(m)

TIC = 123
def obs(sector, cadence, revision=123):
    mode = "s_lc" if cadence == 120 else "a_fast-lc"
    name = f"tess2024294120000-s{sector:04d}-{TIC:016d}-{revision:04d}-{mode}.fits"
    return dict(obs_id=name, target_name=str(TIC), obs_collection="TESS",
                provenance_name="SPOC", sequence_number=sector,
                t_exptime=cadence, dataURL=m.URI + name)

def response(page, pagesize, rows, dataset):
    return json.dumps(dict(status="COMPLETE", data=dataset,
                           paging=dict(page=page,pageSize=pagesize,rowsFiltered=rows,
                                       pagesFiltered=(rows+pagesize-1)//pagesize,rows=len(dataset)))).encode()

class CoverageTest(unittest.TestCase):
    def test_scoped_multicadence_pagination(self):
        rows = [obs(1,120), obs(28,20), obs(28,120)]
        rows.append(dict(rows[0], obs_id="dv", dataURL=m.URI+"dv_dvt.fits"))
        def read(_,page,size):
            i=(page-1)*size
            return response(page,size,len(rows),rows[i:i+size])
        r=m.census(TIC, 2, read)
        self.assertEqual((r["totalRows"],r["otherRows"],len(r["pages"])),(4,1,2))
        self.assertEqual({m.identify(f)[1:] for f in r["products"]},{(1,120),(28,120),(28,20)})

    def test_exact_published_caom_response_reconciles_every_page(self):
        pinned = Path(__file__).with_name("evidence") / "tess-caom-window-scope-2026-12-21.json.gz"
        with gzip.open(pinned, "rt", encoding="utf-8") as f:
            blob = json.load(f)
        tics = {int(k) for k in blob}
        local = m.bundled(tics, m.ROOT / "app/src/main/resources")
        counts = [0, 0, 0]
        for tic in tics:
            doc = blob[str(tic)]
            page500 = doc["single_page_rowsFilter_500"]
            result = m.census(tic, 5, lambda _, p, s: doc["pages_size_5"][str(p)].encode())
            reference = m.census(tic, 500, lambda _, p, s: json.dumps(page500).encode())
            self.assertEqual(result["products"], reference["products"])
            self.assertEqual({r["obs_id"] for r in result["observations"]},
                             {r["obs_id"] for r in reference["observations"]})
            q = m.reconcile(result, local[tic])
            for k in ("officialOnly", "bundledOnly", "differentRevisionsNotSelected"):
                self.assertEqual([], q[k])
            counts[0] += result["totalRows"]
            counts[1] += len(result["products"])
            counts[2] += len(result["pages"])
        self.assertEqual(counts, [128, 106, 28])

    def test_partial_and_repeat_fail_closed(self):
        row=obs(1,120)
        with self.assertRaisesRegex(ValueError,"truncated"):
            m.census(TIC,2,lambda _, p, s:response(p,s,2,[row]))
        with self.assertRaisesRegex(ValueError,"repeated"):
            m.census(TIC,1,lambda _, p, s:response(p,s,2,[row]))

    def test_identity_conflict_and_revisions(self):
        mismatch=dict(obs(28,20), t_exptime=120)
        with self.assertRaisesRegex(ValueError,"disagree"):
            m.census(TIC,2,lambda _, p, s:response(p,s,1,[mismatch]))
        new=obs(28,20,123)["dataURL"].removeprefix(m.URI)
        old=obs(28,20,122)["dataURL"].removeprefix(m.URI)
        d=m.reconcile({"products":[new]},{old})
        self.assertEqual(d["officialOnly"],[new])
        self.assertEqual(d["officialUnambiguous"],[])
        self.assertEqual(len(d["differentRevisionsNotSelected"]),1)

if __name__ == "__main__":
    unittest.main()
