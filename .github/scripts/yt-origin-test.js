// Provjera YouTube IFrame playera u običnom Chromiumu s različitim "origin" adresama.
// Pokazuje je li problem u adresi playera ili u IP adresi poslužitelja.
const { chromium } = require('playwright');
const fs = require('fs');
const path = require('path');
const html = fs.readFileSync(path.join(process.env.GITHUB_WORKSPACE || '.', 'app/src/main/assets/yt_player.html'), 'utf8');
const outDir = process.env.OUT_DIR || '.';
const videos = ['jNQXAC9IVRw', 'lFQdcPTTzSg'];
const origins = process.argv.slice(2);
(async () => {
  const browser = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
  let n = 0;
  for (const origin of origins) {
    for (const vid of videos) {
      n++;
      const ctx = await browser.newContext({ viewport: { width: 1000, height: 600 } });
      const page = await ctx.newPage();
      const events = [];
      await page.exposeFunction('__ev', (t, p) => events.push(t + ' ' + p));
      await page.addInitScript(() => { window.Android = { onEvent: (t, p) => window.__ev(t, p) }; });
      const url = origin.replace(/\/$/, '') + '/player.html';
      await page.route(url, r => r.fulfill({ status: 200, contentType: 'text/html', body: html }));
      let text = '';
      try {
        await page.goto(url, { timeout: 30000 });
        await page.waitForFunction(() => window.ready && window.ready[0], null, { timeout: 30000 });
        await page.evaluate(v => jbLoad(0, v, 0, 100), vid);
        await page.waitForTimeout(15000);
        const f = page.frames().find(fr => fr.url().includes('/embed/'));
        if (f) text = (await f.locator('body').innerText().catch(() => '')).replace(/\s+/g, ' ').slice(0, 300);
        await page.screenshot({ path: path.join(outDir, `yt-test-${n}.png`) });
      } catch (e) { events.push('EXC ' + e.message.split('\n')[0]); }
      const ticks = events.filter(e => e.startsWith('tick') && e.includes('"slot":0'));
      console.log(`=== [${n}] origin=${origin} video=${vid}`);
      console.log(events.filter(e => !e.startsWith('tick')).slice(0, 8).join('\n'));
      console.log('zadnji tick: ' + (ticks[ticks.length - 1] || 'nema'));
      console.log('tekst playera: ' + text);
      await ctx.close();
    }
  }
  await browser.close();
})();
