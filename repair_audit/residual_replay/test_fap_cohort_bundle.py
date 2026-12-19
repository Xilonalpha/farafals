import copy
import json
from pathlib import Path
import tempfile
import unittest

from fap_cohort_bundle import LABEL, SCHEMA, audit, pinned_json, prior_tics, sha, trace_maxima

def encode(value):
    return json.dumps(value,sort_keys=True).encode()

class BundleTests(unittest.TestCase):
    def setUp(self):
        # Fabricated bytes and scores strictly for unit tests, not observations.
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.pins = dict(engine_sha256="b"*64,harness_sha256="c"*64,runner_sha256="d"*64)
        self.plan = dict(schema=SCHEMA,endpoint="max_uncensored_sde",
            preregistration_reference="unit-test record only",population_reference="unit-test populations",
            dependence_reference="unit-test assumption",review_protocol_reference="unit-test protocol",
            targets=[],**self.pins)
        self.lines = []
        for tic, role, sectors in ((1,"calibration",(1,2)),(2,"validation",(1,))):
            review = encode({"synthetic":tic})
            (self.root/f"{tic}.json").write_bytes(review)
            target = dict(tic_id=tic,split=role,independent_block=f"block-{tic}",
                          review_status=LABEL,review_reference="test review",
                          review_record_sha256=sha(review),products=[])
            for sector in sectors:
                name=f"tess0000000000000-s{sector:04d}-{tic:016d}-0001-s_lc.fits"
                product=(name+" fixture").encode()
                (self.root/name).write_bytes(product)
                target["products"].append(dict(file=name,sha256=sha(product)))
                score = 1 if tic == 1 and sector == 1 else 3 if tic == 1 else 2
                self.lines.append(f"{name}\t1\tNO_SIGNIFICANT_TRANSIT\t{score}\t0.01\tfalse")
            self.plan["targets"].append(target)

    def verify(self,plan=None,raw=None,excluded=frozenset(),overrides=None):
        p=encode(self.plan if plan is None else plan)
        t=("\n".join(self.lines)+"\n").encode() if raw is None else raw
        receipt=dict(schema=SCHEMA,plan_sha256=sha(p),trace_sha256=sha(t),completed=True,
                     executed_products=3,executed_passes=3,**self.pins)
        receipt.update(overrides or {})
        r=encode(receipt)
        return audit(p,sha(p),r,sha(r),t,excluded,self.root,self.root)

    def test_multiple_products_are_one_target_maximum(self):
        from unittest.mock import patch
        from fap_cohort_bundle import assess
        with patch("fap_cohort_bundle.assess",wraps=assess) as gate:
            report=self.verify()
        self.assertEqual(gate.call_args.args,({1:3.0},{2:2.0}))
        self.assertEqual(report["products"],3)
        self.assertEqual(report["calibration_targets"],1)
        self.assertEqual(report["validation_targets"],1)
        self.assertFalse(report["conditional_screen_pass"])
        self.assertEqual(report["individual_fap"],"UNAVAILABLE")
        self.assertEqual(report["survey_fap"],"UNAVAILABLE")

    def test_frozen_roster_rejects_reuse_or_unreviewed(self):
        for field,value in (("tic_id",1),("independent_block","block-1"),
                            ("review_status","CATALOG_ABSENT"),("review_reference","")):
            plan=copy.deepcopy(self.plan)
            plan["targets"][1][field]=value
            with self.assertRaises(ValueError):
                self.verify(plan)
        with self.assertRaises(ValueError):
            self.verify(excluded={2})
        self.assertIn(425206121,prior_tics())
        self.assertIn(8591766,prior_tics())

    def test_omissions_status_mismatch_and_wrong_pipeline_fail(self):
        with self.assertRaises(ValueError):
            self.verify(raw=("\n".join(self.lines[:-1])+"\n").encode())
        for wrong in (dict(completed=False),dict(executed_passes=2),
                      dict(engine_sha256="0"*64),dict(trace_sha256="0"*64)):
            with self.assertRaises(ValueError):
                self.verify(overrides=wrong)
        for line in (self.lines[0].replace("false","true"),self.lines[0].replace("\t1\t","\t2\t"),
                     self.lines[0].replace("\t1\t0.01\t","\tNaN\t0.01\t")):
            with self.assertRaises(ValueError):
                trace_maxima((line+"\n").encode(),{line.split("\t")[0]})

    def test_no_missing_split_colliding_block_or_reused_review(self):
        plan = copy.deepcopy(self.plan)
        plan["targets"][1]["split"] = "calibration"
        with self.assertRaisesRegex(ValueError, "Both nonempty"):
            self.verify(plan)
        plan = copy.deepcopy(self.plan)
        plan["targets"][1]["independent_block"] = " BLOCK-1 "
        with self.assertRaisesRegex(ValueError, "Shared"):
            self.verify(plan)
        plan = copy.deepcopy(self.plan)
        plan["targets"][1]["review_record_sha256"] = plan["targets"][0]["review_record_sha256"]
        with self.assertRaisesRegex(ValueError, "Distinct"):
            self.verify(plan)
        invalid = b'{"a":NaN}'
        with self.assertRaisesRegex(ValueError, "Non-standard"):
            pinned_json(invalid,sha(invalid))

    def test_payload_and_review_tampering(self):
        f=self.root/"1.json"
        old=f.read_bytes()
        f.write_bytes(b"edited")
        with self.assertRaises(ValueError):
            self.verify()
        f.write_bytes(old)
        (self.root/self.plan['targets'][0]['products'][0]['file']).write_bytes(b"changed")
        with self.assertRaises(ValueError):
            self.verify()
        malformed=b'{"schema":"one","schema":"two"}'
        with self.assertRaises(ValueError):
            pinned_json(malformed,sha(malformed))
        with self.assertRaises(ValueError):
            pinned_json(b'{}',"a"*64)
