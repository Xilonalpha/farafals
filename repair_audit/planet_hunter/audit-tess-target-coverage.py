#!/usr/bin/env python3
"""Read-only, paginated SPOC CAOM / bundled target metadata reconciliation (no detection)."""
import argparse
from collections import defaultdict
import concurrent.futures
import gzip
import hashlib
import json
from pathlib import Path
import re
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlencode
from urllib.request import HTTPRedirectHandler, Request, build_opener

ENDPOINT = "https://mast.stsci.edu/api/v0/invoke"
ROOT = Path(__file__).resolve().parents[2]
PATTERN = re.compile(r"tess\d{13}-s(?P<sector>\d{4})-(?P<tic>\d{16})-\d{4}-(?P<kind>s_lc|a_fast-lc)\.fits\Z")
URI = "mast:TESS/product/"
COLUMNS = "target_name,obs_id,obs_collection,provenance_name,sequence_number,dataURL,t_exptime"


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


def payload(tic, page, pagesize):
    return {"format": "json", "page": page, "pagesize": pagesize,
            "params": {"columns": COLUMNS, "filters": [
                {"paramName": k, "values": [v]}
                for k, v in (("obs_collection", "TESS"), ("provenance_name", "SPOC"), ("target_name", str(tic)))]},
            "service": "Mast.Caom.Filtered"}


def fetch(tic, page, pagesize):
    body = urlencode({"request": json.dumps(payload(tic, page, pagesize), separators=(",", ":"))}).encode()
    q = Request(ENDPOINT, data=body, headers={"Accept": "application/json", "User-Agent": "SINTESYS-scope-audit"})
    for attempt in range(3):
        try:
            with build_opener(NoRedirect()).open(q, timeout=30) as r:
                raw = r.read(8 * 1024 * 1024 + 1)
            if len(raw) > 8 * 1024 * 1024:
                raise ValueError("Enlarge neither scope nor claims: provider page exceeded parser budget")
            return raw
        except HTTPError as e:
            if attempt == 2 or e.code not in {408, 500, 502, 503, 504}:
                raise
        except (URLError, TimeoutError):
            if attempt == 2:
                raise
        time.sleep(2**attempt)


def identify(name):
    p = PATTERN.fullmatch(name)
    if not p:
        return None
    return (int(p["tic"]), int(p["sector"]), 120 if p["kind"] == "s_lc" else 20)


def census(tic, pagesize, read):
    page = 1
    total = page_count = None
    pages = []
    rows = []
    observations = set()
    products = set()
    excluded = 0
    while page_count is None or page <= page_count:
        raw = read(tic, page, pagesize)
        doc = json.loads(raw)
        p = doc["paging"]
        data = doc["data"]
        declared_total = p["rowsFiltered"]
        if doc["status"] != "COMPLETE" or p["page"] != page or p["pageSize"] != pagesize or p["rows"] != len(data):
            raise ValueError("MAST page incomplete or unexpected metadata")
        if type(declared_total) is not int or declared_total < 0:
            raise ValueError("MAST total unavailable")
        declared_pages = (declared_total + pagesize - 1) // pagesize
        if p["pagesFiltered"] != declared_pages and not (declared_total == 0 and p["pagesFiltered"] == 1):
            raise ValueError("MAST page count inconsistent")
        if len(data) != min(pagesize, max(0, declared_total - (page - 1) * pagesize)):
            raise ValueError("MAST page was truncated")
        if total is None:
            total, page_count = declared_total, declared_pages
        if (total, page_count) != (declared_total, declared_pages):
            raise ValueError("MAST listing changed during inventory")
        for r in data:
            if (r["obs_collection"], r["provenance_name"], str(r["target_name"])) != ("TESS", "SPOC", str(tic)):
                raise ValueError("MAST row outside declared target and collection")
            key = (r["obs_id"], r["dataURL"])
            if key in observations:
                raise ValueError("MAST returned a repeated observation/product at page boundary")
            observations.add(key)
            source = r["dataURL"]
            filename = source.removeprefix(URI) if isinstance(source, str) and source.startswith(URI) else ""
            fields = identify(filename)
            if fields is None:
                excluded += 1
            else:
                if fields != (tic, int(r["sequence_number"]), int(r["t_exptime"])):
                    raise ValueError("Metadata and FITS name disagree")
                products.add(filename)
            rows.append(r)
        pages.append({"page": page, "sha256": hashlib.sha256(raw).hexdigest(),
                      "bytes": len(raw), "rowCount": len(data)})
        page += 1
    if len(rows) != total:
        raise ValueError("MAST result count mismatch")
    return {"totalRows": total, "otherRows": excluded, "pages": pages,
            "products": sorted(products), "observations": rows}


def bundled(tics, path):
    groups = {tic: set() for tic in tics}
    files = [path / "tess-cadence/supplement.txt.gz"]
    files.extend(path / f"tess120/{shard:02d}.gz" for shard in sorted({tic % 100 for tic in tics}))
    for source in files:
        with gzip.open(source, "rt", encoding="ascii") as f:
            for line in f:
                name = line.strip()
                tic = name[24:40]
                if not tic.isdigit() or int(tic) not in groups:
                    continue
                verified = identify(name)
                if verified is None:
                    raise ValueError("Malformed bundled entry for requested target")
                groups[verified[0]].add(name)
    return groups


def reconcile(archive, local):
    official = set(archive["products"])
    good = defaultdict(set)
    for name in sorted(official | local):
        _, sector, cadence = identify(name)
        good[(sector, cadence)].add(name)
    revised, current, local_only = [], [], []
    for (sector, cadence), variants in sorted(good.items()):
        row = {"sector": sector, "cadenceSeconds": cadence, "variants": sorted(variants)}
        if len(variants) > 1:
            revised.append(row)
        elif next(iter(variants)) in official:
            current.append(row)
        else:
            local_only.append(row)
    return {"officialOnly": sorted(official - local), "bundledOnly": sorted(local - official),
            "officialUnambiguous": current, "differentRevisionsNotSelected": revised,
            "bundledUnconfirmed": local_only,
            "scope": "Metadata only; ordinary versus special campaigns, FITS integrity, quality, and actual temporal independence still require validation."}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("tic", nargs="+", type=int)
    parser.add_argument("--page-size", type=int, default=25)
    parser.add_argument("--cache", required=True, type=Path,
                        help="raw reproducibility evidence output folder; never used automatically as fresh")
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    tics = sorted(set(args.tic))
    if any(not 1 <= tic <= 9_999_999_999_999_999 for tic in tics) or not 1 <= args.page_size <= 500:
        parser.error("TIC or page size outside query schema")
    args.cache.mkdir(parents=True, exist_ok=True)
    local = bundled(tics, ROOT / "app/src/main/resources")

    def read(tic, page, size):
        f = args.cache / f"{tic}-size{size}-page{page}.json"
        if args.offline:
            return f.read_bytes()
        raw = fetch(tic, page, size)
        tmp = f.with_suffix(".part")
        tmp.write_bytes(raw)
        tmp.replace(f)
        return raw

    def audit(tic):
        result = census(tic, args.page_size, read)
        return {"tic": tic, "archive": result, "comparisons": reconcile(result, local[tic])}

    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as worker:
        results = list(worker.map(audit, tics))
    print(json.dumps({"endpoint": ENDPOINT, "pageSize": args.page_size, "targets": results,
                      "mode": "PINNED_OFFLINE_BYTES" if args.offline else "LIVE_HTTPS"}, indent=2))


if __name__ == "__main__":
    main()
