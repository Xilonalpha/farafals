#!/usr/bin/env python3
"""Read-only inventory of officially listed TESS SPOC light-curve scripts."""
import datetime as dt
import hashlib
from html.parser import HTMLParser
import json
import re
from urllib.parse import urljoin, urlsplit
from urllib.request import urlopen

SOURCE = "https://archive.stsci.edu/tess/bulk_downloads/bulk_downloads_ffi-tp-lc-dv.html"
LC_PATH = re.compile(r"/missions/tess/download_scripts/sector/tesscurl_sector_([1-9][0-9]*)_(lc|fast-lc)\.sh")
MAX_INDEX_PAGE_BYTES = 16 * 1024 * 1024  # reject incomplete page, never a partial census


class SectorLinks(HTMLParser):
    def __init__(self):
        super().__init__()
        self.links = {}

    def handle_starttag(self, tag, attrs):
        if tag != "a":
            return
        href = dict(attrs).get("href")
        if not href:
            return
        url = urlsplit(urljoin(SOURCE, href))
        if (url.scheme, url.netloc, url.query, url.fragment) != ("https", "archive.stsci.edu", "", ""):
            return
        match = LC_PATH.fullmatch(url.path)
        if match:
            self.links[int(match[1]), 20 if match[2] == "fast-lc" else 120] = url.geturl()


def inventory(raw):
    parser = SectorLinks()
    parser.feed(raw.decode("utf-8"))
    parser.close()
    sectors = sorted(n for n, cadence in parser.links if cadence == 120)
    if not sectors:
        raise ValueError("No matching official LC script links; check the STScI page schema")
    return {
        "source": SOURCE,
        "sha256": hashlib.sha256(raw).hexdigest(),
        "bytes": len(raw),
        "snapshotScope": "official LIGHT CURVE script links, not FITS availability or target coverage",
        "sectorCount": len(sectors),
        "greatestListedSector": sectors[-1],
        "notInBundled1Through100": [s for s in sectors if s > 100],
        "products": [{"sector": n, "script": parser.links[n, 120]} for n in sectors],
        "cadenceProducts": [{"sector": n, "cadenceSeconds": cadence, "script": url}
                            for (n, cadence), url in sorted(parser.links.items())],
    }


def main():
    with urlopen(SOURCE, timeout=30) as response:
        if response.geturl() != SOURCE:
            raise ValueError("Unexpected archive index authority or path")
        raw = response.read(MAX_INDEX_PAGE_BYTES + 1)
        if len(raw) > MAX_INDEX_PAGE_BYTES:
            raise ValueError("Archive index exceeds bounded parser input")
    report = inventory(raw)
    report["utc"] = dt.datetime.now(dt.timezone.utc).isoformat()
    print(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()
