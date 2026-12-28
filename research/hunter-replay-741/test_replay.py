"""Mutation tests for the independent reader. All writes use ephemeral copies."""
import json
from pathlib import Path
import tempfile
import shutil
import sys
import unittest
import hashlib, struct, zlib, math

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

class LocalGridStateTest(unittest.TestCase):
    def check_grid(self,values,statuses,ordinal,peak):
        return reconstruct.classify_local_grid(values,statuses,ordinal,peak,6400)
    def test_positive_tie_first_ordinal(self):
        r=self.check_grid([0.,2.,2.],[(0,0,0),(3,0,0),(4,0,0)],1,2.)
        self.assertEqual((r['local_score_status'],r['local_raw_maximum']),('MEASURED_POSITIVE_RAW_MAXIMUM',2.))
        with self.assertRaises(AssertionError):
            self.check_grid([0.,2.,2.],[(0,0,0),(3,0,0),(4,0,0)],2,2.)
    def test_estimable_zero(self):
        r=self.check_grid([0.,0.],[(1,0,0),(0,0,0)],-1,0.)
        self.assertEqual((r['local_score_status'],r['local_raw_maximum']),('MEASURED_ESTIMABLE_ZERO_RAW_MAXIMUM',0.))
    def test_structural_bottom(self):
        r=self.check_grid([0.,0.],[(0,0,0),(0,0,0)],-1,0.)
        self.assertEqual((r['local_score_status'],r['local_raw_maximum']),('NO_ESTIMABLE_WINDOW_STRUCTURAL_BOTTOM',None))
    def test_zero_ordinal_is_not_positive_peak(self):
        with self.assertRaises(AssertionError):
            self.check_grid([0.,0.],[(1,0,0),(0,0,0)],0,0.)
    def test_full_zero_grid_archives(self):
        for finite,want,local in [(1,'MEASURED_ESTIMABLE_ZERO_RAW_MAXIMUM',0.0),
                                  (0,'NO_ESTIMABLE_WINDOW_STRUCTURAL_BOTTOM',None)]:
            with self.subTest(finite=finite), tempfile.TemporaryDirectory() as td:
                root=Path(td); n=3; key=hashlib.sha256(b'SYNTHETIC_ONLY').digest()
                scores=struct.pack('>3d',0.,0.,0.)
                m=struct.pack('>32siiidiidq',key,n,n,-1,0.,0,0,0.,zlib.crc32(scores))
                m+=hashlib.sha256(m).digest()
                H=reconstruct.H; sm,sc=H(m),H(scores)
                status=[(finite,0,0),(0,0,0),(0,0,0)]
                head=key+struct.pack('>i',n)
                order=hashlib.sha256(b'HUNTER_BLS_ORDERED_ORDINAL_SCORE_V1\n'+head)
                chain=hashlib.sha256(b'HUNTER_BLS_WINDOW_COUNT_ORDER_V1\n'+head).digest()
                for i,v in enumerate(status):
                    word=struct.pack('>id',i,0.)
                    order.update(word)
                    chain=hashlib.sha256(chain+word+struct.pack('>iii',*v)).digest()
                u=b'HWC1'+bytes.fromhex(sm)+struct.pack('>i',n)+chain
                u+=hashlib.sha256(u).digest()
                st=b''.join(struct.pack('>iii',*v) for v in status)
                wc,ws=H(u),H(st)
                ident=H(f'HUNTER_BLS_RETAINED_RAW_V1\n{sm}\n{sc}'.encode())
                wid=H(f'HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1\n{ident}\n{wc}\n{ws}'.encode())
                for folder,h,b in [('ordered-grid-v1',ident,m+scores),('ordered-window-counts-v1',wid,u+st)]:
                    path=root/folder/h[:2]/(h+'.bin')
                    path.parent.mkdir(parents=True)
                    path.write_bytes(b)
                for name,b in [('standard',m),('standard.scores',scores),
                               ('standard.window-commit-'+sm,u),('standard.window-counts',st)]:
                    (root/name).write_bytes(b)
                scan=dict(lane='standard',key=key.hex(),window=dict(gridPoints=n,maximum=4.,minimum=1.),
                    order=dict(evaluatedOrdinals=n,commitManifestSha256=sm,spectrumBytesSha256=sc,
                               ordinalScoreSha256=order.hexdigest(),rawMaximumSignalResidue=0.,firstMaximumOrdinal=-1),
                    counts=dict(evaluatedOrdinals=n,statusCommitSha256=wc,statusBytesSha256=ws,
                                scoreManifestSha256=sm,statusOrderSha256=chain.hex(),finiteInformationWindows=finite,
                                unknownOrdinals=0,untrustworthyOrdinals=0,positiveFiniteOrdinals=0,
                                estimableZeroOrdinals=finite,noEstimableWindowOrdinals=n-finite),
                    fit=dict(maximumSignalResidue=0.,uncensoredSde=0.,periodogram=[
                        dict(signalResidue=0.,periodDays=p) for p in (4.,2.,1.)]))
                peak,r=reconstruct.verify_grid(root,scan,with_status=True)
                self.assertEqual((peak,r['local_score_status'],r['local_raw_maximum']),(0.,want,local))
                scan['counts']['estimableZeroOrdinals']=1-finite
                with self.assertRaises(AssertionError):
                    reconstruct.verify_grid(root,scan,with_status=True)
    def test_unavailable_not_zero(self):
        for values,statuses,ordinal,peak in [
            ([0.],[(0,0,-1)],-1,0.),([0.],[(0,1,0)],-1,0.),
            ([0.],[(0,0,1)],-1,0.),([1.],[(0,0,0)],0,1.),
            ([0.],[(6401,0,0)],-1,0.),([float('nan')],[(1,0,0)],-1,0.)]:
            with self.subTest(values=values,statuses=statuses), self.assertRaises(AssertionError):
                self.check_grid(values,statuses,ordinal,peak)

if __name__=='__main__':
    root=Path(sys.argv.pop(1))
    unittest.main()
