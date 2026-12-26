#!/system/bin/sh
# Run explicitly with adb -s emulator-... shell sh ... on a disposable AOSP API 35 emulator.
[ "$(getprop ro.kernel.qemu)" = 1 ] || exit 2
for i in $(seq 1 "$1"); do
    if [ "$2" != ready ]; then input keyevent HOME; sleep .35; fi
    echo "RUN $i"
    am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n app.rinmado.palette/.PaletteActivity | grep -E "LaunchState:|TotalTime:"
    if [ "$2" = ready ]; then
        sleep .25
        ready=no
        for p in $(seq 1 25); do
            dumpsys window displays | grep -E 'mCurrentFocus=.*app.rinmado.palette/|type=ime .*visible=true' >/data/local/tmp/rinmado-ready.txt
            if grep -q mCurrentFocus /data/local/tmp/rinmado-ready.txt && grep -q 'type=ime ' /data/local/tmp/rinmado-ready.txt; then ready=yes; break; fi
            sleep .15
        done
        echo "Ready $ready"
        if [ "$ready" != yes ]; then exit 4; fi
        sleep .25
    else
        sleep .6
    fi
    log -t RinTest "trial-$i"
    input keyevent KEYCODE_C KEYCODE_L KEYCODE_O KEYCODE_ENTER
    if [ "$2" = ready ]; then
        sleep .45
        top=$(dumpsys activity activities |grep topResumedActivity |head -1)
        echo "$top"
        if ! echo "$top" |grep -q "deskclock"; then uiautomator dump /data/local/tmp/rinmado-notready$i.xml; input keyevent HOME; sleep .4; fi
    else
        sleep .5
        dumpsys activity activities | grep topResumedActivity | head -1
    fi
    logcat -d -t 300 -v epoch | grep -E 'RinTest +:|ActivityTaskManager: START' | sed -n "/trial-$i$/,$ p" | tail -4
done
