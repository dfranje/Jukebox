// Provjera izvora za karaoke (pokreće se na GitHub Actions):
//  - LRCLIB: ima li tekst s vremenskim oznakama za domaće pjesme
//  - YouTube Music: tekst pjesme (kartica "Lyrics")
//  - YouTube Music: karaoke / matrica / instrumental verzije
// Pokretanje: node karaoke-probe.js > out.txt   (Node 20+, bez dodatnih paketa)

const d = new Date(Date.now() - 3 * 864e5);
const VER = `1.${d.toISOString().slice(0, 10).replace(/-/g, '')}.01.00`;
const P_SONGS = 'EgWKAQIIAWoMEA4QChADEAQQCRAF';
const P_VIDEOS = 'EgWKAQIQAWoMEA4QChADEAQQCRAF';
const UA = 'Jukebox/1.0 (Android)';

const SONGS = [
  'Oliver Dragojević|Cesarica',
  'Jakov Jozinović|Suze',
  'Željko Joksimović|Lane moje',
  'Đorđe Balašević|Ne lomite mi bagrenje',
  'Hari Mata Hari|Lejla',
  'Azra|Balkan',
  'Bijelo Dugme|Đurđevdan',
  'Parni Valjak|Jesen u meni',
  'Prljavo Kazalište|Mojoj majci',
  'Severina|Italiana',
  'Tony Cetinski|Prokleta nedjelja',
  'Halid Bešlić|Miljacka',
  'Gibonni|Oprosti mi pape',
  'Zdravko Čolić|Ti si mi u krvi',
  'Lepa Brena|Čačak, Čačak',
  'Doris Dragović|Malo mi za sriću',
  'Jelena Rozga|Bižuterija',
  'Magazin|Ginem',
  'Adele|Someone Like You',
];

async function call(endpoint, body) {
  const r = await fetch(`https://music.youtube.com/youtubei/v1/${endpoint}?prettyPrint=false`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Origin: 'https://music.youtube.com',
      Referer: 'https://music.youtube.com/',
      'X-YouTube-Client-Name': '67',
      'X-YouTube-Client-Version': VER,
      'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36',
    },
    body: JSON.stringify({ context: { client: { clientName: 'WEB_REMIX', clientVersion: VER, hl: 'en', gl: 'HR' } }, ...body }),
  });
  if (!r.ok) throw new Error(`${endpoint} HTTP ${r.status}`);
  return r.json();
}

const text = (t) => (t && (t.simpleText || (t.runs || []).map((x) => x.text).join(''))) || '';

function* walk(o, key) {
  if (!o || typeof o !== 'object') return;
  if (Array.isArray(o)) { for (const x of o) yield* walk(x, key); return; }
  for (const [k, v] of Object.entries(o)) {
    if (k === key) yield v;
    yield* walk(v, key);
  }
}

function items(json) {
  const out = [];
  for (const li of walk(json, 'musicResponsiveListItemRenderer')) {
    const cols = (li.flexColumns || []).map((c) => c.musicResponsiveListItemFlexColumnRenderer?.text);
    const title = text(cols[0]);
    const runs = (cols[1]?.runs || []).map((x) => x.text);
    const dur = runs.filter((x) => /^\d+:\d\d(:\d\d)?$/.test(x.trim())).pop() || '';
    const vid = [...walk(li, 'videoId')][0] || '';
    out.push({ title, sub: runs.join(''), dur, vid });
  }
  return out;
}

const secs = (s) => (s ? s.split(':').reduce((a, x) => a * 60 + Number(x), 0) : 0);

async function lrclib(path, params) {
  const u = new URL(`https://lrclib.net/api/${path}`);
  for (const [k, v] of Object.entries(params)) if (v) u.searchParams.set(k, v);
  const r = await fetch(u, { headers: { 'User-Agent': UA } });
  if (r.status === 404) return null;
  if (!r.ok) throw new Error(`lrclib ${path} HTTP ${r.status}`);
  return r.json();
}

async function ytLyrics(vid) {
  const nx = await call('next', { videoId: vid });
  let lyricsId = null;
  for (const ep of walk(nx, 'browseEndpoint')) {
    if ((ep.browseId || '').startsWith('MPLY')) { lyricsId = ep.browseId; break; }
  }
  if (!lyricsId) return 'nema kartice';
  const br = await call('browse', { browseId: lyricsId });
  const shelf = [...walk(br, 'musicDescriptionShelfRenderer')][0];
  if (!shelf) return 'kartica bez teksta';
  const t = text(shelf.description);
  return `${t.split('\n').length} redaka, izvor: ${text(shelf.footer)} | ${t.split('\n').slice(0, 2).join(' / ')}`;
}

async function main() {
  let lrcSynced = 0, lrcPlain = 0, ytHas = 0, karaokeHas = 0;
  for (const line of SONGS) {
    const [artist, title] = line.split('|');
    console.log(`\n===== ${artist} — ${title}`);
    let song = null;
    try {
      song = items(await call('search', { query: `${artist} ${title}`, params: P_SONGS }))[0];
      console.log(`  pjesma: ${song?.title} | ${song?.sub} | ${song?.vid}`);
    } catch (e) { console.log(`  pretraga: ${e}`); }

    // LRCLIB
    try {
      const g = await lrclib('get', { artist_name: artist, track_name: title, duration: song ? String(secs(song.dur)) : '' });
      const s = await lrclib('search', { track_name: title, artist_name: artist });
      const q = await lrclib('search', { q: `${artist} ${title}` });
      const all = [...(g ? [g] : []), ...(s || []), ...(q || [])];
      const synced = all.filter((x) => x.syncedLyrics);
      if (synced.length) lrcSynced++; else if (all.some((x) => x.plainLyrics)) lrcPlain++;
      console.log(`  LRCLIB get=${g ? (g.syncedLyrics ? 'synced' : g.plainLyrics ? 'plain' : 'prazno') : '404'} search=${(s || []).length} q=${(q || []).length} synced=${synced.length}`);
      for (const x of synced.slice(0, 3)) console.log(`     ~ ${x.artistName} — ${x.trackName} (${Math.round(x.duration)} s) | ${x.syncedLyrics.split('\n')[2] || ''}`);
    } catch (e) { console.log(`  LRCLIB: ${e}`); }

    // YouTube Music tekst
    if (song?.vid) {
      try {
        const r = await ytLyrics(song.vid);
        if (/redaka/.test(r)) ytHas++;
        console.log(`  YT Music tekst: ${r}`);
      } catch (e) { console.log(`  YT Music tekst: ${e}`); }
    }

    // karaoke verzije
    for (const [q, p] of [[`${artist} ${title} karaoke`, P_VIDEOS], [`${title} matrica`, P_VIDEOS], [`${artist} ${title} instrumental`, P_SONGS]]) {
      try {
        const res = items(await call('search', { query: q, params: p })).slice(0, 6);
        const hits = res.filter((x) => /karaok|matric|instrument|bez vokala|playback|backing/i.test(x.title));
        if (q.endsWith('karaoke') && hits.length) karaokeHas++;
        console.log(`  [${q}] ${hits.length}/${res.length}`);
        for (const x of res) console.log(`     - ${x.title} | ${x.dur} | ${x.vid}`);
      } catch (e) { console.log(`  [${q}] ${e}`); }
    }
  }
  console.log(`\nUKUPNO (${SONGS.length}): LRCLIB synced=${lrcSynced} samo-plain=${lrcPlain} | YT Music tekst=${ytHas} | karaoke video=${karaokeHas}`);
}

main().catch((e) => { console.error(e); process.exit(1); });
