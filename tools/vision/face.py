"""Convert the pinned OpenCV frontal-face Haar cascade into simple stage records."""

from pathlib import Path
import struct
import xml.etree.ElementTree as ET
import hashlib
import urllib.request

SOURCE = "https://raw.githubusercontent.com/opencv/opencv/4.x/data/haarcascades/haarcascade_frontalface_default.xml"
HASH = "0f7d4527844eb514d4a4948e822da90fbb16a34a0bbbbc6adc6498747a5aafb0"
assets = Path("app/src/vision/assets")
path = Path("target/face.xml")
if not path.exists():
    urllib.request.urlretrieve(SOURCE, path)
data = path.read_bytes()
if hashlib.sha256(data).hexdigest() != HASH:
    raise ValueError("Haar XML revision changed")
(assets / "face-license.txt").write_text(
    SOURCE + "\n" + data.decode().split("<!--")[1].split("-->")[0]
)
cascade = ET.fromstring(data).find("cascade")
features = cascade.find("features")
with (assets / "face.bin").open("wb") as output:
    for stage in cascade.find("stages"):
        weak = stage.find("weakClassifiers")
        output.write(
            struct.pack("<Hf", len(weak), float(stage.findtext("stageThreshold")))
        )
        for tree in weak:
            left, right, index, t = tree.findtext("internalNodes").split()
            assert left == "0" and right == "-1"
            rects = features[int(index)].find("rects")
            output.write(
                struct.pack(
                    "<fffB",
                    float(t),
                    *map(float, tree.findtext("leafValues").split()),
                    len(rects),
                )
            )
            for rect in rects:
                output.write(
                    struct.pack("<BBBBb", *(int(float(v)) for v in rect.text.split()))
                )
