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

APK se izrađuje automatski (GitHub Actions) nakon svake promjene koda.

## Što je unutra

- **Početna** – žanrovi, top hitovi, nedavno slušano, omiljene radio stanice, novi albumi
- **Izvođači** – domaća scena po kategorijama (pop i zabavna, rock, narodna i sevdah,
  Dalmacija i tamburica, nova generacija) i trenutno popularni u regiji
- **Top hitovi** – YouTube nema ljestvicu za Hrvatsku (ni BiH, Sloveniju …),
  pa „Regija (ex-YU)“ koristi YouTube ljestvicu Srbije; svijet, SAD, UK … po izboru
- **Žanrovi** (uključujući Domaće, Narodna, Ex-YU rock, Dalmatinska), **Albumi, Playliste, Favoriti**
- **Radio** – stanice s radio-browser.info (Hrvatska, kategorije, države, pretraga)
- **Sljedeće na redu** – red čekanja s automatskim nastavkom sličnim pjesmama
- stapanje pjesama (crossfade), ekranska tipkovnica s č ć ž š đ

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
**Postavke → Početni zaslon**. Tamo su i **Aplikacije** (sve ostale aplikacije
na boxu), **Android postavke** i **Wi-Fi**. Tipka *Home* na daljinskom uvijek
vraća na početnu stranicu Jukeboxa.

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
