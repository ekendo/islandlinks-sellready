"""Regenerate SellReady fallback currency labels from the pinned CLDR en.xml."""
import hashlib
import re
import sys
from pathlib import Path
from xml.etree import ElementTree

source = Path(sys.argv[1]).read_bytes()
# Match the pinned upstream Git blob before processing an input file.
git_blob = b"blob " + str(len(source)).encode() + b"\0" + source
if hashlib.sha1(git_blob, usedforsecurity=False).hexdigest() != "50319634140f54c1960559c48e3b5c9e7c1c5a74":
    raise SystemExit("Expected the pinned Unicode CLDR 48 common/main/en.xml")

root = ElementTree.fromstring(source)
names = {
    currency.attrib["type"]: currency.findtext("displayName")
    for currency in root.findall("./numbers/currencies/currency")
}
scales = Path("core-domain/src/test/resources/currency-scales-v1.txt").read_text().splitlines()
rows = []
for entry in scales:
    if not re.fullmatch(r"[A-Z]{3}\|[0-4]", entry):
        raise SystemExit("Invalid stored currency code or scale")
    code, _ = entry.split("|")
    name = names.get(code) or code
    if any(marker in name for marker in ('|', '\n', '"""', '$')):
        raise SystemExit(f"Unsafe currency label for {code}")
    rows.append(f"{entry}|{name}")

output = Path("core-domain/src/main/kotlin/com/yournerds/sellready/domain/PinnedCurrencyRows.kt")
output.write_text(
    'package com.yournerds.sellready.domain\n\n'
    '// English labels from Unicode CLDR 48. Codes and decimal places are persisted-data compatibility keys.\n'
    '// XAD uses its code as a fallback. See docs/currency-data.md.\n'
    'internal val pinnedCurrencyRows = """\n' + "\n".join(rows) + '\n"""\n',
    encoding="utf-8",
)
print(f"Generated {len(rows)} labels")
