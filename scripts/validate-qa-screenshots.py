import struct
from pathlib import Path

root = Path("qa-artifacts")
required = ["app-landscape.png", "app-portrait.png", "qa-ocr-review.png"] + [
    "qa-pro-" + name + ".png" for name in
    ["black", "white", "graphite", "topics", "compare", "lab", "home", "archive", "statistics", "question-bank", "native-entry"]
]
errors = []
for name in required:
    path = root / name
    if not path.exists():
        errors.append(f"Missing screenshot: {name}")
        continue
    data = path.read_bytes()
    if len(data) < 1000 or not data.startswith(b"\x89PNG\r\n\x1a\n") or data[-12:] != b"\x00\x00\x00\x00IEND\xaeB\x60\x82":
        errors.append(f"Invalid PNG: {name}")
        continue
    w, h = struct.unpack(">II", data[16:24])
    print(f"{name}: {w}x{h}, {len(data)} bytes")
    if min(w, h) < 600 or (name == "app-landscape.png" and w <= h) or (name == "app-portrait.png" and h <= w):
        errors.append(f"Incorrect display orientation/dimensions: {name} {w}x{h}")
if errors:
    raise SystemExit("\n".join(errors))
