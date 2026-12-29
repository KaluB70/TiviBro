/* How the Settings home is laid out (Settings > Appearance > Settings screen): tiles side by side, space at the
   sides, and what a tile does with words too long for it.
     node tests/mock/mock_provider.js &
     npm run serve &
     node tests/soak/settings-tiles.js            SHOTS=folder also keeps pictures */
'use strict';
const { chromium } = require('playwright');
const R = require('../../scripts/demo/record.js');
const APP = process.env.APP || 'http://127.0.0.1:8078/index.html';
let fails = 0;
const ok = (n, c, x) => { console.log((c ? 'PASS ' : 'FAIL ') + n + (x !== undefined && !c ? '  ' + String(x).slice(0, 500) : '')); if (!c) fails++; };
(async () => {
  const b = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
  const page = await (await b.newContext({ viewport: { width: 1920, height: 1080 } })).newPage();
  const errs = []; page.on('pageerror', (e) => errs.push(e.message));
  await page.addInitScript(R.init({ time: R.primeTime() })[0]);
  const ev = (f, a) => page.evaluate(f, a);
  const shot = async (n) => { if (process.env.SHOTS) await page.screenshot({ path: process.env.SHOTS + '/' + n + '.png' }); };
  const home = async (set) => { await ev((o) => { Object.assign(Store.settings, o); Settings.open(); }, set || {}); await page.waitForTimeout(250); };
  // The most tiles on one line, the home's own left and right edge, and whether anything runs past it.
  const layout = () => ev(() => {
    const lines = {}, box = document.querySelector('.set-home').getBoundingClientRect(), tiles = [...document.querySelectorAll('.set-home .sh-tile')].map((e) => ({ w: e.classList.contains('wide'), r: e.getBoundingClientRect() }));
    tiles.forEach((t) => { const k = Math.round(t.r.top); lines[k] = (lines[k] || 0) + (t.w ? 2 : 1); });
    return { most: Math.max(...Object.values(lines)), left: Math.min(...tiles.map((t) => t.r.left)), right: Math.max(...tiles.map((t) => t.r.right)), box: box.right, over: document.querySelector('.set-home').scrollWidth - document.querySelector('.set-home').clientWidth };
  });
  // Long words in the tile after the selected one, as a longer language or playlist name would put there.
  const LONG = 'A very long playlist name that goes on and on, well past the end of its tile, whatever size that tile happens to be on this screen';
  const NAME = 'Playlists, accounts, sign-ins, providers, portals, servers, addresses, passwords and everything else that belongs to them';
  const lengthen = () => ev(([line, name]) => { const t = document.querySelector('.set-home .sh-tile.focus').nextSibling; t.id = 'longTile'; t.querySelector('b').textContent = name; t.querySelector('.sh-tile-hd + span').textContent = line; }, [LONG, NAME]);
  const words = () => ev(() => { const o = {}; [['name', '#longTile b'], ['line', '#longTile .sh-tile-hd + span']].forEach(([k, q]) => { const e = document.querySelector(q), r = e.getBoundingClientRect(); o[k] = { text: e.textContent, cutW: e.scrollWidth - e.clientWidth, cutH: e.scrollHeight - e.clientHeight, h: Math.round(r.height), moving: [...e.querySelectorAll('.mqi')].some((x) => /translateX/.test(x.style.transform)) }; }); o.tile = document.getElementById('longTile').offsetHeight; o.focus = document.getElementById('longTile').classList.contains('focus'); return o; });
  const focusLong = () => page.keyboard.press('ArrowRight'), leaveLong = () => page.keyboard.press('ArrowLeft');

  await page.goto(APP);
  await page.waitForFunction(() => window.Library && Library.count() > 0, null, { timeout: 60000 });
  await page.waitForTimeout(1500);
  await ev(() => Views.switchTab('settings'));

  // Tiles side by side.
  await home(); let l = await layout(); const full = l;
  ok('four side by side when nothing is chosen', l.most === 4, JSON.stringify(l)); await shot('auto');
  for (const n of [2, 3, 4, 5, 6]) {
    await home({ homeCols: n }); l = await layout();
    ok(n + ' side by side', l.most === n && l.over <= 0, JSON.stringify(l)); await shot('cols' + n);
  }
  await home({ homeCols: 3 });
  const from = await ev(() => { const f = document.querySelector('.set-home .focus').getBoundingClientRect(); return [f.left, f.top]; });
  await page.keyboard.press('ArrowRight'); await page.keyboard.press('ArrowLeft'); await page.waitForTimeout(300);
  ok('the arrows still move from tile to tile', JSON.stringify(await ev(() => { const f = document.querySelector('.set-home .focus').getBoundingClientRect(); return [f.left, f.top]; })) === JSON.stringify(from));

  // Space at the sides.
  await home({ homeCols: 0, homeSides: 'a' }); const a = await layout(); await shot('sides-a');
  await home({ homeSides: 'b' }); const m = await layout(); await shot('sides-b');
  ok('a little space at the sides', a.left > full.left + 60 && a.right < full.right - 60, JSON.stringify([full, a]));
  ok('...and more', m.left > a.left + 60 && m.right < a.right - 60, JSON.stringify([a, m]));
  ok('the same on both sides', Math.abs((m.left - full.left) - (full.right - m.right)) < 4, JSON.stringify([full, m]));
  ok('fewer side by side when there is less room', a.most === 3 && m.most === 3, a.most + ' ' + m.most);
  await home({ homeCols: 5 }); ok('a number chosen stays, with space at the sides too', (await layout()).most === 5);

  // Words too long for a tile.
  await home({ homeCols: 0, homeSides: '', homeText: 'roll' }); await lengthen(); let w = await words();
  ok('scrolling: cut off until the tile is selected', w.line.cutW > 4 && w.name.cutH > 4 && !w.line.moving && !w.name.moving, JSON.stringify(w)); const rest = w;
  await focusLong(); await page.waitForTimeout(1500); w = await words();
  ok('...then the name and the line both scroll', w.focus && w.line.moving && w.name.moving, JSON.stringify(w));
  ok('...and the tile keeps its height', w.tile === rest.tile, w.tile + ' ' + rest.tile); await shot('roll');
  await leaveLong(); await page.waitForTimeout(400); w = await words();
  ok('...and it is as before once left', !w.focus && !w.name.moving && w.name.h === rest.name.h && w.name.text === rest.name.text, JSON.stringify([rest, w]));
  await home({ homeText: 'cut' }); await lengthen(); await focusLong(); await page.waitForTimeout(1500); w = await words();
  ok('cut off: nothing scrolls on the selected tile', w.focus && w.line.cutW > 4 && !w.line.moving && !w.name.moving, JSON.stringify(w)); await shot('cut'); await leaveLong();
  await home({ homeText: 'wrap' }); await lengthen(); await focusLong(); await page.waitForTimeout(1500); w = await words();
  ok('on more lines: every word is there, and still', w.focus && w.line.cutW <= 1 && w.line.cutH <= 1 && w.name.cutW <= 1 && w.name.cutH <= 1 && !w.line.moving && !w.name.moving, JSON.stringify(w)); await shot('wrap');

  // With a channel playing in the corner: fewer side by side, clear of the picture, whatever space was chosen.
  await ev(() => { Views.switchTab('guide'); Views.startChannel(Library.channels(Library.ALL)[2], true); });
  await page.waitForFunction(() => Player.playing, null, { timeout: 30000 }); await page.waitForTimeout(800);
  await ev(() => Views.switchTab('settings')); await home({ homeCols: 0, homeSides: 'b', homeText: 'roll' }); await page.waitForTimeout(800);
  l = await layout(); const st = await ev(() => ({ pip: Views.pipOn, left: document.getElementById('stage').getBoundingClientRect().left }));
  ok('with the corner picture: three, clear of it, from the left edge', st.pip && l.most === 3 && l.right <= st.left && Math.abs(l.left - full.left) < 10, JSON.stringify([l, st])); await shot('corner');
  await ev(() => { Views.stopAll && Views.stopAll(); });

  // The rows in Settings, and the home drawn again when one changes while it is open (the phone).
  await home({ homeCols: 0, homeSides: '', homeText: 'roll' });
  const i = await ev(() => Settings.phone.page('look').rows.filter((r) => /^(Tiles side by side|Space at the sides|Long text on the tiles)$/.test(r.label)).map((r) => r.i));
  ok('Appearance has the three settings', i.length === 3, JSON.stringify(i));
  if (i.length === 3) { await ev((n) => Settings.phone.change('look', [], n, 'choice', { v: 5 }), i[0]); await page.waitForTimeout(300); }
  ok('changed from the phone, the open home follows', (await layout()).most === 6, JSON.stringify(await ev(() => Store.settings.homeCols)));
  await ev(() => { Settings.section('look'); Settings.showRow('Tiles side by side'); }); await page.waitForTimeout(400); await page.keyboard.press('ArrowRight'); await page.waitForTimeout(400); await shot('rows');
  ok('no page errors', !errs.length, errs.join(' | '));
  await b.close();
  console.log(fails ? fails + ' failures' : 'all settings tiles checks passed');
  process.exit(fails ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(1); });
