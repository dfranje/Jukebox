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
sleep 40

shot() {
  adb exec-out screencap -p > "$OUT/$1.png"
  echo "snimljeno: $1"
}
tap() { adb shell input tap "$1" "$2"; }

shot 01-pocetna

# bočni izbornik (x=146): Žanrovi, Izvođači, Albumi, Playliste, Top hitovi, Favoriti, Radio
tap 146 300; sleep 4; shot 02-zanrovi
tap 406 526; sleep 14; shot 02b-zanr-domace
tap 146 378; sleep 14; shot 03-izvodjaci
adb shell input swipe 810 860 810 260 700; sleep 6; shot 03b-izvodjaci-dalje
adb shell input swipe 810 860 810 260 700; sleep 2; adb shell input swipe 810 860 810 260 700; sleep 6; shot 03c-izvodjaci-dalje
for i in 1 2 3 4 5 6; do adb shell input swipe 810 860 810 260 300; sleep 1; done; sleep 8; shot 03d-izvodjaci-kraj
tap 146 612; sleep 8; shot 04-top-hitovi
tap 1858 71; sleep 3; shot 05-postavke

# natrag na početnu i pusti prvi top hit
tap 146 222; sleep 6
tap 405 800; sleep 35; shot 06-svira
tap 300 1015; sleep 4; shot 08-sada-svira

# tražilica: upiši "adele" ekranskom tipkovnicom i traži
tap 999 71; sleep 3
for xy in "289 850" "533 850" "533 762" "1264 850" "533 762"; do tap $xy; sleep 0.4; done
sleep 1; shot 09-tipkovnica
tap 1534 1024; sleep 10; shot 10-rezultati
# prva pjesma iz rezultata: izbornik ⋮ -> "Pusti odmah"
tap 1507 720; sleep 3; shot 10b-izbornik
tap 754 536; sleep 25; shot 10c-svira-iz-pretrage

# radio: Hrvatska -> prva stanica
tap 146 768; sleep 4; shot 11-radio
tap 380 363; sleep 10; shot 12-radio-hrvatska
tap 405 336; sleep 15; shot 13-radio-svira

# provjera playera videom za koji se zna da dopušta ugradnju ("Me at the zoo")
adb shell am start -n $PKG/.MainActivity --es debug_play jNQXAC9IVRw; sleep 20; shot 14-test-video

adb logcat -d -v time > "$OUT/logcat.txt" || true
adb logcat -d -v time -s JukeboxYT:V > "$OUT/player.txt" || true
adb logcat -d -v time '*:E' | grep -iE "jukebox|AndroidRuntime|FATAL" > "$OUT/greske.txt" || true
exit 0
