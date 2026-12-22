#!/usr/bin/env bash
set -euo pipefail
SDK_JAR=${SDK_JAR:-${ANDROID_HOME:?Set ANDROID_HOME or SDK_JAR}/platforms/android-36/android.jar}
DEPS=${DEPS:-$PWD/build/deps}
mkdir -p build "$DEPS"
python3 tools/deps.py "$DEPS"
out=$(mktemp -d "$PWD/build/test.XXXXXXXX")
cp="$DEPS/api.jar:$SDK_JAR"
javac --release 17 -cp "$cp" -d "$out" src/local/pma120/colorback/{Policy,Entry,Direction,HomeRoute,InApp,Reveal,Trace,ArrowHint,SystemArrow,LauncherBlur,FolderMotion,HomeDim}.java \
    tests/android/*/*.java tests/android/content/pm/*.java tests/com/android/server/wm/*.java tests/com/android/wm/shell/back/*.java \
    tests/com/android/launcher3/*.java \
    tests/com/android/launcher3/anim/iconsurfacemanager/{api,loader}/*.java \
    tests/com/android/launcher3/uioverrides/states/*.java \
    tests/com/android/launcher3/views/*.java \
    tests/com/oplus/graphics/*.java \
    tests/com/android/systemui/navigationbar/gestural/*.java tests/com/oplus/systemui/navigationbar/gesture/sidegesture/view/{,animcalculator/}*.java \
    tests/com/tencent/mm/{ui,pluginsdk/ui/chat}/*.java \
    tests/local/pma120/colorback/*.java
java -cp "$out:$cp" local.pma120.colorback.Check
java -cp "$out:$cp" local.pma120.colorback.GestureCheck
java -cp "$out:$cp" local.pma120.colorback.InAppCheck
java -cp "$out:$cp" local.pma120.colorback.TraceCheck
