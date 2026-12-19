"""Independent, standard-library verification of the pinned WASP-12 SPOC FITS fixture."""
from pathlib import Path
import hashlib, json, math, statistics, struct, sys

p = Path(sys.argv[1])
b = p.read_bytes()
assert hashlib.sha256(b).hexdigest() == "bf74a16f6e0c40b693a66de922e142d446cb44cee5bb7f26843062e436957f63"
def header(offset):
    cards = {}
    for i in range(offset, len(b), 80):
        card = b[i:i+80].decode("ascii")
        key = card[:8].strip()
        if key == "END":
            return cards, (i + 80 + 2879) // 2880 * 2880
        if card[8:10] == "= ":
            raw = card[10:].lstrip()
            cards[key] = (raw.split("'", 2)[1] if raw.startswith("'") else raw.split("/", 1)[0]).strip()
    raise ValueError("Missing FITS END")

primary, table_start = header(0)
assert primary["NAXIS"] == "0" and primary["TICID"] == "86396382" and primary["SECTOR"] == "20"
table, data_start = header(table_start)
assert table["XTENSION"] == "BINTABLE" and table["TIMESYS"] == "TDB"
assert int(table["BJDREFI"]) == 2457000 and float(table["BJDREFF"]) == 0
assert abs(float(table["TIMEDEL"]) * 86400 - 120.0) < 1e-6
fields = {}
position = 0
formats = {"D": (8, ">d"), "E": (4, ">f"), "J": (4, ">i")}
for j in range(1, int(table["TFIELDS"]) + 1):
    width, fmt = formats[table[f"TFORM{j}"]]
    fields[table[f"TTYPE{j}"]] = position, fmt
    position += width
assert position == int(table["NAXIS1"])
def get(name, row):
    offset, fmt = fields[name]
    return struct.unpack_from(fmt,b,row+offset)[0]
rows = []
for k in range(int(table["NAXIS2"])):
    row = data_start + k * position
    t, f = get("TIME",row), get("PDCSAP_FLUX",row)
    if get("QUALITY",row) == 0 and math.isfinite(t) and math.isfinite(f) and f > 0:
        rows.append((t,f,get("PDCSAP_FLUX_ERR", row)))
by_time = {}
for row in rows:
    by_time.setdefault(row[0],[]).append(row)
rows = sorted(v[0] for v in by_time.values() if len(v) == 1)
m = statistics.median(x[1] for x in rows)
print(json.dumps(dict(tic=primary["TICID"], sector=int(primary["SECTOR"]), all_rows=int(table["NAXIS2"]),
    points=len(rows), bjd_first=rows[0][0]+2457000, bjd_last=rows[-1][0]+2457000,
    relative_first=rows[0][1]/m, uncertainty_first=rows[0][2]/m, median_flux=m), sort_keys=True))
