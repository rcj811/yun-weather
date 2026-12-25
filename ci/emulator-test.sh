#!/bin/bash
# 在模擬器上安裝、開啟 App，並截圖各畫面
set -x
PKG=tw.rcj811.yuntianqi
APK=$(ls apk/*.apk | head -1)
mkdir -p shots
shot() { adb exec-out screencap -p > "shots/$1.png"; }
alive() { adb get-state >/dev/null 2>&1 || { echo "::error::模擬器不見了（模擬器本身當掉，不是 App 的問題）"; exit 1; }; }
start() { alive; adb shell am start -S -n $PKG/tw.rcj811.yunweather.MainActivity "$@"; }

adb install -r "$APK" || exit 1
for p in ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p; done
adb emu geo fix 121.5637 25.0375
adb logcat -c
adb shell settings put global hide_error_dialogs 1   # the emulator's own launcher sometimes hangs and its dialog covers the screenshots

start --es screen main
sleep 25
shot 01_main
adb shell settings put system font_scale 1.3
start --es screen main; sleep 9
for i in 2 3 4 5 6 7 8 9 10 11 12 13 14 15; do adb shell input swipe 540 1800 540 500 700; sleep 2; shot "$(printf '05_%02d_scroll' $i)"; done
sleep 6; shot 05_16_radar
# end of the page: tap 播放近 3 小時, look at the map, then open it full screen
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml shots/ui.xml >/dev/null 2>&1
XY=$(python3 -c "
import re
m=re.search(r'text=\"播放近 3 小時\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',open('shots/ui.xml',encoding='utf8').read())
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('262 512')")
echo "radar play button at $XY"
adb shell input swipe 540 800 540 1400 900; sleep 2
adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; adb pull /sdcard/ui.xml shots/ui.xml >/dev/null 2>&1
XY=$(python3 -c "
import re
m=re.search(r'text=\"播放近 3 小時\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]',open('shots/ui.xml',encoding='utf8').read())
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print('262 1100')")
adb shell input tap $XY
for k in 1 2 3 4 5 6 7 8; do sleep 1; shot 05_17_radar_play$k; done
adb shell input tap 540 700; sleep 3; shot 05_18_radar_full
adb shell input keyevent KEYCODE_BACK; sleep 1
for t in 1 2 3 4; do start --es screen main --ei tab $t; sleep 8; shot 06_tab${t}_a; adb shell input swipe 540 1800 540 500 700; sleep 2; shot 06_tab${t}_b; done
start --es screen main --ei day 1; sleep 8
for i in 1 2 3 4 5; do shot 07_day_$i; adb shell input swipe 540 1800 540 500 700; sleep 2; done
# switch by touch as a person would: tabs, next day, back
start --es screen main; sleep 9
SZ=$(adb shell wm size | grep -oE '[0-9]+x[0-9]+' | tail -1); W=${SZ%x*}; H=${SZ#*x}
adb shell input tap $((W*5/10)) $((H-160)); sleep 3; shot 08_touch_daily
adb shell input tap $((W/2)) 1300; sleep 3; shot 08_touch_day
adb shell input keyevent KEYCODE_BACK; sleep 2; shot 08_touch_back
adb shell input keyevent KEYCODE_BACK; sleep 2; shot 08_touch_home

adb shell settings put system font_scale 1.3      # many users read with large text
for s in THUNDER SNOW CLEAR_DAY PARTLY_DAY PARTLY_NIGHT CLEAR_NIGHT CLEAR_DUSK CLOUDY_DAY CLOUDY_NIGHT FOG RAIN_DAY RAIN_NIGHT TYPHOON; do
  start --es screen main --es scene $s
  sleep 11
  shot "10_${s}_a"
  sleep 0.5
  shot "10_${s}_b"
  if [ "$s" = THUNDER ]; then
    adb shell screenrecord --time-limit 12 --size 540x1200 /sdcard/thunder.mp4
    adb pull /sdcard/thunder.mp4 shots/thunder.mp4 || true
  fi
done
adb shell settings put system font_scale 1.0

start --es screen widgets
sleep 6
shot 20_widgets_a
adb shell input swipe 540 1900 540 600 500; sleep 2; shot 20_widgets_b
# ---- real widget host: every widget at many sizes, normal data / extreme data / extra-large font
adb shell appwidget grantbind --package $PKG --user 0 || true
widgetpass() {  # $1 = name, rest = extras
  local name=$1; shift
  start --es screen widgethost "$@"
  sleep 14
  for k in 1 2 3 4 5 6 7 8 9 10 11 12 13 14; do shot "40_${name}_$k"; adb shell input swipe 540 2000 540 500 600; sleep 3; done
  adb shell input keyevent KEYCODE_BACK; sleep 2
}
adb logcat -G 16M
adb shell settings put system time_12_24 24        # 13:14 style, the widest clock
adb shell cmd locale set-app-locales $PKG --user 0 --locales zh-TW
adb shell am start -a android.intent.action.SET_ALARM --ei android.intent.extra.alarm.HOUR 9 --ei android.intent.extra.alarm.MINUTES 45 --ez android.intent.extra.alarm.SKIP_UI true || true; sleep 5
widgetpass normal
widgetpass stress --ez stress true
widgetpass xl --ez stress true --ef wscale 1.45
widgetpass xlnormal --ef wscale 1.45
widgetpass smallfont --ez stress true --ef wscale 0.85
adb shell cmd locale set-app-locales $PKG --user 0 --locales en-US
widgetpass english --ez stress true
adb shell cmd locale set-app-locales $PKG --user 0 --locales zh-TW
start --es screen settings; sleep 9; shot 30_settings
adb shell settings put system font_scale 1.3; start --es screen settings; sleep 5; adb shell input swipe 540 1900 540 600 700; sleep 2; shot 31_settings_sliders; adb shell input swipe 540 1900 540 1100 700; sleep 2; shot 32_settings_sliders; adb shell settings put system font_scale 1.0
start --es screen cities; sleep 9; shot 31_cities

# 實際跑一次背景更新工作（含小工具更新）
adb shell cmd jobscheduler run -f $PKG 0 || true
sleep 5

adb logcat -d > shots/logcat_full.txt
grep -E "FATAL EXCEPTION|AndroidRuntime" -A 30 shots/logcat_full.txt > shots/crash.txt || true
if grep -q "FATAL EXCEPTION" shots/crash.txt; then echo "App crashed"; cat shots/crash.txt; exit 1; fi
grep WIDGETCHECK shots/logcat_full.txt > shots/widgetcheck.txt || true
cat shots/widgetcheck.txt
if grep -q "PROBLEM" shots/widgetcheck.txt || [ "$(grep -c 'DONE widgets=32 problems=0' shots/widgetcheck.txt)" -lt 6 ]; then
  echo "::error::小工具檢查沒過（字重疊、斷行、超出或被截斷）"; exit 1; fi
if adb shell pidof $PKG; then echo "App alive"; else echo "App not running"; fi
exit 0
