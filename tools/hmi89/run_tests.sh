#!/bin/sh
# Build the aa-wide H89 package and run every offline test against it.
#
# Usage: tools/hmi89/run_tests.sh HMI_JAR HMIPROBE_OUT NAVPROBE_OUT WORK_DIR [OLD_PACKAGE_DIR]
#
#   HMI_JAR         MIBHMI-STD-H42.325.89-bin.jar copied from your own unit (never committed)
#   HMIPROBE_OUT    HMIPROBE/out of the read-only probe
#   NAVPROBE_OUT    NAVPROBE/out of the read-only probe
#   WORK_DIR        scratch folder (deleted first); the USB content ends up in WORK_DIR/pkg
#   OLD_PACKAGE_DIR optional: USB content of the build installed on the car, for test_upgrade.py
set -eu
here=$(cd "$(dirname "$0")" && pwd)
repo=$(cd "$here/../.." && pwd)
jar=$1 hp=$2 nav=$3 work=$4
old=${5:-}
case "$work" in /*) ;; *) work=$(pwd)/$work ;; esac
rm -rf "$work"
mkdir -p "$work"
status=0
step() { echo; echo "=== $*"; }
fail() { echo "*** FAILED: $*"; status=1; }

step build
python3 "$here/build.py" "$repo/releases/1.0-beta1/HMIPlus-1.0-Beta1-H42.325.153.zip" "$work/pkg" \
    --aa-wide --hmi-jar "$jar"
pkg=$work/pkg/HMI+
sh -n "$pkg/system/hmi/runHMI.modules.sh" || fail "launcher syntax"

step "installer: fresh install, rollback (test_install.py)"
python3 "$here/test_install.py" "$work/pkg" "$hp" "$nav" "$work/install" || fail test_install
if [ -n "$old" ]; then
    step "installer: update from $old (test_upgrade.py)"
    python3 "$here/test_upgrade.py" "$old" "$work/pkg" "$hp" "$nav" "$work/upgrade" || fail test_upgrade
fi

step "JVM tests"
tile=$pkg/system/hmi/modules/tile-runtime.jar
module=$pkg/system/hmi/modules/aa-wide.jar
i18n=$pkg/system/hmi/modules/hmi-i18n.jar
classes=$work/test-classes
mkdir -p "$classes"
t=$here/aa-wide/test
javac -nowarn -d "$classes" -cp "$jar:$tile:$i18n" \
    "$t/BackendPatchTest.java" "$t/ExtraRowsTest.java" "$t/MenuPatchTest.java" \
    "$t/ProfileRestoreTest.java" "$t/StartupProfileTest.java" || fail "compile JVM tests"
run() {
    name=$1
    shift
    echo "--- $name"
    java -Xverify:all "$@" -cp "$classes:$tile:$i18n:$jar" "$name" || fail "$name"
}
run BackendPatchTest
run ExtraRowsTest -Dmoi3.aawide.shiftFile="$work/aa-position.properties" \
    -Dmoi3.aawide.enabledFile="$work/aa-fullscreen.properties" \
    -Dmoi3.aawide.compactFile="$work/aa-compact.properties" -Dmoi3.aawide.sideFile="$work/aa-side.properties" \
    -Dmoi3.startupProfileFile="$work/startup-profile.properties"
run MenuPatchTest
run ProfileRestoreTest
run StartupProfileTest -Dmoi3.startupProfileFile="$work/startup-profile-test.properties"

aaclasses=$work/aawide-test-classes
mkdir -p "$aaclasses"
if javac -nowarn -d "$aaclasses" -cp "$t/generated:$module:$tile:$i18n:$jar" \
        "$t/generated/de/vw/mib/appui/smartphoneintegration/internal/view/Am__0.java" "$t/AaWideTest.java" \
        "$t/moi3/aawide/ProfileProbeTest.java"; then
    echo "--- AaWideTest"
    rm -f "$work/aawide-test-compact.properties" "$work/aawide-test-side.properties"
    java -Xverify:all -Dmoi3.aawide.log="$work/aa-wide-test.log" -Dmoi3.aawide.compactFile="$work/aawide-test-compact.properties" \
        -Dmoi3.aawide.sideFile="$work/aawide-test-side.properties" -cp "$aaclasses:$module:$tile:$i18n:$jar" AaWideTest || fail AaWideTest
    echo "--- ProfileProbeTest"
    java -Xverify:all -Dmoi3.aawide.log="$work/profile-probe-test.log" -cp "$aaclasses:$module:$tile:$i18n:$jar" moi3.aawide.ProfileProbeTest \
        || fail ProfileProbeTest
else
    fail "compile AaWideTest/ProfileProbeTest"
fi

echo
if [ "$status" = 0 ]; then echo "ALL TESTS PASSED; USB content: $work/pkg"; else echo "SOME TESTS FAILED"; fi
exit "$status"
