// Provjera za automatski nastavak i prijedloge pretrage (pokreće se na GitHub Actions):
//  - "next" s RDAMVM radiom: koliko pjesama vrati prva stranica i ima li token nastavka
//  - nastavak radija tokenom (u tijelu zahtjeva, i kao ctoken u adresi)
//  - music/get_search_suggestions
// Pokretanje: node radio-probe.js > out.txt   (Node 20+, bez dodatnih paketa)

const d = new Date(Date.now() - 3 * 864e5);
const VER = `1.${d.toISOString().slice(0, 10).replace(/-/g, '')}.01.00`;
const P_SONGS = 'EgWKAQIIAWoMEA4QChADEAQQCRAF';

async function call(endpoint, body, query = '') {
  const r = await fetch(`https://music.youtube.com/youtubei/v1/${endpoint}?prettyPrint=false${query}`, {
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
const first = (o, key) => walk(o, key).next().value;

function panel(json) {
  const p = json?.continuationContents?.playlistPanelContinuation || first(json, 'playlistPanelRenderer');
  if (!p) return { items: [], token: null, keys: '-', last: '-' };
  const items = [];
  for (const c of p.contents || []) {
    const v = c.playlistPanelVideoWrapperRenderer?.primaryRenderer?.playlistPanelVideoRenderer || c.playlistPanelVideoRenderer;
    if (v) items.push({ vid: v.videoId, title: text(v.title), by: text(v.longBylineText || v.shortBylineText), len: text(v.lengthText) });
  }
  const cont = (p.continuations || [])[0] || {};
  const keys = Object.keys(cont).join(',') || '-';
  const token = cont.nextRadioContinuationData?.continuation || cont.nextContinuationData?.continuation || null;
  const lastC = (p.contents || []).slice(-1)[0];
  return { items, token, keys, last: lastC ? Object.keys(lastC).join(',') : '-' };
}

const BASE = {
  isAudioOnly: true,
  enablePersistentPlaylistPanel: true,
  tunerSettingValue: 'AUTOMIX_SETTING_NORMAL',
};
const SONG_CFG = { watchEndpointMusicSupportedConfigs: { watchEndpointMusicConfig: { hasPersistentPlaylistPanel: true, musicVideoType: 'MUSIC_VIDEO_TYPE_ATV' } } };

async function radio(seedQuery) {
  console.log(`\n===== radio: ${seedQuery}`);
  const s = [...walk(await call('search', { query: seedQuery, params: P_SONGS }), 'musicResponsiveListItemRenderer')][0];
  const vid = s && first(s, 'videoId');
  if (!vid) { console.log('  nema pjesme'); return; }
  console.log(`  seed ${vid}`);
  const pl = `RDAMVM${vid}`;
  for (const [name, extra] of [['bez params', {}], ['params wAEB', { params: 'wAEB' }]]) {
    try {
      const p = panel(await call('next', { videoId: vid, playlistId: pl, ...BASE, ...SONG_CFG, ...extra }));
      console.log(`  prva stranica (${name}): ${p.items.length} pjesama, continuations=[${p.keys}], token=${p.token ? p.token.length + ' zn.' : 'NEMA'}, zadnji=${p.last}`);
    } catch (e) { console.log(`  prva stranica (${name}): ${e}`); }
  }
  let p0;
  try { p0 = panel(await call('next', { videoId: vid, playlistId: pl, params: 'wAEB', ...BASE, ...SONG_CFG })); } catch (e) { console.log(`  ${e}`); return; }
  for (const x of p0.items.slice(0, 6)) console.log(`     - ${x.title} | ${x.by} | ${x.len}`);
  const seen = new Set(p0.items.map((x) => x.vid));

  // A: token u tijelu
  let tok = p0.token;
  for (let i = 1; i <= 4 && tok; i++) {
    try {
      const json = await call('next', { playlistId: pl, params: 'wAEB', continuation: tok, ...BASE });
      const p = panel(json);
      const fresh = p.items.filter((x) => !seen.has(x.vid));
      fresh.forEach((x) => seen.add(x.vid));
      console.log(`  A stranica ${i}: ${p.items.length} pjesama (${fresh.length} novih), cc=${Object.keys(json.continuationContents || {}).join(',') || '-'}, continuations=[${p.keys}], token=${p.token ? 'da' : 'NEMA'}`);
      for (const x of fresh.slice(0, 3)) console.log(`     + ${x.title} | ${x.by}`);
      tok = p.token;
    } catch (e) { console.log(`  A stranica ${i}: ${e}`); break; }
  }

  // B: token u adresi (kao ytmusicapi)
  if (p0.token) {
    try {
      const q = `&ctoken=${encodeURIComponent(p0.token)}&continuation=${encodeURIComponent(p0.token)}&type=next`;
      const json = await call('next', { videoId: vid, playlistId: pl, params: 'wAEB', ...BASE }, q);
      const p = panel(json);
      console.log(`  B (ctoken u adresi): ${p.items.length} pjesama, cc=${Object.keys(json.continuationContents || {}).join(',') || '-'}, token=${p.token ? 'da' : 'NEMA'}`);
    } catch (e) { console.log(`  B: ${e}`); }
  }
  console.log(`  ukupno različitih: ${seen.size}`);
}

async function suggestions(input) {
  try {
    const json = await call('music/get_search_suggestions', { input });
    const secs = json.contents || [];
    const sug = [];
    for (const r of walk(secs[0], 'searchSuggestionRenderer')) sug.push(text(r.suggestion));
    const rows = [...walk(secs[1] || {}, 'musicResponsiveListItemRenderer')].map((li) => {
      const cols = (li.flexColumns || []).map((c) => text(c.musicResponsiveListItemFlexColumnRenderer?.text));
      const vid = first(li, 'videoId');
      const bid = first(li?.navigationEndpoint, 'browseId');
      return `${cols.join(' | ')} [${vid ? 'video ' + vid : bid ? 'browse ' + bid : '?'}]`;
    });
    console.log(`\n[${input}] sekcija=${secs.length} prijedloga=${sug.length}: ${sug.join(' ; ')}`);
    for (const r of rows) console.log(`     > ${r}`);
  } catch (e) { console.log(`\n[${input}] ${e}`); }
}

async function main() {
  console.log(`klijent ${VER}`);
  for (const q of ['Oliver Dragojević Cesarica', 'Halid Bešlić Miljacka', 'Parni Valjak Jesen u meni']) await radio(q);
  for (const q of ['oliver dr', 'cesar', 'halid', 'bijelo dug', 'đurđ', 'zdravko col']) await suggestions(q);
}

main().catch((e) => { console.error(e); process.exit(1); });
