"""Verify the frozen public TAP rows against the actual Android curated source."""
import json
import math
import re
from pathlib import Path

here = Path(__file__).resolve().parent
repo = here.parent.parent
source = (repo / "app/src/main/java/com/synthesis/data/repository/exoplanet/AdvancedDiscoveryRepository.kt").read_text()
section = source.split("fun getCuratedLiveTransits(", 1)[1].split("suspend fun runCustomDilutionDeblend", 1)[0]
calls = section.split("skyRadarEngine.computeNextTransit(")[1:]
assert len(calls) == 3

def argument(block, name):
    return re.search(rf"^\s*{name} = ([^,\n]+)", block, flags=re.MULTILINE).group(1).strip().strip('"')

for i, (slug, citation) in enumerate((
    ("TOI-700-e", "GILBERT_ET_AL_2023"),
    ("TOI-1231-b", "BURT_ET_AL__2021"),
    ("TOI-1895.01", None),
)):
    rows = json.loads((here / f"{slug}.json").read_bytes())
    block = calls[i]
    if citation:
        row, = [r for r in rows if citation in r["pl_refname"] and r["pl_tsystemref"] == "BJD-TDB"]
        assert argument(block, "ticId") == row["tic_id"].removeprefix("TIC ")
        assert argument(block, "epochBtjd").endswith(" - 2457000.0")
        assert float(argument(block, "epochBtjd").split()[0]) == row["pl_tranmid"]
        assert float(argument(block, "apparentVisualMag")) == row["sy_vmag"]
        duration = row["pl_trandur"]
        depth = row["pl_trandep"]
        if depth is None:
            assert argument(block, "transitDepthPpm") == "null"
        else:
            assert argument(block, "transitDepthPpm").endswith(" * 10_000.0")
            assert float(argument(block, "transitDepthPpm").split()[0]) == depth
    else:
        row, = rows
        assert row["tfopwg_disp"] == "PC"
        assert argument(block, "ticId") == str(row["tid"])
        assert argument(block, "epochBtjd") == "null"
        assert argument(block, "apparentVisualMag") == "null"
        assert float(argument(block, "transitDepthPpm")) == row["pl_trandep"]
        duration = row["pl_trandurh"]
    assert float(argument(block, "periodDays")) == row["pl_orbper"]
    assert float(argument(block, "transitDurationHours")) == duration
    assert float(argument(block, "rightAscension")) == row["ra"]
    assert float(argument(block, "declination")) == row["dec"]
    assert math.isfinite(row["pl_tranmid"])
    print(f"{slug}: source identity, ephemeris admissibility and units matched")
