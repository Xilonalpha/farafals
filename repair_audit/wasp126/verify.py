"""Independent check of the two pinned SPOC files. Run from repository root."""
import hashlib
from pathlib import Path
import numpy as np
from astropy.io import fits

for product, expected in (
    ("tp", "f19c373a45aad53729cc309aa9c7cce1133e10debe7bc73984abde590ee45d95"),
    ("lc", "5d1c954ee885a9dd2366fd88aeb1ded8d51a50b3a5dc56e7f000def3572fcd79"),
):
    path = Path(product + ".fits")
    assert hashlib.sha256(path.read_bytes()).hexdigest() == expected
    with fits.open(path) as hdus:
        hdus.verify("exception")
        end = 0
        for hdu in hdus:
            info = hdu.fileinfo()
            assert info["hdrLoc"] == end
            end = info["datLoc"] + info["datSpan"]
            print(product, hdu.name, end, hdu.header.get("CHECKSUM"))
            if "CHECKSUM" in hdu.header:
                words = np.memmap(path, dtype=">u4", mode="r", offset=info["hdrLoc"],
                                  shape=((end-info["hdrLoc"])//4,))
                assert int(words.sum(dtype=np.uint64)) % 0xffffffff == 0
            else:
                assert hdu.name == "TARGET COSMIC RAY" and not info["datSpan"]
        assert end == path.stat().st_size
        assert hdus[0].header["TICID"] == 25155310 and hdus[0].header["SECTOR"] == 98
        table = hdus[1]
        assert abs(table.header["TIMEDEL"]*86400-120) < 1e-6
        data = table.data
        ok = (data["QUALITY"] == 0) & np.isfinite(data["TIME"])
        assert len(data) == 41332 and ok.sum() == 25341
        assert (np.diff(data["TIME"][ok]) > 0).all()
        if product == "tp":
            assert data["FLUX"].shape == (41332,11,11)
            assert np.isfinite(data["FLUX"][ok]).all()
            time = data["TIME"][ok].copy()
            ids = data["CADENCENO"][ok].copy()
        else:
            assert np.array_equal(ids, data["CADENCENO"][ok])
            assert np.allclose(time, data["TIME"][ok], atol=1e-8, rtol=0)
            assert np.isfinite(data["PDCSAP_FLUX"][ok]).all()
