"""Exact inherited numerical extractor; does not execute its real-data main."""
import pathlib
import runpy
import sys
repository = pathlib.Path.cwd()
source = runpy.run_path(str(repository / "repair_audit/planet_hunter/replay-unpromoted.py"))["source"]()
assert "requireFitsHeap(" in source
assert "internal fun scanBoxLeastSquares(" in source
assert "internal fun predictSector(" in source
pathlib.Path(sys.argv[1]).write_text(source, encoding="utf-8")
