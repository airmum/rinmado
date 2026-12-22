"""Build an isolated variant. No migration, permission grants or device operations."""
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

root = Path(__file__).resolve().parent
output = root / "build" / "preview"
output.mkdir(parents=True, exist_ok=True)
args = sys.argv[1:]
if args:
    if len(args) != 2 or args[0] != "--sign":
        raise SystemExit("python3 preview.py [--sign /absolute/path/to/test-key]")
    key = Path(args[1]).resolve()
    if key == root or root in key.parents:
        raise SystemExit("Test key must be stored outside the project")
    args[1] = str(key)
with tempfile.TemporaryDirectory(dir=output) as work:
    tmp = Path(work)
    for folder in ("assets", "src", "res"):
        shutil.copytree(root / folder, tmp / folder)
    for name in ("build.sh", "AndroidManifest.xml"):
        shutil.copy2(root / name, tmp / name)
    for f in list(tmp.rglob("*.java")) + list(tmp.rglob("*.xml")):
        text = f.read_text().replace("app.rinmado.palette", "app.rinmado.designb")
        if f.suffix == ".xml":
            text = text.replace('android:label="Rinmado', 'android:label="Rinmado B検証').replace('>Rinmado ', '>Rinmado B検証 ')
        f.write_text(text)
    subprocess.run(["bash", "build.sh", *args], cwd=tmp, check=True)
    for apk in (tmp/"build").glob("*.apk"):
        shutil.copy2(apk, output / apk.name)
