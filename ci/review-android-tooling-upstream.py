"""Record Android tooling's published provider versions without resolving or running previews."""
import hashlib
import json
import re
from pathlib import Path
from urllib.request import urlopen
from xml.etree import ElementTree

REPO = "https://dl.google.com/dl/android/maven2"
names = {"m": "http://maven.apache.org/POM/4.0.0"}

def fetch(path):
    url = f"{REPO}/{path}"
    with urlopen(url, timeout=30) as response:
        data = response.read()
    return url, data

def pom(group, artifact, version):
    location = group.replace(".", "/")
    url, data = fetch(f"{location}/{artifact}/{version}/{artifact}-{version}.pom")
    root = ElementTree.fromstring(data)
    edges = []
    for dependency in root.findall("m:dependencies/m:dependency", names):
        g, a, v = (dependency.findtext("m:" + key, namespaces=names)
                   for key in ("groupId", "artifactId", "version"))
        if g == "org.bouncycastle" or (g or "").startswith("com.android.tools"):
            edges.append([g, a, v])
    return {"component": f"{group}:{artifact}:{version}", "url": url,
            "sha256": hashlib.sha256(data).hexdigest(), "dependency_edges": edges}

meta_url, data = fetch("com/android/tools/sdk-common/maven-metadata.xml")
versions = [node.text for node in ElementTree.fromstring(data).findall("./versioning/versions/version")]
stable = [v for v in versions if re.fullmatch(r"\d+\.\d+\.\d+", v)]
stable.sort(key=lambda v: tuple(map(int, v.split("."))))
latest = stable[-1]
samples = list(dict.fromkeys(["31.13.2", *stable[-5:], versions[-1]]))
report = {"metadata": meta_url, "metadata_sha256": hashlib.sha256(data).hexdigest(),
          "latest_stable_sdk_common": latest,
          "sdk_common": [pom("com.android.tools", "sdk-common", v) for v in samples],
          "baseline_lint": [pom("com.android.tools.lint", artifact, "31.13.2")
                            for artifact in ("lint-gradle", "lint", "lint-checks", "lint-api")]}
text = json.dumps(report, indent=2) + "\n"
Path("evidence/android-tooling-upstream.json").write_text(text, encoding="utf-8")
print(text, end="")
