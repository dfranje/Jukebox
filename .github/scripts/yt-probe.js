// Dijagnostika podataka s YouTube Musica (InnerTube, kao aplikacija):
//  - koje države imaju ljestvice i što ljestvica stvarno vrati
//  - kako se po imenu pronalaze ex-YU izvođači
// Pokretanje: node yt-probe.js > out.txt   (Node 20+, bez dodatnih paketa)

const d = new Date(Date.now() - 3 * 864e5);
const VER = `1.${d.toISOString().slice(0, 10).replace(/-/g, '')}.01.00`;
const P_ARTISTS = 'EgWKAQIgAWoMEA4QChADEAQQCRAF';
const P_FEATURED_PL = 'EgeKAQQoADgBagwQDhAKEAMQBBAJEAU%3D';

async function call(endpoint, body, gl = 'HR') {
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
    body: JSON.stringify({ context: { client: { clientName: 'WEB_REMIX', clientVersion: VER, hl: 'en', gl } }, ...body }),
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

function itemTitle(it) {
  const two = it.musicTwoRowItemRenderer;
  if (two) return `${text(two.title)} | ${text(two.subtitle)}`;
  const li = it.musicResponsiveListItemRenderer;
  if (li) return (li.flexColumns || []).map((c) => text(c.musicResponsiveListItemFlexColumnRenderer?.text)).join(' | ');
  return Object.keys(it)[0];
}

function dumpShelves(json) {
  const out = [];
  for (const sh of walk(json, 'musicCarouselShelfRenderer')) {
    const title = text(sh.header?.musicCarouselShelfBasicHeaderRenderer?.title);
    out.push(`  [${title}] (${(sh.contents || []).length})`);
    for (const it of (sh.contents || []).slice(0, 25)) out.push(`     - ${itemTitle(it)}`);
  }
  for (const sh of walk(json, 'musicShelfRenderer')) {
    out.push(`  [shelf ${text(sh.title)}] (${(sh.contents || []).length})`);
    for (const it of (sh.contents || []).slice(0, 10)) out.push(`     - ${itemTitle(it)}`);
  }
  return out.join('\n');
}

const norm = (s) => s.normalize('NFD').replace(/[̀-ͯ]/g, '').replace(/đ/gi, 'd').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();

const NAMES = (process.env.NAMES || '').split('\n').map((s) => s.trim()).filter(Boolean);

(async () => {
  // ---- ljestvice
  for (const c of ['HR', 'RS', 'BA', 'SI', 'ME', 'MK', 'AT', 'ZZ']) {
    console.log(`\n===== charts ${c}`);
    try {
      const j = await call('browse', { browseId: 'FEmusic_charts', formData: { selectedValues: [c] } });
      const sel = [...walk(j, 'musicSortFilterButtonRenderer')].map((m) => text(m.title));
      console.log('  odabrano:', JSON.stringify(sel));
      if (c === 'HR') {
        const opts = [...walk(j, 'musicFormBooleanChoice')].map((m) => `${m.opaqueToken}`);
        console.log('  opcije:', opts.join(' '));
      }
      console.log(dumpShelves(j));
    } catch (e) { console.log('  GREŠKA', e.message); }
  }

  // ---- izvođači po imenu
  console.log('\n===== izvođači po imenu');
  for (const n of NAMES) {
    try {
      const j = await call('search', { query: n, params: P_ARTISTS });
      const items = [];
      for (const li of walk(j, 'musicResponsiveListItemRenderer')) {
        const cols = (li.flexColumns || []).map((c) => text(c.musicResponsiveListItemFlexColumnRenderer?.text));
        const id = li.navigationEndpoint?.browseEndpoint?.browseId || '';
        items.push({ name: cols[0], sub: cols.slice(1).join(' '), id });
      }
      const top = items[0];
      const ok = top && norm(top.name) === norm(n);
      console.log(`${ok ? 'OK ' : 'XX '} ${n}  =>  ${items.slice(0, 3).map((i) => `${i.name} (${i.sub}) ${i.id}`).join('  ||  ')}`);
    } catch (e) { console.log(`ERR ${n} ${e.message}`); }
  }

  // ---- playliste za domaću glazbu
  for (const q of ['hrvatski hitovi', 'ex yu hitovi', 'balkan hits', 'domaći hitovi 2026']) {
    console.log(`\n===== playliste: ${q}`);
    try {
      const j = await call('search', { query: q, params: P_FEATURED_PL });
      for (const li of [...walk(j, 'musicResponsiveListItemRenderer')].slice(0, 8)) {
        const cols = (li.flexColumns || []).map((c) => text(c.musicResponsiveListItemFlexColumnRenderer?.text));
        console.log('   -', cols.join(' | '), li.navigationEndpoint?.browseEndpoint?.browseId || '');
      }
    } catch (e) { console.log('  GREŠKA', e.message); }
  }
})();
