"""Fetch the original OGLE-IV benchmark via either official representation."""
import argparse
from datetime import datetime, timezone
import gzip
import hashlib
import io
import json
from pathlib import Path, PurePosixPath
import tarfile
import time
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, Request, build_opener

ORIGIN = "https://www.astrouw.edu.pl/ogle/ogle4/ews/2015/"
DIRECT = ORIGIN + "blg-0001/phot.dat"
ARCHIVE = ORIGIN + "blg-0001.tar.gz"
DIRECT_MIRRORS = (
    "https://ogle.astrouw.edu.pl/ogle/ogle4/ews/2015/blg-0001/phot.dat",
    "https://astrouw.edu.pl/ogle/ogle4/ews/2015/blg-0001/phot.dat",
)
EVENT = "https://ogle.astrouw.edu.pl/ogle4/ews/2015/blg-0001.html"
SHA = "f9c6e1ca91e0f16b2e00240d01410916f93f8b13e549dad4a111a6c3b5ee9186"
FILE_LIMIT = 1024 * 1024
TAR_LIMIT = 2 * FILE_LIMIT
UNPACKED_LIMIT = 32 * FILE_LIMIT


class OfficialOnly(HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        identity = urlsplit(newurl)
        if (identity.scheme != "https" or identity.hostname not in
                {"www.astrouw.edu.pl", "ogle.astrouw.edu.pl", "astrouw.edu.pl"}
                or identity.port not in {None, 443} or identity.username or identity.password):
            raise ValueError("unapproved OGLE redirect")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


def member(envelope):
    if not 1 <= len(envelope) <= TAR_LIMIT:
        raise ValueError("unexpected OGLE compressed archive size")
    # Cap expansion before tarfile handles any PAX/GNU metadata records.
    with gzip.GzipFile(fileobj=io.BytesIO(envelope)) as raw:
        expanded = raw.read(UNPACKED_LIMIT + 1)
    if len(expanded) > UNPACKED_LIMIT:
        raise ValueError("unexpected OGLE unpacked archive size")
    data = None
    unpacked = 0
    with tarfile.open(fileobj=io.BytesIO(expanded), mode="r|") as archive:
        for i, item in enumerate(archive):
            unpacked += item.size
            if i >= 128 or unpacked > UNPACKED_LIMIT:
                raise ValueError("unexpected OGLE tar structure")
            name = PurePosixPath(item.name)
            if name.name != "phot.dat":
                continue
            if (data is not None or not item.isfile() or not 1 <= item.size <= FILE_LIMIT
                    or name.is_absolute() or ".." in name.parts):
                raise ValueError("ambiguous or invalid OGLE photometry member")
            with archive.extractfile(item) as raw:
                data = raw.read(FILE_LIMIT + 1)
            if len(data) != item.size:
                raise ValueError("incomplete OGLE photometry member")
    if data is None:
        raise ValueError("missing OGLE photometry member")
    return data


def fetch(url, maximum):
    req = Request(url, headers={"User-Agent": "SINTESYS-reproducible-ogle/1"})
    with build_opener(OfficialOnly()).open(req, timeout=30) as response:
        payload = response.read(maximum + 1)
        if not 1 <= len(payload) <= maximum:
            raise ValueError("unexpected OGLE representation size")
        return payload


def obtain(loader=fetch, attempts=3):
    errors = []
    for attempt in range(attempts):
        for url in (DIRECT, *DIRECT_MIRRORS, ARCHIVE):
            maximum = TAR_LIMIT if url == ARCHIVE else FILE_LIMIT
            try:
                payload = loader(url, maximum)
                data = member(payload) if url == ARCHIVE else payload
                if not 1 <= len(data) <= FILE_LIMIT or hashlib.sha256(data).hexdigest() != SHA:
                    raise ValueError("OGLE photometry SHA-256 mismatch")
                return data, url
            except (OSError, EOFError, ValueError, tarfile.TarError) as error:
                errors.append(f"{url}: {error}")
        if attempt + 1 < attempts:
            time.sleep(2 ** attempt)
    raise RuntimeError("No exact OGLE photometry obtained: " + "; ".join(errors))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("photometry", type=Path)
    parser.add_argument("provenance", type=Path)
    options = parser.parse_args()
    data, url = obtain()
    options.photometry.write_bytes(data)
    provenance = {
        "event": "OGLE-2015-BLG-0001",
        "event_page": EVENT,
        "official_representation_url": url,
        "representation": "tar_gzip_member" if url == ARCHIVE else "direct_photometry",
        "photometry_sha256": SHA,
        "photometry_bytes": len(data),
        "retrieved_utc": datetime.now(timezone.utc).isoformat(),
    }
    options.provenance.write_text(json.dumps(provenance, indent=2) + "\n")
    print(json.dumps(provenance))


if __name__ == "__main__":
    main()
