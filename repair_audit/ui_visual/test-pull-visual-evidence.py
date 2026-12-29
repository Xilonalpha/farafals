#!/usr/bin/env python3
"""Host-only transport contract, no synthetic astronomical observations."""
import hashlib
import importlib.util
import pathlib
import shlex
import tempfile
import unittest
from contextlib import redirect_stdout
import io

spec = importlib.util.spec_from_file_location('pull_visual', pathlib.Path(__file__).with_name('pull-visual-evidence.py'))
m = importlib.util.module_from_spec(spec); spec.loader.exec_module(m)

class MockDevice:
    def __init__(self):
        self.files = {'capture-geometry.tsv': b'receipt-1\n', 'one.png': b'png fixture one'}
        self.pulls = []
        self.fault = None
    def __call__(self, cmd):
        if cmd.startswith('sh -c '):
            return ''.join(f'{hashlib.sha256(v).hexdigest()}  ./{k}\n' for k,v in sorted(self.files.items())).encode()
        if cmd.startswith('cat '):
            name = shlex.split(cmd)[1].split('files/visual-audit/after/',1)[1]
            self.pulls.append(name)
            if self.fault == name:
                return b'truncated'
            return self.files[name]
        raise AssertionError(cmd)

class TestEvidence(unittest.TestCase):
    def test_inventory_path_and_geometry(self):
        for bad in ['', '0'*64 + '  ./../escape\n', '0'*64+'  ./image.png\n',
                    '0'*64+'  ./capture-geometry.tsv\n'+'1'*64+'  ./capture-geometry.tsv\n']:
            with self.assertRaises(ValueError):
                m.inventory(bad.encode())
    def test_delta_and_interrupted_recovery(self):
        with tempfile.TemporaryDirectory() as td, redirect_stdout(io.StringIO()):
            d = pathlib.Path(td); dest=d/'host'; receipt=d/'receipt.txt'; dev=MockDevice()
            self.assertEqual(m.sync('files/visual-audit/after',dest,receipt,dev),2)
            self.assertEqual(len(dev.pulls),2)
            self.assertEqual(m.sync('files/visual-audit/after',dest,receipt,dev),0)
            self.assertEqual(len(dev.pulls),2)
            previous = receipt.read_bytes()
            dev.files['capture-geometry.tsv']=b'receipt-1\nreceipt-2\n';dev.files['two.png']=b'png fixture two'
            dev.fault='two.png'
            with self.assertRaises(ValueError):m.sync('files/visual-audit/after',dest,receipt,dev)
            self.assertFalse((dest/'two.png').exists());self.assertEqual(receipt.read_bytes(),previous)
            self.assertEqual((dest/'one.png').read_bytes(),dev.files['one.png'])
            dev.fault=None
            self.assertEqual(m.sync('files/visual-audit/after',dest,receipt,dev),1)
            self.assertEqual((dest/'capture-geometry.tsv').read_bytes(),dev.files['capture-geometry.tsv'])
            self.assertEqual(len(receipt.read_text().splitlines()),3)
            dev.files['one.png']=b'replaced source';dev.fault='one.png'
            with self.assertRaises(ValueError):m.sync('files/visual-audit/after',dest,receipt,dev)
            self.assertEqual((dest/'one.png').read_bytes(),b'png fixture one')
    def test_unknown_device_scope_fails(self):
        with tempfile.TemporaryDirectory() as d:
            with self.assertRaises(ValueError):m.sync('files/real-user-data',pathlib.Path(d),pathlib.Path(d)/'receipt',MockDevice())

if __name__ == '__main__':
    unittest.main()
