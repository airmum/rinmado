#!/usr/bin/env bash
# Run from any directory. Never regenerate the committed images during verification.
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
bash tools/ui-lint.sh
./gradlew :app:lintStandardRelease
./gradlew -PsecurityLint :app:lintStandardRelease
# Report screenshot mismatches without uploading the images or accepting new baselines.
if ! ./gradlew test :app:assembleTrialDebug :app:assembleStandardRelease; then
  python3 - <<'PYTHON'
from pathlib import Path
import json

for report in sorted(Path("app/build/test-results/roborazzi/results").glob("*.json")):
    result = json.loads(report.read_text())
    if result["type"] in ("changed", "added"):
        name = result["golden_file_path"].split("screenshots/")[-1]
        print("Screenshot:", name, result["type"], result.get("diff_percentage", ""))
PYTHON
  exit 1
fi
