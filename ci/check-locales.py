"""Require complete translated UI strings and matching positional arguments."""
from pathlib import Path
import re
from xml.etree import ElementTree

root = Path("core-i18n/src/main/res")


def strings(folder):
    return {
        node.attrib["name"]: sorted(re.findall(r"%\d+\$[ds]", node.text))
        for file in folder.glob("*.xml")
        for node in ElementTree.parse(file).findall("string")
        if node.get("translatable") != "false" and node.text and node.text.strip()
    }


base = strings(root / "values")
for locale in ("ar", "es", "fr", "ht", "b+pt+BR", "b+zh+Hans"):
    translated = strings(root / f"values-{locale}")
    errors = [key for key, args in base.items() if translated.get(key) != args]
    if errors:
        raise SystemExit(f"{locale} missing or mismatched strings: {errors}")
    print(locale, len(base), "strings verified")
