#!/usr/bin/env bash
# Instalira APK u emulator, postavi ekran na 1920x1080 i snimi nekoliko ekrana.
# Koordinate su u pikselima ekrana 1920x1080 (dizajn 1672 px * 1.1483).
set -u
APK="$1"
OUT="$2"
mkdir -p "$OUT"
PKG=hr.thestala.jukebox

adb shell wm size 1920x1080
adb shell wm density 240
adb shell settings put system user_rotation 1 || true
sleep 3
adb install -r "$APK" || { echo "instalacija nije uspjela"; exit 1; }
adb logcat -c || true
adb shell am start -n $PKG/.MainActivity
sleep 35

shot() {
  adb exec-out screencap -p > "$OUT/$1.png"
  echo "snimljeno: $1"
}
tap() { adb shell input tap "$1" "$2"; }

shot 01-pocetna

# bočni izbornik (x=146): Žanrovi, Izvođači, Albumi, Playliste, Top hitovi, Favoriti, Radio
tap 146 300; sleep 4; shot 02-zanrovi
tap 146 378; sleep 10; shot 03-izvodjaci
tap 146 612; sleep 8; shot 04-top-hitovi
tap 146 768; sleep 8; shot 05-radio
tap 1858 71; sleep 3; shot 06-postavke

# natrag na početnu i pusti prvi top hit
tap 146 222; sleep 6
tap 405 800; sleep 30; shot 07-svira
tap 300 1015; sleep 6; shot 08-sada-svira

# tražilica s ekranskom tipkovnicom
tap 999 71; sleep 3; shot 09-trazilica

adb logcat -d -v time > "$OUT/logcat.txt" || true
adb logcat -d -v time '*:E' | grep -iE "jukebox|AndroidRuntime|chromium|FATAL" > "$OUT/greske.txt" || true
exit 0
