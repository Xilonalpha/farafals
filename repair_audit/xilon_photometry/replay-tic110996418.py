#!/usr/bin/env python3
"""Independent read-only numerical mirror of 886bdc8 DIP and event-window math.
Requires Python 3, numpy, curl. Uses no synthetic photometry or local FAP.
"""
import collections
import concurrent.futures
import hashlib
import json
import math
import resource
import subprocess
import time

import numpy as np

M = "https://mast.stsci.edu/api/v0.1/Download/file/?uri=mast:TESS/product/"
E = "https://exo.mast.stsci.edu/api/v0.1/dvdata/tess/110996418/"
Q = "/?tce=1&sector=s0046-s0046"
SOURCES = {
    "dvt": (M + "tess2021337012456-s0046-s0046-0000000110996418-00547_dvt.fits",
            "f092f6a0cbccdca1ae578d6528798f22d4dd230885d22abf99b13c919db7d60c"),
    "lc": (M + "tess2021336043614-s0046-0000000110996418-0217-s_lc.fits",
           "939adcf57af0bd9b8ca1a1e4adbf5f467e871138d4bf19e74142c8d0e32072f0"),
    "info": (E + "info" + Q,
             "e582953e5679c3c21db77a61bcf69387e92cb7922d47a580e3781dd668d5714f"),
    "table": (E + "table" + Q,
              "6cc63d06f4722b7736e95a389f040bb5e24f3c92bae54944777828f5ac7528ae"),
}


def fetch(key):
    url, digest = SOURCES[key]
    b = subprocess.check_output(["curl", "--fail", "--silent", "--show-error", "--location",
                                 "--proto", "=https", "--proto-redir", "=https", "--retry", "2",
                                 "--max-time", "50", url])
    if hashlib.sha256(b).hexdigest() != digest:
        raise ValueError(f"{key}: MAST response differs from the archived baseline")
    return b


