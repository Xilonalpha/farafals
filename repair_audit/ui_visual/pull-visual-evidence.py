#!/usr/bin/env python3
"""Incremental verified evidence transfer from a debuggable emulator app.
No device files are deleted. Only changed files are copied; the device's complete
SHA-256 inventory is revalidated at every checkpoint before success is recorded.
"""
import argparse
import hashlib
from pathlib import Path, PurePosixPath
import re
import shlex
import subprocess
import tempfile
import time

APP = 'com.syntesys.debug'
ENTRY = re.compile(r'^([0-9a-fA-F]{64})\s+[ *]?(\./[A-Za-z0-9_][A-Za-z0-9_.\-/]*)$')
LOC = re.compile(r'^files/visual-audit/(before|after)$')


def adb(command: str) -> bytes:
    last = None
    for attempt in range(1, 4):
        try:
            return subprocess.run(['adb', 'exec-out', f'run-as {APP} ' + command],
                                  capture_output=True, check=True, timeout=30).stdout
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as err:
            last = err
            print(f'ADB transfer attempt {attempt} failed: {err}', flush=True)
            if attempt < 3:
                time.sleep(attempt)
    raise RuntimeError('device evidence unavailable') from last


def inventory(data: bytes) -> dict[str, str]:
    result = {}
    for line in data.decode('ascii', errors='strict').splitlines():
        m = ENTRY.fullmatch(line)
        if m is None:
            raise ValueError(f'Unexpected device manifest line: {line!r}')
        digest, raw = m.groups()
        p = PurePosixPath(raw[2:])
        if p.is_absolute() or '..' in p.parts or '.' in p.parts:
            raise ValueError(f'Invalid evidence path: {raw!r}')
        name = p.as_posix()
        if name in result:
            raise ValueError(f'Duplicate evidence path: {name}')
        result[name] = digest.lower()
    if not result:
        raise ValueError('Empty device evidence inventory')
    if 'capture-geometry.tsv' not in result:
        raise ValueError('Missing capture geometry receipt')
    return result


def sha(path: Path) -> str:
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def sync(loc: str, dest: Path, receipt: Path, fetch=adb) -> int:
    if not LOC.fullmatch(loc):
        raise ValueError('Unexpected device evidence directory')
    dest.mkdir(parents=True, exist_ok=True)
    # Quote the complete remote script as one argument; Android paths are fixed.
    raw = fetch('sh -c ' + shlex.quote(f'cd {loc} && find . -type f -exec sha256sum {{}} +'))
    wanted = inventory(raw)
    changed = 0
    for name, digest in sorted(wanted.items()):
        target = dest / name
        if not target.resolve().is_relative_to(dest.resolve()):
            raise ValueError('Evidence destination escapes the phase directory')
        if target.is_file() and sha(target) == digest:
            continue
        target.parent.mkdir(parents=True, exist_ok=True)
        # Never publish a partial or wrong-hash transfer as evidence.
        for attempt in range(1, 4):
            content = fetch('cat ' + shlex.quote(loc + '/' + name))
            if hashlib.sha256(content).hexdigest() == digest:
                break
            print(f'Hash mismatch for {name}, attempt {attempt}', flush=True)
        else:
            raise ValueError(f'Device evidence changed or transfer corrupted: {name}')
        with tempfile.NamedTemporaryFile(dir=target.parent, delete=False) as f:
            temp = Path(f.name)
            f.write(content)
        temp.replace(target)
        changed += 1
    if any(not (dest / name).is_file() or sha(dest / name) != wanted[name] for name in wanted):
        raise ValueError('Incomplete host evidence inventory')
    receipt.write_text(''.join(f'{h}  {n}\n' for n, h in sorted(wanted.items())))
    print(f'Verified all {len(wanted)} device files; copied {changed} changed files', flush=True)
    return changed


if __name__ == '__main__':
    ap = argparse.ArgumentParser()
    ap.add_argument('loc')
    ap.add_argument('dest', type=Path)
    ap.add_argument('receipt', type=Path)
    args = ap.parse_args()
    sync(args.loc, args.dest, args.receipt)
