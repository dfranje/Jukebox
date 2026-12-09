# Jukebox (Android)

Jukebox za veliki ekran na dodir (32", 1920×1080) spojen na Android box.
Glazba s YouTubea (uvijek prvo verzija **„Pjesma“**, a video verzija samo kad
„Pjesme“ nema) i internetski radio.

## Instalacija

1. Na Android boxu otvori stranicu
   [Releases → jukebox-latest](https://github.com/dfranje/Jukebox/releases/tag/jukebox-latest)
   i preuzmi `jukebox.apk`.
2. Dopusti instalaciju iz nepoznatih izvora (box to sam ponudi) i instaliraj.
3. Svaka nova verzija instalira se preko stare; favoriti i playliste ostaju.

APK se izrađuje automatski (GitHub Actions) nakon svake promjene koda.

## Što je unutra

- **Početna** – žanrovi, top hitovi, nedavno slušano, omiljene radio stanice, novi albumi
- **Žanrovi, Izvođači, Albumi, Playliste, Top hitovi, Favoriti**
- **Radio** – stanice s radio-browser.info (Hrvatska, kategorije, države, pretraga)
- **Sljedeće na redu** – red čekanja s automatskim nastavkom sličnim pjesmama
- stapanje pjesama (crossfade), ekranska tipkovnica s č ć ž š đ

Glazba se pušta preko službenog YouTube playera (skriveni WebView).
Podaci o pjesmama dolaze s YouTube Musica.

## Struktura koda

- `core/` – YouTube Music (InnerTube) i radio-browser klijenti, bez Androida
- `player/` – YouTube player (2 playera za crossfade), radio (ExoPlayer), red čekanja
- `data/` – trajna pohrana (favoriti, playliste, postavke) i predmemorija
- `ui/` – Jetpack Compose sučelje prema dizajnu (1 dp = 1 piksel dizajna širine 1672)
