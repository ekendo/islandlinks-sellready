"""Generate adaptive Android vectors from the original SVG. No network or SDK needed."""
from pathlib import Path
import sys
from xml.etree import ElementTree as ET

root = Path("app/src/main/res")
paths = ET.parse("branding/sellready.svg").getroot().findall("{http://www.w3.org/2000/svg}path")
assert len(paths) == 3
android = "http://schemas.android.com/apk/res/android"


def output(path, text):
    target = root / path
    if "--check" in sys.argv:
        assert target.read_text() == text, path
    else:
        target.write_text(text)


for mono in (False, True):
    vector = f'''<vector xmlns:android="{android}" android:width="108dp" android:height="108dp"
    android:viewportWidth="108" android:viewportHeight="108">
    <group android:scaleX="0.112" android:scaleY="0.112" android:translateX="25.328" android:translateY="25.328">
'''
    if mono:
        shapes = [("#FFFFFF", " ".join(p.get("d") for p in paths))]
    else:
        shapes = [(p.get("fill"), p.get("d")) for p in paths]
    for color, data in shapes:
        vector += f'        <path android:fillColor="{color}" android:fillType="evenOdd" android:pathData="{data}" />\n'
    vector += '    </group>\n</vector>\n'
    output("drawable/tag_" + ("mono" if mono else "color") + ".xml", vector)
    icon = f'''<adaptive-icon xmlns:android="{android}">
    <background android:drawable="@color/icon_paper" />
    <foreground android:drawable="@drawable/tag_color" />
'''
    if mono:
        icon += '    <monochrome android:drawable="@drawable/tag_mono" />\n'
    output(f'mipmap-anydpi-v{33 if mono else 26}/ic_launcher.xml', icon + '</adaptive-icon>\n')
