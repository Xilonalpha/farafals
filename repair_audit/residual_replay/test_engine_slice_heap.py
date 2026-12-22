from pathlib import Path
import runpy
import unittest
from fap_method_pilot import ENGINE, engine_slice

class EngineSliceHeapTests(unittest.TestCase):
    def test_exact_production_heap_guard_is_in_every_common_slice(self):
        raw=ENGINE.read_text()
        start=raw.index('    internal class FitsMemoryBudgetExceeded')
        stop=raw.index('    private class RosterCoverage',start)
        guard=raw[start:stop]
        self.assertIn('throw FitsMemoryBudgetExceeded()',guard)
        extracted=engine_slice(raw)
        self.assertEqual(extracted.count(guard),1)
        self.assertEqual(extracted.count('private fun requireFitsHeap('),1)
        self.assertIn('import java.io.IOException',extracted)
        self.assertGreaterEqual(extracted.count('requireFitsHeap('),3)
        common=runpy.run_path('repair_audit/planet_hunter/replay-unpromoted.py')['source']()
        self.assertEqual(common.count(guard),1)
