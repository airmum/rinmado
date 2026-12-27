#!/usr/bin/env bash
# Run from any directory. Never regenerate the committed images during verification.
set -euo pipefail
cd -- "$(dirname -- "$0")/.."
bash tools/ui-lint.sh
./gradlew :app:lintStandardRelease
./gradlew -PsecurityLint :app:lintStandardRelease
./gradlew test :app:assembleTrialDebug :app:assembleStandardRelease
