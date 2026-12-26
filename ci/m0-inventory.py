"""Record repository-declared license metadata for resolved APK dependencies."""

import csv
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from urllib.error import HTTPError, URLError
from urllib.request import urlopen
from xml.etree import ElementTree

INVENTORY = Path("app/build/reports/m0/runtime-components.tsv")
ROOTS = ("https://dl.google.com/dl/android/maven2", "https://repo.maven.apache.org/maven2")


def component_license(coordinate):
    group, artifact, version = coordinate
    relative = f"{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}.pom"
    roots = ROOTS if group.startswith("androidx.") else ROOTS[::-1]
    for root in roots:
        url = f"{root}/{relative}"
        try:
            with urlopen(url, timeout=12) as response:
                pom = ElementTree.fromstring(response.read(2 * 1024 * 1024))
        except (HTTPError, URLError, OSError, ElementTree.ParseError):
            continue
        licenses = pom.findall("./{*}licenses/{*}license")
        names = "; ".join(node.findtext("{*}name", "").strip() for node in licenses)
        links = "; ".join(node.findtext("{*}url", "").strip() for node in licenses)
        return (*coordinate, names or "Review inherited or missing license", links, url)
    return (*coordinate, "POM unavailable", "", "")


with INVENTORY.open(encoding="utf-8", newline="") as source:
    components = {
        (row["group"], row["artifact"], row["version"])
        for row in csv.DictReader(source, delimiter="\t")
    }

out = INVENTORY.with_name("runtime-licenses.tsv")
with ThreadPoolExecutor(max_workers=8) as executor, out.open("w", encoding="utf-8", newline="") as target:
    writer = csv.writer(target, delimiter="\t")
    writer.writerow(("group", "artifact", "version", "declared_license", "license_url", "pom_url"))
    writer.writerows(executor.map(component_license, sorted(components)))
print(f"Recorded license metadata for {len(components)} runtime components in {out}")
