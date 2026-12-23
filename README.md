# Jukebox (Android)

Jukebox za veliki ekran na dodir (32", 1920×1080) spojen na Android box.
Glazba s YouTubea (uvijek prvo verzija **„Pjesma“**, a video verzija samo kad
„Pjesme“ nema) i internetski radio.

## Instalacija

1. Na Android boxu otvori stranicu
   [Releases → jukebox-latest](https://github.com/dfranje/Jukebox/releases/tag/jukebox-latest)
   i preuzmi `jukebox.apk`. Izravna poveznica:
   `https://github.com/dfranje/Jukebox/releases/download/jukebox-latest/jukebox.apk`
   (može se upisati i u aplikaciju *Downloader* na boxu, ili APK prebaciti USB stickom).
2. Dopusti instalaciju iz nepoznatih izvora (box to sam ponudi) i instaliraj.
3. Svaka nova verzija instalira se preko stare; favoriti i playliste ostaju.
   Nakon prve instalacije nove verzije dolaze same (vidi [Nadogradnja](#nadogradnja)).
4. Za tablet uz box: `jukebox-tablet.apk` (vidi [Tablet: Jukebox Ekran](#tablet-jukebox-ekran)).

APK se izrađuje automatski (GitHub Actions) nakon svake promjene koda.

### Nadogradnja

Jukebox i Jukebox Ekran sami provjeravaju ima li na GitHubu nova verzija
(pri pokretanju i svakih sat vremena), preuzmu je, provjere da je datoteka
ispravna (SHA-256) i instaliraju je:

- **Jukebox (box)**: instalira se sam tek kad glazba ne svira barem 10 minuta
  i Jukebox je na ekranu, jer se pri instalaciji ponovno pokrene. Ručno:
  **Postavke → Nadogradnja → Provjeri sada / Instaliraj sada**. Tamo se
  automatska nadogradnja može i isključiti (**Ručno**).
- **Jukebox Ekran (tablet)**: instalira se sam dok je otvoren. Ručno:
  postavke (zupčanik) → **Nadogradnja → Provjeri nadogradnju**.

Na Androidu 12 i novijem instalacija ide sama, bez ikakvog pitanja. Na
starijim Androidima Android pokaže svoj prozor **Instaliraj** (na rootanom
boxu ide sama). Prvi put Android može tražiti da se Jukeboxu dopusti
instaliranje aplikacija (gumb **Dopusti instaliranje**). Android sam
provjerava da je nova verzija potpisana istim ključem kao instalirana.

Dok Android mijenja aplikaciju, ugasi je i za to vrijeme otvori stari
launcher. Zato se Jukebox (i Jukebox Ekran) nakon nadogradnje **sam ponovno
otvori**: kao početni zaslon ako je to postavljen, a inače samo nakon
nadogradnje koju je pokrenuo sam (ne nakon ručne instalacije). Android 9 i
stariji to dopuštaju bez ičega. **Android 10 i noviji** aplikaciji u pozadini
ne daju otvoriti ekran dok joj se ne dopusti **Prikaz iznad drugih
aplikacija**. Postavke → Nadogradnja tada pokaže gumb **Dopusti ponovno
otvaranje** (na rootanom boxu dopusti sam, inače otvori Androidove postavke).
Na rootanom boxu s Androidom 10 ili 11 Jukebox se ponovno otvori i bez toga.
Ako box tu postavku nema (neki Android TV boxovi), dopusti preko adb-a:

```bash
adb shell appops set hr.thestala.jukebox SYSTEM_ALERT_WINDOW allow
```

Bez tog dopuštenja Jukebox nakon nadogradnje ostane na starom launcheru, a
vrati se na tipku Home (ako je postavljen kao početni zaslon).

Stariji Androidi (do 7.0) nemaju sve korijenske certifikate kojima GitHub
danas potpisuje veze (npr. Let's Encrypt ISRG Root X1 za datoteke izdanja) i
javljali bi „Trust anchor for certification path not found”. Zato aplikacije
za nadogradnju uz certifikate sustava vjeruju i nekolicini ugrađenih
(`shared/.../UpdateRoots.kt`, iz Mozillinog popisa). CI svaki put provjeri da
GitHub prolazi samo s njima (korak „Certifikati za nadogradnju”). Ako
provjera i dalje ne uspije, provjeri datum i vrijeme na uređaju.

### Ključ za potpis (jednom)

Da bi se svaka nova verzija instalirala preko stare (bez deinstalacije, pa
favoriti i playliste ostaju), svi buildovi se potpisuju istim ključem. Za to
treba jedna tajna u repozitoriju:

1. Na GitHubu otvori **Settings → Secrets and variables → Actions → New repository secret**
   (<https://github.com/dfranje/Jukebox/settings/secrets/actions/new>).
2. Name: `JUKEBOX_KEY_PASSWORD`, Secret: lozinka koju sam izmisliš, **barem 16 znakova**
   (najbolje iz upravitelja lozinki). Nikome je ne treba slati.
3. Pokreni build (**Actions → Izrada APK-a → Run workflow**) ili pričekaj sljedeću promjenu.

Prvi build tada sam napravi stalni ključ, šifrira ga tom lozinkom i spremi u
izdanje **signing-key** (to izdanje ne brisati). Svaki sljedeći build koristi
isti ključ i provjerava da su APK-ovi potpisani baš njime. Bez tajne build
namjerno stane, umjesto da objavi APK s nekim drugim ključem.

Aplikacije potpisane starim (slučajnim) ključevima treba **još jednom**
deinstalirati; nakon toga više nikad.

## Što je unutra

- **Početna** – žanrovi, top hitovi, nedavno slušano, omiljene radio stanice, novi albumi
- **Izvođači** – domaća scena po kategorijama (pop i zabavna, rock, narodna i sevdah,
  Dalmacija i tamburica, nova generacija) i trenutno popularni u regiji
- **Top hitovi** – YouTube nema ljestvicu za Hrvatsku (ni BiH, Sloveniju …),
  pa „Regija (ex-YU)“ koristi YouTube ljestvicu Srbije; svijet, SAD, UK … po izboru
- **Žanrovi** (uključujući Domaće, Narodna, Ex-YU rock, Dalmatinska), **Albumi, Playliste, Favoriti**
- **Radio** – stanice s radio-browser.info (Hrvatska, kategorije, države, pretraga)
- **Sljedeće na redu** – red čekanja s automatskim nastavkom: kad se red isprazni,
  nastavlja se radio YouTube Musica od zadnje ručno odabrane pjesme (stranicu po
  stranicu, pa ne odluta i ne ponavlja se)
- **Tekst pjesme** – sam se traži dok pjesma svira (vidi [Tekst pjesme](#tekst-pjesme))
- **Kraj večeri** (Postavke) – glazba se nakon 15 min … 2 h ili kad završi pjesma
  koja svira polako stiša i stane; preostalo vrijeme piše ispod sata
- stapanje pjesama (crossfade) koje počinje malo ranije, pa se pjesme stvarno
  preklope; pjesme s istog albuma idu bez stapanja
- ekranska tipkovnica s č ć ž š đ i prijedlozima YouTube Musica dok se tipka
  (npr. „zdravko col“ → „zdravko čolić“)
- kad nestane interneta, pjesme se ne preskaču: Jukebox pričeka vezu i nastavi

Glazba se pušta preko službenog YouTube playera (skriveni WebView).
Podaci o pjesmama dolaze s YouTube Musica.

## Dodavanje pjesama

Dodir na pjesmu uvijek otvara dijalog: **Dodaj u red** (na kraj reda),
**Pusti sljedeće** (odmah iza pjesme koja svira) ili **Pusti odmah**.
Dodavanje cijelog albuma ili playliste također traži potvrdu.

## Početni zaslon (launcher)

Jukebox se prijavljuje kao početni zaslon (HOME). Pri prvom pokretanju pita
treba li ga postaviti kao početni zaslon. Na rootanom boxu to napravi sam,
a inače otvori Androidov odabir početnog zaslona. Isto je u
**Postavke → Početni zaslon** (tamo se može i vratiti stari početni zaslon).
Tipka *Home* na daljinskom uvijek vraća na početnu stranicu Jukeboxa.

Prva kartica u **Postavkama** je **Android box** (do Postavki se dolazi
zupčanikom gore desno):

- **Aplikacije**: sve aplikacije na boxu, uključujući Android i TV postavke i
  originalni početni zaslon boxa. Dugi dodir na aplikaciju otvara njezine
  podatke (zaustavi, obriši podatke, deinstaliraj).
- **Postavke boxa**, **Wi-Fi** i **Bluetooth** (postavke samog Androida).
- Originalni početni zaslon boxa (npr. *Android TV Home*), ako ga box ima.

## Nakon uključivanja

Kad se box upali, glazba krene sama (jednom po paljenju, ne nakon svake
nadogradnje aplikacije):

- nastavlja se ono što je zadnje sviralo: radio stanica ili red čekanja, koji
  počinje pjesmom koja je svirala kad je box ugašen;
- ako reda nema, nedavno slušane pjesme izmiješano, a prvi put top hitovi;
- ako je odabrano Bluetooth pojačalo (uz **Pauziraj dok se ne spoji**), glazba
  krene tek kad se pojačalo spoji, da ne krene kroz box;
- ako netko u međuvremenu sam pusti glazbu, ne dira se ništa.

Isključuje se u **Postavke → Nakon uključivanja**. Top lista i ostali podaci
na ekranima sami se ponovno učitaju čim box dobije internet (odmah nakon
paljenja Wi-Fi obično još nije spojen), bez **Pokušaj ponovno**.

## Bluetooth pojačalo

**Postavke → Bluetooth pojačalo → Odaberi pojačalo** (ili ikona Bluetootha
gore desno):

1. Dopusti Bluetooth ako aplikacija to traži.
2. Odaberi pojačalo među uparenim uređajima. Novo pojačalo stavi u način
   uparivanja i pritisni **Traži**.
3. Kad veza pukne, Jukebox se sam ponovno spaja: nakon 5, 10, 20 i 40 sekundi,
   a zatim svake minute, sve dok se pojačalo ne vrati.
   To radi i nakon ponovnog pokretanja boxa, a ugašeni Bluetooth sam uključi.
4. Po želji glazba stane dok pojačalo nije spojeno i sama nastavi kad se
   spoji (**Pauziraj dok se ne spoji**). Inače nastavlja svirati na boxu.

Na novijim Androidima običnoj aplikaciji nije dopušteno samoj spojiti
Bluetooth uređaj. Zato automatsko spajanje pouzdano radi tek kad je Jukebox
**sistemska aplikacija** (vidi dolje). Bez toga se pojačalo spaja ručno, preko
**Android postavke** na Bluetooth ekranu.

## Sistemska aplikacija (root)

**Postavke → Sistemska aplikacija → Instaliraj kao sistemsku**, zatim
ponovno pokreni box. Potreban je root preko **Magiska**. Aplikacija napravi
Magisk modul `jukebox-system`, koji Jukebox stavlja u `/system/priv-app` i
dodaje mu ovlasti za Bluetooth. `/system` se pri tome ne mijenja. Modul se
uklanja u aplikaciji Magisk (Moduli → Jukebox → ukloni) ili gumbom
**Ukloni sistemsku instalaciju** u postavkama Jukeboxa.

Isti modul je u izdanju kao `jukebox-magisk.zip`
([preuzmi](https://github.com/dfranje/Jukebox/releases/download/jukebox-latest/jukebox-magisk.zip)).
Može se instalirati i ručno: Magisk → Moduli → Instaliraj iz pohrane.

Nove verzije poslije toga instaliraju se kao i prije, preko stare, i
sistemske ovlasti ostaju.

Root bez Magiska (npr. SuperSU) traži ručnu instalaciju. Raspakiraj
`jukebox-magisk.zip` (npr. u `/sdcard/jm`), pa na boxu kao root:

```
cd /sdcard/jm
mount -o rw,remount /system     # na novijim boxovima: mount -o rw,remount /
cp system/etc/permissions/privapp-permissions-hr.thestala.jukebox.xml /system/etc/permissions/
mkdir -p /system/priv-app/Jukebox
cp system/priv-app/Jukebox/Jukebox.apk /system/priv-app/Jukebox/Jukebox.apk
chmod 644 /system/etc/permissions/privapp-permissions-hr.thestala.jukebox.xml /system/priv-app/Jukebox/Jukebox.apk
chmod 755 /system/priv-app/Jukebox
reboot
```

Ako `remount` javi da je sustav samo za čitanje (često na Androidu 10+),
koristi Magisk.

⚠️ XML s ovlastima mora biti na mjestu **prije** APK-a. Sistemska aplikacija
čije povlaštene ovlasti nisu na popisu može spriječiti pokretanje boxa
(bootloop).

## Tekst pjesme

Kad krene nova pjesma s YouTubea, Jukebox sam u pozadini potraži njezin tekst.
Pjesma svira normalno i ništa se ne prekida. Tek kad se tekst pronađe, u traci
playera pojavi se gumb **Tekst** (ikona teksta). Dodir na njega otvara tekst
preko cijelog ekrana, a pjesma i dalje svira.

- Tekst dolazi s [LRCLIB](https://lrclib.net) s vremenskim oznakama (trenutni
  red se puni bojom), a inače kao običan tekst s YouTube Musica koji se polako
  pomiče.
- Ako tekst kasni ili žuri, pomakni ga s **−/+** (pamti se po pjesmi).
- Tekst sljedeće pjesme u redu dohvati se unaprijed, pa je gumb odmah tu.
- Kad pjesma nema teksta (ili svira radio), gumba nema.
- Ako je spojen tablet (Jukebox Ekran), gumb otvara tekst **samo na tabletu**,
  a box ostaje kakav jest. Gumb je tada osvijetljen, a ponovni dodir zatvara
  tekst na tabletu. Ako tablet nestane s mreže na dulje od 20 s, tekst se
  zatvori pa gumb opet normalno otvara tekst na boxu.

## Tablet: Jukebox Ekran

Druga, mala aplikacija za tablet. Uvijek pokazuje što svira na Jukeboxu
(naslovnica, pjesma, napredak, sljedeće u redu, radio stanica). Kad pjesma
ima tekst, na tabletu se pojavi gumb **Tekst pjesme**. Kad se tekst otvori na
boxu, prikaže se samo na tabletu. Na tabletu se umjesto teksta može gledati i
**video** pjesme: utišan je i ide usklađeno s boxom, a zvuk ide samo preko
pojačala. Svi gumbi tableta su u donjoj traci: **Tekst / Video** bira prikaz,
**Zatvori** vraća na prikaz pjesme, a zupčanik dolje desno otvara postavke.

**Pozadina od isječaka spota.** Dok svira pjesma, iza naslova se bez zvuka
vrte najzanimljiviji dijelovi njezina spota (po 8 sekundi, redom kako idu u
spotu), zatamnjeni da se naslov dobro čita. Isječke pronađe box:

- Box obično svira **Pjesmu** (samo zvuk i naslovnica). YouTube Music zna koji
  je spot iste snimke. Ako ga ne zna, box ga potraži po naslovu i izvođaču
  (spot ima prednost pred lyric videom, a „Official Audio” se ne uzima).
- Najgledaniji dijelovi su iz YouTubeova grafa **Most replayed** iznad trake
  napretka. Taj graf ima video s barem pedesetak tisuća pregleda. Početak i
  kraj spota se ne uzimaju.
- Dijelovi spota bez glazbe (uvod, odjavna špica, glumljeni razgovor)
  preskaču se prema [SponsorBlocku](https://sponsor.ajay.app), ako su ondje
  označeni.
- Ako grafa nema, isječci se rasporede ravnomjerno po spotu. Ako spota nema
  ili ga YouTube ne da ugraditi, ostaje zamućena naslovnica.
- Naslovnica nestane tek kad spot stvarno ide. Ako stoji, tablet ga učita
  ponovno; nakon tri pokušaja do kraja pjesme ostaje naslovnica.
- Ispod izbora **Pozadina** u postavkama piše koji je spot box našao i što
  player na tabletu upravo radi (svira, učitava, greška i zašto).

Spot se pušta preko službenog YouTube playera, kao i sve ostalo, a tablet za
to troši Wi-Fi. Na naslovnicu se vraća u postavkama (zupčanik) →
**Pozadina → Naslovnica**.

1. Na tabletu preuzmi `jukebox-tablet.apk`
   ([preuzmi](https://github.com/dfranje/Jukebox/releases/download/jukebox-latest/jukebox-tablet.apk))
   i instaliraj ga (Android 5.0 ili noviji).
2. Tablet i box moraju biti na **istoj Wi-Fi mreži**. Tablet sam pronađe
   box (mDNS i UDP beacon) i sam se ponovno spaja kad veza pukne.
3. Ako ga ne pronađe (neki routeri blokiraju takve pakete), na tabletu dodirni
   **Upiši adresu boxa ručno** i upiši IP adresu boxa. Ona piše na Jukeboxu u
   **Postavke → Tablet zaslon**. U routeru je dobro boxu dati stalnu adresu.
4. Po želji postavi Jukebox Ekran kao početni zaslon tableta: postavke
   (zupčanik) → **Početni zaslon → Postavi kao početni zaslon**. Tablet se
   tada pali ravno u Jukebox Ekran, tipka Home vraća u njega, a ekran se ne
   gasi dok je aplikacija otvorena. Ostale aplikacije i postavke tableta
   otvaraju se iz istih postavki (**Aplikacije**, **Postavke tableta**), a
   početni zaslon se vraća na stari s **Promijeni početni zaslon**.

Tablet samo prikazuje i ne šalje boxu nikakve naredbe. Prikaz na tabletu
isključuje se u **Postavke → Tablet zaslon** na boxu.

## Ako YouTube pjesme ne sviraju

- Aplikacija sama preskače pjesmu koju YouTube ne da pustiti (pokuša drugu
  verziju iste pjesme). Nakon 3 neuspjeha zaredom zastane minutu.
- Ako YouTube odbije sam player (greška 152/153), aplikacija sama isproba
  drugu adresu playera. Ručno: **Postavke → YouTube player**.
- Greška 150 za *svaku* pjesmu obično znači da je YouTube posumnjao u mrežu
  („Sign in to confirm you're not a bot“). To se događa na serverima/VPN-u,
  a ne na kućnom internetu. Pomaže isključiti VPN ili ponovno pokrenuti router.
- Radio radi neovisno o YouTubeu.

## Struktura koda

- `core/` – YouTube Music (InnerTube) i radio-browser klijenti, bez Androida
- `player/` – YouTube player (2 playera za crossfade), radio (ExoPlayer), red čekanja
- `data/` – trajna pohrana (favoriti, playliste, postavke) i predmemorija
- `system/` – Bluetooth pojačalo, root, početni zaslon, sistemska instalacija
- `ui/` – Jetpack Compose sučelje prema dizajnu (1 dp = 1 piksel dizajna širine 1672)
- `core/lyrics/`, `player/LyricsService.kt` – automatsko traženje teksta pjesme
- `remote/` – server za tablet (NSD + UDP beacon + TCP, JSON po retku)
- `app/src/test/` – testovi parsera (`./gradlew :app:testReleaseUnitTest`)
- `shared/` – kod koji koriste obje aplikacije (protokol, LRC, prikaz teksta,
  nadogradnja, početni zaslon)
- `tablet/` – aplikacija Jukebox Ekran
