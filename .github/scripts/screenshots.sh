#!/usr/bin/env bash
# Instalira APK u emulator, postavi ekran na 1920x1080 i snimi nekoliko ekrana.
# Koordinate su u pikselima ekrana 1920x1080 (dizajn 1672 px * 1.1483).
set -u
APK="$1"
OUT="$2"
TABLET="${3:-}"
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

# prvo pokretanje: pitanje "Jukebox kao početni zaslon?" -> snimi pa zatvori (Natrag)
shot 00-pitanje-pocetni-zaslon
adb shell input keyevent 4; sleep 2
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
# dodir na pjesmu otvara dijalog; "Dodaj u red" (ništa ne svira -> kreće odmah)
tap 405 800; sleep 3; shot 06a-dijalog-dodaj
tap 754 537; sleep 35; shot 06-svira
tap 300 1015; sleep 4; shot 08-sada-svira

# tražilica: upiši "adele" ekranskom tipkovnicom i traži
tap 999 71; sleep 3
for xy in "289 850" "533 850" "533 762" "1264 850" "533 762"; do tap $xy; sleep 0.4; done
sleep 1; shot 09-tipkovnica
tap 1534 1024; sleep 10; shot 10-rezultati
# prva pjesma iz rezultata: dijalog -> "Dodaj u red" (već svira -> ide u red "Sljedeće")
tap 1507 720; sleep 3; shot 10b-izbornik
tap 754 537; sleep 5; shot 10c-dodano-u-red

# radio: Hrvatska -> prva stanica
tap 146 768; sleep 4; shot 11-radio
tap 380 363; sleep 10; shot 12-radio-hrvatska
tap 405 336; sleep 15; shot 13-radio-svira

# Bluetooth pojačalo i ostale aplikacije (launcher)
adb shell am start -n $PKG/.MainActivity --es debug_screen bluetooth; sleep 5; shot 15-bluetooth
adb shell am start -n $PKG/.MainActivity --es debug_screen apps; sleep 8; shot 16-aplikacije
adb shell am start -n $PKG/.MainActivity --es debug_screen settings; sleep 4; shot 17-postavke
# tipka Home: Jukebox je kandidat za početni zaslon
adb shell cmd package query-activities -a android.intent.action.MAIN -c android.intent.category.HOME > "$OUT/home-kandidati.txt" 2>&1 || true

# karaoke na boxu: prva pjesma iz pretrage kao karaoke
# (YouTube u CI-ju ne svira — greška 150 — ali tekst pjesme i karaoke ekran se vide)
# (cijela naredba u navodnicima, inače adb shell razdvoji upit na riječi)
adb shell "am start -n $PKG/.MainActivity --es debug_karaoke 'Oliver Dragojevic Cesarica'"; sleep 40; shot 18-karaoke

# Jukebox Ekran (tablet) na istom emulatoru: prvo samo (traži box na mreži), pa izravno na 127.0.0.1
TPKG=hr.thestala.jukebox.tablet
if [ -n "$TABLET" ] && [ -f "$TABLET" ]; then
  adb install -r "$TABLET" || echo "instalacija Jukebox Ekrana nije uspjela"
  adb shell am start -n $TPKG/.MainActivity; sleep 20; shot 20-tablet-automatski
  adb shell am start -n $TPKG/.MainActivity --es host 127.0.0.1; sleep 15; shot 21-tablet-karaoke
  sleep 20; shot 21b-tablet-karaoke
  # dodir na "Video" (utišani video usklađen s boxom; u CI-ju YouTube odbije video pa se vrati tekst)
  tap 1795 63; sleep 4; shot 21c-tablet-video; sleep 12; shot 21d-tablet-video-kasnije
  # manji tableti
  adb shell wm size 1280x800; adb shell wm density 213; sleep 6; shot 22-tablet-1280x800
  adb shell wm size 800x1280; sleep 6; shot 23-tablet-800x1280
  adb shell wm size 1920x1080; adb shell wm density 240; sleep 4
  # kraj karaokea -> tablet pokazuje "sada svira"
  adb shell am start -n $PKG/.MainActivity --ez debug_karaoke_off true; sleep 8
  adb shell am start -n $TPKG/.MainActivity; sleep 10; shot 24-tablet-sada-svira
  adb shell am start -n $PKG/.MainActivity; sleep 3
fi

# provjera playera videom za koji se zna da dopušta ugradnju ("Me at the zoo")
adb shell am start -n $PKG/.MainActivity --es debug_play jNQXAC9IVRw; sleep 20; shot 14-test-video

adb logcat -d -v time > "$OUT/logcat.txt" || true
adb logcat -d -v time -s JukeboxYT:V > "$OUT/player.txt" || true
adb logcat -d -v time -s JukeboxBT:V JukeboxRoot:V > "$OUT/bluetooth.txt" || true
adb logcat -d -v time -s JukeboxKaraoke:V > "$OUT/karaoke.txt" || true
adb logcat -d -v time -s JukeboxTablet:V JukeboxEkran:V > "$OUT/tablet.txt" || true
adb logcat -d -v time '*:E' | grep -iE "jukebox|AndroidRuntime|FATAL" > "$OUT/greske.txt" || true
exit 0
