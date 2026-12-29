"""Small synthetic parser tests, not astronomical observations."""
import hashlib
import importlib.util
import tempfile
import unittest
from pathlib import Path

package = importlib.util.spec_from_file_location('reference_dr25', Path(__file__).with_name('replay-dr25.py'))
reader = importlib.util.module_from_spec(package)
package.loader.exec_module(reader)


def fixture(status='FP', n=1):
    names = ('TCE_ID', 'KIC', 'Disp')
    widths = (13, 9, 6)
    columns = lambda fields: '|' + '|'.join(s.ljust(w) for s, w in zip(fields, widths)) + '|\n'
    values = ''.join(' ' + s.ljust(w) for s, w in zip(('000000123-01', '123', status), widths)) + ' \n'
    return ('\\runtype = INV\n' + f'\\nrows = {n}\n'
            + columns(names) + columns(('char', 'int', 'char')) + columns(('','',''))
            + columns(('null','null','null')) + values).encode('ascii')


class ArchivedControlInputTests(unittest.TestCase):
    def assert_fixture(self, data, **metadata):
        with tempfile.TemporaryDirectory() as work:
            p = Path(work) / 'inv_tces.txt'
            p.write_bytes(data)
            meta = {'file': p.name, 'bytes': len(data), 'sha256': hashlib.sha256(data).hexdigest(),
                    'group': 'INV', 'class': 'tces', 'rows': 1, 'observed_rows': 1, **metadata}
            return list(reader.rows(p, meta))

    def test_fixed_width_columns_and_pinned_bytes(self):
        self.assertEqual(self.assert_fixture(fixture()), [{'TCE_ID':'000000123-01','KIC':'123','Disp':'FP'}])
        with self.assertRaisesRegex(ValueError,'source digest'):
            self.assert_fixture(fixture('PC'), sha256=hashlib.sha256(fixture()).hexdigest())

    def test_unexpected_completeness_difference_stops_parse(self):
        with self.assertRaisesRegex(ValueError, 'row count'):
            self.assert_fixture(fixture(n=2), rows=2, observed_rows=2)
        self.assertEqual(len(self.assert_fixture(fixture(n=2), rows=2, observed_rows=1)), 1)

    def test_diagnostics_do_not_round_unknown_into_known(self):
        self.assertEqual(reader.ratio_group('12','6'),'1:2')
        self.assertEqual(reader.ratio_group('12','5'),'OTHER')
        self.assertEqual(reader.ratio_group('0','1'),'MISSING')
        self.assertEqual(reader.depth_group('100'),'100–<1000')
        with self.assertRaises(ValueError):
            reader.event_id('000000123-01',321)


if __name__ == '__main__':
    unittest.main()
