"""Require equal unsigned packages, with diagnostics for ZIP-level differences."""

import sys
from pathlib import Path
from hashlib import sha256
from zipfile import ZipFile


def entries(path):
    with ZipFile(path) as archive:
        result = {}
        for entry in archive.infolist():
            if entry.is_dir():
                continue
            if entry.filename in result:
                raise ValueError(f"Duplicate APK entry in {path}: {entry.filename}")
            result[entry.filename] = sha256(archive.read(entry)).hexdigest()
        return result


first, second = (entries(path) for path in sys.argv[1:])
different = sorted(name for name in first.keys() | second.keys() if first.get(name) != second.get(name))
print(f"Compared {len(first)} unsigned APK payload entries")
for name in different:
    print(f"Different: {name}")
with ZipFile(sys.argv[1]) as a, ZipFile(sys.argv[2]) as b:
    print("Same ZIP entry order:", a.namelist() == b.namelist())
    for attr in ("date_time", "compress_type", "compress_size", "extra", "header_offset"):
        changes = [name for name in first.keys() & second.keys()
                   if getattr(a.getinfo(name), attr) != getattr(b.getinfo(name), attr)]
        print(attr, len(changes), sorted(changes)[:4])
    for source, archive in zip(sys.argv[1:], (a, b)):
        raw = Path(source).read_bytes()
        print("Archive", len(raw), "bytes, directory at", archive.start_dir,
              "APK signing block:", raw[archive.start_dir - 16:archive.start_dir] == b"APK Sig Block 42")
        print("SHA-256", sha256(raw).hexdigest())
if different or Path(sys.argv[1]).read_bytes() != Path(sys.argv[2]).read_bytes():
    sys.exit("Unsigned APKs differ")
print("PASS: byte-identical unsigned APKs")
