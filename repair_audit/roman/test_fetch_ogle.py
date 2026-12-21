"""Focused offline checks for the official OGLE fallback and exact-hash pin."""
import hashlib
import importlib.util
from pathlib import Path
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('fetch_ogle', Path(__file__).with_name('fetch-ogle.py'))
ogle = importlib.util.module_from_spec(spec)
spec.loader.exec_module(ogle)


class OgleOfficialFallbackTest(unittest.TestCase):
    def test_primary_failure_and_mirror_hash_mismatch_do_not_win(self):
        calls = []
        expected = b'offline expected fixture; not observations'

        def loader(url, maximum):
            calls.append(url)
            self.assertEqual(maximum, ogle.FILE_LIMIT)
            if url == ogle.DIRECT:
                raise OSError('fixture for unavailable primary')
            if url == ogle.DIRECT_MIRRORS[0]:
                return b'not the pinned fixture'
            return expected

        with patch.object(ogle, 'SHA', hashlib.sha256(expected).hexdigest()):
            self.assertEqual(ogle.obtain(loader, attempts=1), (expected, ogle.DIRECT_MIRRORS[1]))
        self.assertEqual(calls, [ogle.DIRECT, *ogle.DIRECT_MIRRORS])

    def test_no_representation_can_bypass_pin(self):
        with self.assertRaisesRegex(RuntimeError, 'photometry SHA-256 mismatch'):
            ogle.obtain(lambda *_: b'malformed or unpinned data', attempts=1)


if __name__ == '__main__':
    unittest.main()
