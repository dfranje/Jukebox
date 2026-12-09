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
- `ui/` – Jetpack Compose sučelje prema dizajnu (1 dp = 1 piksel dizajna širine 1672)
