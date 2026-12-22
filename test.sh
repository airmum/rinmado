#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "$0")"
: "${JAVA_HOME:?Set JAVA_HOME to the JDK directory}"
: "${STUDIO_ROOT:?Set STUDIO_ROOT to the Android Studio install directory (Contents on macOS)}"
libs="$STUDIO_ROOT/plugins/design-tools/lib"
data="$STUDIO_ROOT/plugins/design-tools/resources/layoutlib/data/icu"
classpath="$libs/*:$STUDIO_ROOT/plugins/android/lib/*:$STUDIO_ROOT/lib/*"
test -f "$libs/layoutlib.jar"
mkdir -p build
stage=$(mktemp -d "$PWD/build/.test.XXXXXXXX")
trap 'rm -rf -- "$stage"' EXIT
"$JAVA_HOME/bin/javac" --release 17 -encoding UTF-8 -cp "$classpath" -d "$stage" \
    src/app/rinmado/palette/{BoardGrid,PreviewPolicy,ReadingDictionary,AppReadings,Match,Calculation,AppLayout,Habits,MeetingLinks,WebRequest,WidgetLayout,SearchSession,KeyInput,InputSurface}.java tests/HomeTest.java tests/NoticeBodyReviewTest.java tests/SearchTest.java tests/InteractionTest.java tests/KeyInputTest.java tests/AppReadingsTest.java tests/DictionaryTest.java tests/RankingSnapshot.java
"$JAVA_HOME/bin/java" -Dandroid.icu.impl.ICUBinary.dataPath="$data" -cp "$stage:$classpath" app.rinmado.palette.SearchTest
"$JAVA_HOME/bin/java" -Dandroid.icu.impl.ICUBinary.dataPath="$data" -cp "$stage:$classpath" app.rinmado.palette.AppReadingsTest
"$JAVA_HOME/bin/java" -Dandroid.icu.impl.ICUBinary.dataPath="$data" -cp "$stage:$classpath" app.rinmado.palette.DictionaryTest
"$JAVA_HOME/bin/java" -cp "$stage:$classpath" app.rinmado.palette.InteractionTest
"$JAVA_HOME/bin/java" -cp "$stage:$classpath" app.rinmado.palette.KeyInputTest
"$JAVA_HOME/bin/java" -Dfile.encoding=UTF-8 -Dandroid.icu.impl.ICUBinary.dataPath="$data" -cp "$stage:$classpath" app.rinmado.palette.RankingSnapshot > "$stage/top5.txt"
diff -u tests/top5-062.txt "$stage/top5.txt"
echo "90 top-five orders match 0.6.2."
# Only the "si" queries gain entry 6 (仕事 = shigoto / sigoto). Preserve the old snapshot unchanged.
sed 's/ si \[11, 9, 15\]$/ si [11, 9, 6, 15]/' tests/top5-062.txt > "$stage/expected-readings.txt"
"$JAVA_HOME/bin/java" -Dfile.encoding=UTF-8 -Dandroid.icu.impl.ICUBinary.dataPath="$data" -cp "$stage:$classpath" app.rinmado.palette.RankingSnapshot readings > "$stage/readings.txt"
diff -u "$stage/expected-readings.txt" "$stage/readings.txt"
echo "90 app-label orders verified, including the three expected additions for 仕事."
"$JAVA_HOME/bin/java" -cp "$stage:$classpath" app.rinmado.palette.HomeTest
"$JAVA_HOME/bin/java" -cp "$stage:$classpath" app.rinmado.palette.NoticeBodyReviewTest
"$JAVA_HOME/bin/javac" --release 17 -encoding UTF-8 -d "$stage" tests/DesignTest.java
"$JAVA_HOME/bin/java" -cp "$stage" app.rinmado.palette.DesignTest
