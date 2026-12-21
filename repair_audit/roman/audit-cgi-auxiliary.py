"""Independent, hash-pinned Roman CGI commissioning detector-level check."""
import argparse
from collections import Counter
import hashlib
import json
from math import isfinite
from pathlib import Path
import struct

BLOCK = 2880
SAMPLES = 1024**2
EXPECTED = "4c53a81513f93b123277c70a99edb919e8fd8222345770429af9f46f95e9eb78"
URL = ("https://mast.stsci.edu/search/roman_cgi/api/v0.1/retrieve_product?"
       "product_name=cgi_0116302001001001001_20261113t0100303_l2b.fits")


def read_pinned(path):
    if path.stat().st_size != 10_725_120:
        raise ValueError("unexpected CGI FITS length")
    body = path.read_bytes()
    if hashlib.sha256(body).hexdigest() != EXPECTED:
        raise ValueError("CGI FITS SHA-256 mismatch")
    return body


def hdus(body):
    pos = 0
    while pos < len(body):
        headers = {}
        while True:
            text = body[pos:pos + 80].decode("ascii")
            pos += 80
            field = text[:8].strip()
            if field == "END":
                break
            if len(text) != 80:
                raise ValueError("missing END")
            if text[8:10] == "= ":
                headers.setdefault(field, text[10:].split("/", 1)[0].strip().strip("'").strip())
        pos = (pos + BLOCK - 1) // BLOCK * BLOCK
        dimensions = tuple(int(headers[f"NAXIS{a + 1}"]) for a in range(int(headers["NAXIS"])))
        count = 0 if not dimensions else 1
        for n in dimensions:
            count *= n
        size = (count + int(headers.get("PCOUNT", 0))) * int(headers.get("GCOUNT", 1))
        size *= abs(int(headers["BITPIX"])) // 8
        yield headers, dimensions, pos
        pos += (size + BLOCK - 1) // BLOCK * BLOCK
    if pos != len(body):
        raise ValueError("padding mismatch")


def audit(path):
    body = read_pinned(path)
    primary, science, error, dq, bias = tuple(hdus(body))
    assert primary[1] == () and science[1] == (1024, 1024)
    assert science[0]["BITPIX"] == "-32" and science[0]["BUNIT"] == "photoelectron"
    assert error[0]["EXTNAME"] == "ERR" and error[1] == (1024, 1024, 1)
    assert error[0]["BITPIX"] == "-32" and error[0]["LAYER_1"] == "combined_error"
    assert error[0]["BUNIT"] == "photoelectron"
    assert dq[1] == (1024, 1024) and dq[0]["BITPIX"] == "16" and dq[0]["EXTNAME"] == "DQ"
    assert dq[0]["BSCALE"] == "1" and dq[0]["BZERO"] == "32768"
    assert bias[1] == (1024,) and bias[0]["EXTNAME"] == "BIAS" and bias[0]["BITPIX"] == "-32"
    fluxes = struct.iter_unpack(">f", memoryview(body)[science[2]:science[2] + 4*SAMPLES])
    errors = struct.iter_unpack(">f", memoryview(body)[error[2]:error[2] + 4*SAMPLES])
    quality = struct.iter_unpack(">h", memoryview(body)[dq[2]:dq[2] + 2*SAMPLES])
    code_counts = Counter()
    finite_science = positive_error = admitted = disagreement = 0
    for (f,), (e,), (signed,) in zip(fluxes, errors, quality, strict=True):
        code = signed + 32768
        code_counts[code] += 1
        finite = isfinite(f)
        error_ok = isfinite(e) and e > 0
        finite_science += finite
        positive_error += error_ok
        admitted += finite and error_ok and code == 0
        disagreement += finite != (code == 0)
    finite_bias = sum(isfinite(x) for (x,) in
                      struct.iter_unpack(">f", memoryview(body)[bias[2]:bias[2] + 4096]))
    assert code_counts == {0: 1047395, 34: 20, 130: 1000, 162: 161}
    assert (finite_science, positive_error, admitted, disagreement, finite_bias) == (1047395, 1048576, 1047395, 0, 1024)
    return dict(product_source=URL, product_sha256=EXPECTED, product_bytes=len(body),
                scope="CGI_COMMISSIONING_L2B_DETECTOR_ONLY", quality_codes=dict(sorted(code_counts.items())),
                finite_science=finite_science, finite_positive_combined_error=positive_error,
                finite_science_zero_dq_and_positive_error=admitted,
                science_quality_disagreements=disagreement, finite_bias_entries=finite_bias)


if __name__ == "__main__":
    if not __debug__:
        raise RuntimeError("Run with verification assertions enabled")
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("fits", type=Path)
    args = cli.parse_args()
    print(json.dumps(audit(args.fits), indent=2))
