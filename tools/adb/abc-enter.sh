#!/system/bin/sh
# Physical-key sequence. For a disposable AVD with ABC as the normal launch preference.
# Run via adb -s ... shell sh /data/local/tmp/abc-enter.sh 100 after checking Clock is the only "clo" hit.
[ "$(getprop ro.kernel.qemu)" = 1 ] || exit 2
i=0
while [ "$i" -lt "${1:-1}" ]; do
    i=$((i + 1))
    am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n app.rinmado.palette/.PaletteActivity >/dev/null || exit 3
    sleep .25
    dumpsys window displays | grep -E 'mCurrentFocus=.*app.rinmado.palette/.*PaletteActivity|type=ime .*visible=true' >/data/local/tmp/rin080-focus.txt
    grep -q mCurrentFocus /data/local/tmp/rin080-focus.txt || { echo "NO FOCUS $i"; exit 4; }
    if grep -q type=ime /data/local/tmp/rin080-focus.txt; then echo "EXTRA IME $i"; exit 5; fi
    input keyevent KEYCODE_C KEYCODE_L KEYCODE_O KEYCODE_ENTER
    sleep .4
    top=$(dumpsys activity activities | grep topResumedActivity | head -1)
    echo "$i $top"
    echo "$top" | grep -q 'com.android.deskclock/' || exit 6
done
