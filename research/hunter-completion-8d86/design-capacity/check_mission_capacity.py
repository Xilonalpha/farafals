#!/usr/bin/env python3
"""Research design bound only: no target identities, score outcomes, or FAP estimates."""
import argparse
import hashlib
from html.parser import HTMLParser
import json
from math import comb, expm1, log
from pathlib import Path
import re
from urllib.parse import urlsplit


class Links(HTMLParser):
    def __init__(self):
        super().__init__()
        self.links = []
        self.text = []

    def handle_starttag(self, tag, attrs):
        if tag == 'a':
            self.links.extend(value for key, value in attrs if key == 'href' and value)

    def handle_data(self, data):
        self.text.append(data)


def parse(path, sha):
    raw = path.read_bytes()
    if hashlib.sha256(raw).hexdigest() != sha:
        raise ValueError(f'Unexpected official snapshot SHA: {path.name}')
    parsed = Links()
    parsed.feed(raw.decode('utf-8'))
    return parsed


def exact_acceptance(n):
    # X~Bin(n,1/100); CDF numerator is sum C(n,j)*99**(n-j).
    # One-sided alpha=1/40, compare using integers, not rounded floating CDFs.
    denominator = 100**n
    numerator = 0
    max_k = -1
    for k in range(n + 1):
        numerator += comb(n, k) * 99**(n-k)
        if 40*numerator > denominator:
            break
        max_k = k
    return {'n': n, 'maximum_events_at_one_percent': max_k,
            'zero_event_one_sided_97_5pct_upper': -expm1(log(0.025)/n),
            'hypothetical_power_at_half_percent': (sum(comb(n,j)*199**(n-j) for j in range(max_k+1))/200**n if max_k>=0 else 0.0)}


def main():
    p = argparse.ArgumentParser()
    p.add_argument('--source-dir', type=Path, default=Path(__file__).parent)
    a = p.parse_args()
    mast_sha = 'd689f253779f1a7803f13408132699abe81ac005a4fb0e3acfa4d233cdeb4dcb'
    nasa_sha = '29ed123459ed41665aa9554fbdb0d02968e19492b0a39442dc82f8dbac0674d7'
    index = parse(a.source_dir/'MAST-index.html', mast_sha)
    nasa = parse(a.source_dir/'NASA-data-products.html', nasa_sha)
    sectors = {'lc': [], 'ffic': []}
    for link in index.links:
        m = re.fullmatch(r'tesscurl_sector_(\d+)_(lc|ffic)\.sh', urlsplit(link).path.rsplit('/',1)[-1])
        if m:
            sectors[m[2]].append(int(m[1]))
    for key in sectors:
        if len(set(sectors[key])) != len(sectors[key]):
            raise ValueError('Duplicate index sector label')
    assert sorted(sectors['lc']) == [*range(1,110),1751]
    assert sorted(sectors['ffic']) == [*range(1,112),1751]
    assert re.search(r'16 CCDs on the spacecraft,\s*each of which is supported by 4 output channels', ' '.join(nasa.text))
    counts = {'ordinary_native_lc': len(sectors['lc'])-1,
              'all_native_lc_labels_including_special': len(sectors['lc']),
              'all_calibrated_ffi_labels_including_special': len(sectors['ffic'])}
    # Each complete A/B pair consumes two distinct detector-sector instances;
    # no instance can be shared across units. This is purely a pigeonhole bound.
    caps = {k: 16*v//2 for k,v in counts.items()}
    result = {'scope':'CONSERVATIVE_DESIGN_UPPER_BOUND_NOT_INDEPENDENCE_OR_FAP',
              'sources': {'MAST-index.html':mast_sha,'NASA-data-products.html':nasa_sha},
              'sector_counts':counts, 'ccd_per_sector':16,'native_lc_ccd_blocks':16*len(sectors['lc']),
              'pair_count_upper_bounds':caps,
              'generous_native_output_channel_pair_cap_not_validated':64*len(sectors['lc'])//2,
              'required_detector_sector_instances_for_calibration':20000,
              'minimum_sector_labels_for_calibration':1250,
              'minimum_sector_labels_for_calibration_and_validation':2750,
              'ideal_IID_binomial_design_only':[exact_acceptance(n) for n in (233,367,368,872,880,896,10000,12000)],
              'eligible_independent_nulls_certified_by_this_analysis':0,
              'fap':None,'fpp':None,'nfpp':None,'protected_access':False,'protocol_changed':False}
    print(json.dumps(result, indent=2,sort_keys=True))


if __name__ == '__main__':
    main()