def hdus(b):
    pos = 0
    while pos < len(b):
        header = {}
        for offset in range(pos, len(b), 80):
            card = b[offset:offset+80].decode("ascii")
            key = card[:8].strip()
            if key == "END":
                payload = ((offset + 80 + 2879) // 2880) * 2880
                break
            if card[8:10] == "= ":
                raw = card[10:].strip()
                header[key] = raw.split("'")[1].strip() if raw.startswith("'") else raw.split("/")[0].strip()
        else:
            raise ValueError("Missing FITS header END")
        ndim = int(header["NAXIS"])
        size = (math.prod(int(header[f"NAXIS{i+1}"]) for i in range(ndim)) if ndim else 0)
        size = size * abs(int(header["BITPIX"])) // 8 + int(header.get("PCOUNT", 0))
        data = None
        if header.get("XTENSION") == "BINTABLE":
            # All columns of these exact two pinned BINTABLEs are scalar D/E/J.
            kinds = {"D": ">f8", "E": ">f4", "J": ">i4"}
            d = np.dtype([(header[f"TTYPE{i}"], kinds[header[f"TFORM{i}"]])
                          for i in range(1, int(header["TFIELDS"]) + 1)])
            assert d.itemsize == int(header["NAXIS1"])
            data = np.frombuffer(b, dtype=d, count=int(header["NAXIS2"]), offset=payload)
        yield header, data
        pos = payload + ((size + 2879) // 2880) * 2880


def median_upper(x):
    return float(np.sort(x)[len(x)//2])


def dip_mirror(x, residual):
    c = collections.Counter(x)
    keep = np.array([c[v] == 1 for v in x]) & (residual + 1.0 > 0.0)
    x, f = x[keep], residual[keep] + 1.0
    f /= median_upper(f)
    sigma = 1.4826 * median_upper(abs(f - 1.0))
    gap = 3 * median_upper(np.diff(x))
    dips, segment = [], []

    def finish():
        n = len(segment)
        if n < 2:
            return
        drop = 1 - float(np.mean(f[segment]))
        score = drop / (sigma * math.sqrt(1/n + 1/(len(x)-n)))
        dips.append((score, drop * 1e6, n, float(x[segment[0]]), float(x[segment[-1]])))

    for i, point in enumerate(f):
        if segment and x[i] - x[segment[-1]] > gap:
            finish()
            segment.clear()
        if point < 1.0 - 1.5 * sigma:
            segment.append(i)
        else:
            finish()
            segment.clear()
    finish()
    return {"selected_rows": len(x), "mad_ppm": sigma * 1e6,
            "gap_cycles": gap, "top_raw_segment": max(dips) if dips else None}


def acf(values, t, cadence, use):
    x, t, cadence = values[use], t[use], cadence[use]
    mean = x.mean()
    variance = np.mean((x-mean)**2)
    result = {}
    for lag in (1, 2, 5, 10, 20, 30, 60, 120):
        dst = np.searchsorted(cadence, cadence+lag)
        exists = (dst < len(x)) & (cadence[dst.clip(max=len(x)-1)] == cadence+lag)
        i, j = np.flatnonzero(exists), dst[exists]
        actual = np.abs(t[j]-t[i]-lag/720) < .02*lag/720
        i, j = i[actual], j[actual]
        result[lag] = [len(i), float(np.mean((x[i]-mean)*(x[j]-mean))/variance)]
    return result


def main():
    with concurrent.futures.ThreadPoolExecutor(4) as pool:
        blobs = dict(zip(SOURCES, pool.map(fetch, SOURCES)))
    stamp = time.process_time()
    (ph, _), (h, d), (_, dstat) = hdus(blobs["dvt"])
    (lph, _), (lh, l), (_, _) = hdus(blobs["lc"])
    api = json.loads(blobs["info"])["DV Data Header"]
    table = json.loads(blobs["table"])["data"]
    assert ph["TICID"] == lph["TICID"] == "110996418"
    assert ph["SECTOR"] == lph["SECTOR"] == "46"
    assert h["EXTNAME"] == api["EXTNAME"] == "TCE_1"
    assert api["SECTORS"] == "s0046-s0046"
    assert h["TIMESYS"] == lh["TIMESYS"] == "TDB"
    assert h["TIMEUNIT"] == lh["TIMEUNIT"] == "d"
    assert h["BJDREFI"] == lh["BJDREFI"] == "2457000"
    assert float(h["BJDREFF"]) == float(lh["BJDREFF"]) == 0
    assert h["TUNIT4"] == "days" and h["TUNIT8"] == "dimensionless"
    P, epoch, hours = (float(h[k]) for k in ("TPERIOD", "TEPOCH", "TDUR"))
    assert [P, epoch, hours] == [api[k] for k in ("TPERIOD", "TEPOCH", "TDUR")]
    assert len(d) == len(l) == len(table) == 19542
    assert np.array_equal(d["CADENCENO"], dstat["CADENCENO"])
    assert np.array_equal(d["CADENCENO"], l["CADENCENO"])
    assert np.nanmax(abs(d["TIME"]-l["TIME"])) < 2e-10
    for api_key, fits_key in (("PHASE","PHASE"), ("LC_DETREND","LC_DETREND"), ("MODEL_INIT","MODEL_INIT")):
        api_values = np.array([r.get(api_key) if r.get(api_key) is not None else np.nan for r in table])
        assert np.array_equal(api_values, d[fits_key], equal_nan=True), api_key
    f, t, cadence = d["LC_DETREND"].astype(float), d["TIME"], d["CADENCENO"]
    use = np.isfinite(d["PHASE"]) & np.isfinite(f) & np.isfinite(t)
    lf, lt = l["PDCSAP_FLUX"].astype(float), l["TIME"]
    lu = np.isfinite(lt) & np.isfinite(lf) & (lf > 0) & (l["QUALITY"] == 0)
    assert np.array_equal(use, lu) and np.count_nonzero(use) == 15617
    assert np.all(dstat["QUALITY"][use] == 0)
    ix = np.flatnonzero(use)
    cycles = np.full(len(use), np.nan)
    cycles[ix] = [math.remainder(float(d["PHASE"][i])/P, 1.0) for i in ix]
    ix = ix[np.argsort(cycles[ix], kind="stable")]
    x, fx = cycles[ix], f[ix]
    half = hours / (24*P) * .5
    i, c = fx[abs(x) <= half], fx[abs(x) <= .6*half]
    o = fx[(abs(x) > 1.4*half) & (abs(abs(x)-.5) > .8*half)]
    noise = o.std(ddof=1)
    whole = o.mean()-i.mean()
    depth = o.mean()-c.mean()
    score = whole/(noise*math.sqrt(1/len(i)+1/len(o)))
    ds = {}
    for n in (80, 160, 320, len(x)):
        pos = (np.arange(n)*(len(x)/n)).astype(int)
        ds[n] = dip_mirror(x[pos], fx[pos])
    z, dip_depth, k, a, b = ds[160]["top_raw_segment"]
    oldpos = (np.arange(160)*(len(x)/160)).astype(int)
    relevant = ix[oldpos][(x[oldpos] >= a) & (x[oldpos] <= b)]
    assert [int(cadence[j]) for j in relevant] == [961366, 972775]
    assert math.isclose(score, 14.552075187794777, rel_tol=1e-10)
    assert math.isclose(depth*1e6, 11300.530165666321, rel_tol=1e-10)
    assert k == 2 and math.isclose(z, 3.8194298277717973, rel_tol=1e-10)
    assert math.isclose(dip_depth, 20955.716118386757, rel_tol=1e-10)
    time_phase = np.remainder((t-epoch)/P+.5,1.0)-.5
    out = abs(time_phase) > 1.4*half
    lc_median = float(np.median(lf[lu]))
    result = {
        "products": {key: {"url": url, "sha256": sha, "bytes": len(blobs[key])}
                     for key, (url, sha) in SOURCES.items()},
        "exact_api_fits_phase_flux_model_arrays_match": True,
        "valid_rows": len(ix), "btjd_minmax": [float(t[use].min()), float(t[use].max())],
        "period_days": P, "epoch_bjd_tdb": epoch+2457000, "duration_hours": hours,
        "official_tsnr": api["TSNR"], "official_depth_ppm": api["TDEPTH"],
        "official_maxmes": api["MAXMES"], "official_reported_ntrans": api["NTRANS"],
        "max_saved_phase_vs_time_wrap_difference_cycles": float(np.max(abs(cycles[use]-time_phase[use]))),
        "raw_pdcsap_median_native_flux_units": lc_median,
        "dv_detrend_median_residual": float(np.median(f[use])),
        "dip160_winner_cadences": [dict(cadence=int(cadence[j]), btjd=float(t[j]),
                                    phase_cycles=float(cycles[j]), detrended_residual=float(f[j]))
                                   for j in relevant],
        "dip160_winner_elapsed_days": float(abs(np.diff(t[relevant])[0])),
        "legacy_dip_by_visual_count": ds,
        "xilon_event": {"oot_n": len(o), "in_n": len(i), "core_n": len(c),
                         "rms_ppm": noise*1e6, "core_depth_ppm": depth*1e6,
                         "box_depth_ppm": whole*1e6, "white_noise_snr": score},
        "acf_outside_1p4_half_width_dv": acf(f, t, cadence, use & out),
        "acf_outside_1p4_half_width_pdcsap": acf(lf/lc_median, lt, cadence, lu & out),
        "host_python_cpu_seconds_excludes_download": time.process_time()-stamp,
        "host_python_linux_ru_maxrss_kib": resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,
    }
    print(json.dumps(result, indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
