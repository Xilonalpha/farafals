"""Mutation tests for the independent reader. All writes use ephemeral copies."""
import json
from pathlib import Path
import tempfile
import shutil
import sys
import unittest

import boundaries, evidence, reconstruct

class ReaderTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.case=Path(self.temp.name)/'case-1'
        shutil.copytree(root/'case-1',self.case)
    def reject(self):
        with self.assertRaises((AssertionError,ValueError,FileNotFoundError)):
            reconstruct.record(self.case,1,1)
    def change(self,name,edit):
        p=self.case/name
        obj=reconstruct.read(p)
        edit(obj)
        p.write_text(json.dumps(obj))
        if name=='discovery.json':
            self.change('validation.json',lambda b:b.update(discoverySha=reconstruct.H(p.read_bytes())))
    def test_grid_corruption(self):
        p=next(self.case.glob('ordered-grid-v1/*/*.bin'))
        part=p.read_bytes()
        p.write_bytes(part[:-1]+bytes([part[-1]^1]))
        self.reject()
    def test_missing_window_count(self):
        next(self.case.glob('ordered-window-counts-v1/*/*.bin')).unlink()
        self.reject()
    def test_false_maximum(self):
        self.change('validation.json',lambda b:b['rawMaxima'].update(standard=0.0))
        self.reject()
    def test_corrupt_native_return(self):
        self.change('discovery.json',lambda a:a['native'][1]['words'].__setitem__(0,'0'))
        self.reject()
    def test_missing_rank(self):
        self.change('discovery.json',lambda a:a['fixed'].pop())
        self.reject()
    def test_b_gate(self):
        self.change('validation.json',lambda b:b['reviews']['standard'].update(repeat=True))
        self.reject()
    def test_duplicated_key(self):
        (self.case/'validation.json').write_text('{"rank":2,"rank":null}')
        self.reject()
    def test_missing_surface(self):
        self.change('discovery.json',lambda a:a.update(surface=None))
        self.reject()
    def test_no_probability(self):
        self.change('validation.json',lambda b:b.update(fap=0.001))
        self.reject()
    def test_evidence_support(self):
        for val in (float('nan'),float('inf'),float('-inf')):
            with self.assertRaises(ValueError):
                evidence.partition(dict.fromkeys(evidence.ORDER,val))
        with self.assertRaises(ValueError):
            evidence.partition({'TP':1})
    def test_exact_cap(self):
        self.assertEqual([x['passes'] for x in boundaries.run()['checks']],[True,False])

if __name__=='__main__':
    root=Path(sys.argv.pop(1))
    unittest.main()
