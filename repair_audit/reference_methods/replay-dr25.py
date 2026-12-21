#!/usr/bin/env python3
"""Replay archived counts only. No FAP, algorithm fitting or detector output."""
import argparse
import collections
import csv
import hashlib
import json
import math
import re
import sqlite3
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
CLASSES = ('INJ1', 'INJ2', 'INJ3', 'INV', 'SCR1', 'SCR2', 'SCR3')
DEPTH_BINS = ('<100', '100–<1000', '1000–<10000', '>=10000', 'missing_or_invalid')
EVENT_ID = re.compile(r'(\d+)-(\d+)')
STAGING = {
    'tces': ('TCE_ID', 'KIC', 'Disp'),
    'plti': ('KIC_ID', 'i_depth', 'Recovered', 'TCE_ID', 'EB_injection', 'Offset_from_source', 'i_period', 'r_period')
}


def require(condition, label):
    if not condition:
        raise ValueError(label)


def rows(path, meta):
    require(path.stat().st_size == int(meta['bytes']), f'{path.name}: byte count')
    with path.open('rb') as raw:
        require(hashlib.file_digest(raw, 'sha256').hexdigest() == meta['sha256'], f'{path.name}: source digest')
    names = None
    cols = None
    group = None
    declared = None
    headers = 0
    count = 0
    with path.open(encoding='ascii') as handle:
        for line in handle:
            if line.startswith('\\runtype = '):
                group = line.split('=', 1)[1].strip()
            elif line.startswith('\\nrows = '):
                declared = int(line.split('=', 1)[1].strip())
            elif line.startswith('|'):
                headers += 1
                require(count == 0 and headers <= 4, f'{path.name}: invalid IPAC framing')
                if names is None:
                    pipes = [m.start() for m in re.finditer(r'\|', line)]
                    names = [line[a + 1:b].strip() for a, b in zip(pipes, pipes[1:])]
                    require(len(names) == len(set(names)), f'{path.name}: duplicate columns')
                    cols = {k: (pipes[names.index(k)] + 1, pipes[names.index(k) + 1]) for k in STAGING[meta['class']]}
            elif line.strip() and not line.startswith('\\'):
                require(cols is not None and headers == 4, f'{path.name}: missing headers')
                count += 1
                yield {k: line[a:b].strip() for k, (a, b) in cols.items()}
    require(group == meta['group'] and declared == int(meta['rows']) and count == int(meta['observed_rows']), f'{path.name}: group or row count')


def event_id(value, tic):
    m = EVENT_ID.fullmatch(value)
    require(m is not None and int(m[1]) == tic and int(m[2]) > 0, f'invalid event identifier {value!r}')
    return value


def depth_group(s):
    try:
        x = float(s)
    except ValueError:
        return DEPTH_BINS[-1]
    if not math.isfinite(x) or x <= 0:
        return DEPTH_BINS[-1]
    for i, boundary in enumerate((100, 1000, 10000)):
        if x < boundary:
            return DEPTH_BINS[i]
    return DEPTH_BINS[-2]


def ratio_group(injected, returned):
    try:
        p = float(injected)
        q = float(returned)
        if p <= 0 or q <= 0 or not math.isfinite(p) or not math.isfinite(q):
            return "MISSING"
        ratio = q / p
    except ValueError:
        return "MISSING"
    for label, exact in (("1:1", 1.0), ("1:2", 0.5), ("2:1", 2.0), ("1:3", 1.0 / 3), ("3:1", 3.0)):
        if abs(ratio / exact - 1.0) <= 0.001:
            return label
    return "OTHER"


