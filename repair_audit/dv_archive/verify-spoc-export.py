"""Compare emitted JSON with the original official MAST XML, not with Kotlin expectations."""
from pathlib import Path
import hashlib
import json
import re
import sys
import xml.etree.ElementTree as ET
from decimal import Decimal

products, exports = map(Path, sys.argv[1:])
ns = {"t": "http://www.nasa.gov/2018/TESS/DV"}
receipts = sorted(exports.glob("*.json"))
assert len(receipts) == 2
for receipt in receipts:
    d = json.loads(receipt.read_bytes())
    original = d["product_filename"]
    sector_a, sector_b, tic = re.fullmatch(r"tess\d{13}-s(\d{4})-s(\d{4})-(\d{16})-\d{5}_dvr\.xml", original).groups()
    # A routine export change must not smuggle a local score, local p-value,
    # FAP or publication verdict into archival evidence.
    assert set(d) == {
        "schema", "source", "scope", "product_filename", "archive_url", "original_xml_sha256",
        "tic_id", "search_first_sector", "search_last_sector",
        "sectors_observed_mask_index_0_is_sector_0", "tce_number",
        "official_period_days_decimal", "official_epoch_btjd_tdb_decimal",
        "pipeline_task_id", "bootstrap_transit_count", "bootstrap_significance_decimal",
        "exporter_app_version_name", "exporter_app_version_code", "exporter_app_application_id",
        "exporter_source_git_head", "exporter_source_git_state", "exporter_source_exact_git_commit",
    }
    assert d["exporter_source_git_state"] == "UNKNOWN"
    assert d["exporter_source_exact_git_commit"] is None
    assert d["source"] == "NASA TESS SPOC / MAST Data Validation Results XML"
    assert d["scope"] == "Official archived TCE only; not a local detection FAP or a planet probability"
    assert d["schema"] == "syntesys.tess-spoc-dvr-bootstrap-receipt.v1"
    assert d["archive_url"] == "https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F" + original
    assert (d["search_first_sector"],d["search_last_sector"],d["tic_id"]) == (int(sector_a),int(sector_b),str(int(tic)))
    raw = (products / original).read_bytes()
    assert hashlib.sha256(raw).hexdigest() == d["original_xml_sha256"]
    root = ET.fromstring(raw)
    assert root.attrib["pipelineTaskId"] == d["pipeline_task_id"]
    assert root.attrib["sectorsObserved"] == d["sectors_observed_mask_index_0_is_sector_0"]
    assert root.attrib["ticId"] == d["tic_id"] and root.attrib["simData"] == "false"
    ev, = [e for e in root.findall("t:planetResults", ns) if e.attrib["planetNumber"] == str(d["tce_number"])]
    cand, = ev.findall("t:planetCandidate", ns)
    b, = ev.findall("t:bootstrapResults", ns)
    assert cand.attrib["planetNumber"] == str(d["tce_number"])
    assert cand.attrib["orbitalPeriodInDays"] == d["official_period_days_decimal"]
    assert cand.attrib["epochTjd"] == d["official_epoch_btjd_tdb_decimal"]
    assert b.attrib["significance"] == d["bootstrap_significance_decimal"]
    assert Decimal(b.attrib["transitCount"]) == d["bootstrap_transit_count"] > 0
    assert "not a local detection FAP" in d["scope"]
    print(f"{receipt.name}: exact metadata, XML SHA, significance, and transit count")
assert {json.loads(r.read_bytes())["tce_number"] for r in receipts} == {1, 2}
