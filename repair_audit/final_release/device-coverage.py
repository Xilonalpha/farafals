"""Generate requested Android coverage, never infer visual passes from an inventory or workflow."""
import csv
from itertools import product
from pathlib import Path
import subprocess
import sys

root = Path(__file__).resolve().parents[2]
out = Path(sys.argv[1]).resolve()
out.mkdir(parents=True, exist_ok=True)
subprocess.run([sys.executable, root/'repair_audit/ui_visual/check-surfaces.py', '--out', out], check=True)
with (out/'ui-surfaces.tsv').open() as f:
    ids = [row['id'] for row in csv.DictReader(f, delimiter='\t')]
if len(ids) != len(set(ids)) or not ids:
    raise ValueError('Inventory must have unique nonempty entries')
with (out/'requested-device-coverage.tsv').open('x',newline='') as f:
    writer = csv.writer(f, delimiter='\t', lineterminator='\n')
    writer.writerow(['api','base_width_dp','orientation','language','font_percent','surface_id','status','proof'])
    for row in product(range(30,37), (320,360,393,412,480,600), ('portrait','landscape'),
                       ('ro','en','it','de'), (100,130,150,200), ids):
        writer.writerow((*row,'NOT_RUN',''))