def replay(directory, scratch):
    with (HERE / 'dr25-products.tsv').open(encoding='utf-8') as input:
        manifest = {(r['group'], r['class']): r for r in csv.DictReader(input, delimiter='\t')}
    require(set(manifest) == ({(g, 'tces') for g in CLASSES} | {(g, 'plti') for g in CLASSES[:3]}), 'manifest coverage')
    with tempfile.TemporaryDirectory(dir=scratch) as work:
        with sqlite3.connect(Path(work) / 'reference.sqlite') as db:
            db.executescript('''
                CREATE TABLE tce (id TEXT PRIMARY KEY NOT NULL, kic INTEGER NOT NULL,
                    disp TEXT NOT NULL CHECK(disp IN ('PC','FP')));
                CREATE TABLE injection (kic INTEGER NOT NULL, id TEXT, recovered INTEGER NOT NULL,
                    depthbin TEXT NOT NULL, eb INTEGER NOT NULL, offset INTEGER NOT NULL, ratio TEXT NOT NULL);
            ''')
            report = {}
            for group in CLASSES:
                t = manifest[group, 'tces']
                db.execute('DELETE FROM tce')
                db.execute('DELETE FROM injection')

                def events():
                    for row in rows(directory / t['file'], t):
                        kic = int(row['KIC'])
                        require(kic > 0, 'non-positive KIC')
                        yield event_id(row['TCE_ID'], kic), kic, row['Disp']

                db.executemany('INSERT INTO tce VALUES (?,?,?)', events())
                count, targets = db.execute('SELECT COUNT(*), COUNT(DISTINCT kic) FROM tce').fetchone()
                disposition = dict(db.execute('SELECT disp, COUNT(*) FROM tce GROUP BY disp'))
                item = {'header_tce_rows': int(t['rows']), 'parsed_tce_rows': count,
                        'tce_completeness': 'ROW_COUNT_MATCHES_HEADER' if count == int(t['rows']) else 'MISSING_ROWS_VS_HEADER',
                        'distinct_kic_with_tce': targets,
                        'pc_among_tce': disposition.get('PC', 0), 'fp_among_tce': disposition.get('FP', 0)}
                report[group] = item
                if group not in CLASSES[:3]:
                    continue
                m = manifest[group, 'plti']

                def injections():
                    for row in rows(directory / m['file'], m):
                        kic = int(row['KIC_ID'])
                        recovered = int(row['Recovered'])
                        eb, offset = int(row['EB_injection']), int(row['Offset_from_source'])
                        require(kic > 0 and recovered in (0, 1, 2) and eb in (0, 1) and offset in (0, 1), 'invalid injection label')
                        label = row['TCE_ID']
                        yield (kic, None if label in ('null', '') else event_id(label, kic),
                               recovered, depth_group(row['i_depth']), eb, offset, ratio_group(row['i_period'],row['r_period']))

                db.executemany('INSERT INTO injection VALUES (?,?,?,?,?,?,?)', injections())
                count, targets, nrec, nunknown, nebs, offsets = db.execute(
                    'SELECT COUNT(*),COUNT(DISTINCT kic),SUM(recovered=1),SUM(recovered=2),SUM(eb),SUM(offset) FROM injection').fetchone()
                item.update(injected_signal_rows=count, distinct_injected_kic=targets, positive_flag_1=nrec,
                            flag_0=count-nrec-nunknown, undocumented_flag_2=nunknown,
                            labelled_eb_injections=nebs, labelled_off_target_injections=offsets)
                for flag in (1, 2):
                    recap = dict(db.execute("""
                        SELECT COALESCE(tce.disp, 'MISSING'), COUNT(*) FROM injection
                        LEFT JOIN tce USING(id) WHERE injection.recovered = ? GROUP BY tce.disp
                    """, (flag,)))
                    item[f'flag_{flag}_robovetter_join'] = {k: recap.get(k, 0) for k in ('PC', 'FP', 'MISSING')}
                    count_linked, targets_linked = db.execute(
                        'SELECT COUNT(id),COUNT(DISTINCT id) FROM injection WHERE recovered=?',(flag,)).fetchone()
                    item[f'flag_{flag}_reused_tce_rows'] = count_linked-targets_linked
                    item[f'flag_{flag}_period_ratio_diagnostic'] = dict(db.execute(
                        'SELECT ratio,COUNT(*) FROM injection WHERE recovered=? GROUP BY ratio',(flag,)))
                    require(sum(recap.values()) == (nrec if flag == 1 else nunknown), f'flag {flag} join tally')
                bins = {b: {'rows': total, 'flag_1': n, 'flag_2': u} for b, total, n, u in db.execute(
                    'SELECT depthbin,COUNT(*),SUM(recovered=1),SUM(recovered=2) FROM injection GROUP BY depthbin')}
                item['depth_ppm'] = {b: bins.get(b, {'rows': 0, 'flag_1': 0, 'flag_2': 0}) for b in DEPTH_BINS}
                require(sum(x['rows'] for x in bins.values()) == count, 'injection tally does not reconcile')
            db.commit()
            return {'scope': 'published Kepler DR25 simulated control products only (not observations or TESS FAP)',
                    'groups': report}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('official_tables', type=Path)
    parser.add_argument('--scratch', type=Path)
    args = parser.parse_args()
    print(json.dumps(replay(args.official_tables, args.scratch), indent=2, ensure_ascii=False))
