"""Query OSV for exact locked and verification-only Maven coordinates."""
import csv
from concurrent.futures import ThreadPoolExecutor
import json
import sys
import urllib.request
from pathlib import Path

with open("docs/audit/dependencies.tsv", encoding="utf-8") as source:
    rows = list(csv.DictReader(source, delimiter="\t"))

findings = []
for start in range(0, len(rows), 100):
    chunk = rows[start:start + 100]
    queries = []
    for row in chunk:
        group, artifact, version = row["coordinate"].split(":")
        queries.append({"package": {"ecosystem": "Maven", "name": f"{group}:{artifact}"}, "version": version})
    request = urllib.request.Request(
        "https://api.osv.dev/v1/querybatch",
        data=json.dumps({"queries": queries}).encode(),
        headers={"Content-Type": "application/json"},
    )
    with urllib.request.urlopen(request, timeout=90) as response:
        results = json.load(response)["results"]
    if len(results) != len(chunk):
        raise RuntimeError("OSV did not return one result per coordinate")
    for row, result in zip(chunk, results):
        for advisory in result.get("vulns", []):
            findings.append({
                "coordinate": row["coordinate"], "scope": row["scope"], "id": advisory["id"],
                "modified": advisory.get("modified"),
            })

def detail(advisory_id):
    url = "https://api.osv.dev/v1/vulns/" + advisory_id
    with urllib.request.urlopen(url, timeout=45) as response:
        return json.load(response)

with ThreadPoolExecutor(max_workers=6) as pool:
    ids = sorted({finding["id"] for finding in findings})
    details = dict(zip(ids, pool.map(detail, ids)))

classpath_file = Path(sys.argv[2])
classpath_rows = list(csv.DictReader(classpath_file.open(encoding="utf-8"), delimiter="\t"))
for finding in findings:
    advisory = details[finding["id"]]
    finding["summary"] = advisory.get("summary")
    finding["severity"] = advisory.get("database_specific", {}).get("severity")
    finding["scores"] = advisory.get("severity", [])
    finding["fixed_versions"] = sorted({
        event["fixed"] for affected in advisory.get("affected", [])
        if affected["package"]["name"] == finding["coordinate"].rsplit(":", 1)[0]
        for version_range in affected.get("ranges", [])
        for event in version_range.get("events", []) if "fixed" in event
    })
    finding["resolved_classpaths"] = sorted({
        row["project"] + " " + row["configuration"] for row in classpath_rows
        if row["coordinate"] == finding["coordinate"]
    })

report = {"ecosystem": "Maven", "queries": len(rows), "findings": findings}
Path(sys.argv[1]).write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
print(json.dumps(report, indent=2))
if findings:
    sys.exit("Open advisory findings require triage")
