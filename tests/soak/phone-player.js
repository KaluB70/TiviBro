/* The phone's own player (Watch on this phone, android/tv PhoneEngine): its play and pause button, a movie that loads
   slowly, and which rewind buttons a channel gets.  The box's player is a stand-in the test moves (window.__box).
     npm run serve &
     node tests/soak/phone-player.js */
'use strict';
const { chromium } = require('playwright');
const R = require('../../scripts/demo/record.js');
const APP = process.env.APP || 'http://127.0.0.1:8078/index.html';
let fails = 0;
const ok = (n, c, x) => { console.log((c ? 'PASS ' : 'FAIL ') + n + (x !== undefined && !c ? '  ' + String(x).slice(0, 500) : '')); if (!c) fails++; };
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

(async () => {
  const b = await chromium.launch();
  const page = await (await b.newContext({ viewport: { width: 1920, height: 1080 } })).newPage();
  await page.addInitScript(R.init({ time: Date.now() })[0]);
  await page.goto(APP);
  await page.waitForFunction(() => window.Library && Library.count() > 0, null, { timeout: 60000 });
  await page.evaluate(() => {
    Platform.phone = true; Store.settings.boxPlayer = true;
    const B = window.__b = { opens: 0, pauses: 0, plays: 0, run: true };
    const none = () => {};
    Platform.box = { open: () => { B.opens++; window.__box = { state: 'ready', want: true, playing: true, pos: 0, dur: 600, buf: 20, w: 960, h: 540, audio: [] }; },
      play: () => { B.plays++; if (window.__box) window.__box.want = true; }, pause: () => { B.pauses++; if (window.__box) window.__box.want = false; },
      seek: (s) => { if (window.__box) { window.__box.pos = s; window.__box.buf = s + 20; } }, stop: () => { window.__box = null; },
      rate: none, volume: none, audio: none, text: none, sound: none, rect: none, caps: () => ({}), state: () => JSON.stringify(window.__box || { state: 'idle' }) };
    // It plays while it has something: a tenth of a second at a time.  run false: nothing more arrives.
    setInterval(() => { const x = window.__box; if (!x) return; if (B.run) x.buf = Math.max(x.buf, x.pos + 20);
      const dry = x.buf - x.pos < 0.15; x.state = dry ? 'buffering' : 'ready'; x.playing = x.want && !dry; if (x.playing) x.pos += 0.1; }, 100);
  });
  const movie = () => page.evaluate(() => { Views.playVod({ id: 'x1', title: 'A movie' }, 'http://127.0.0.1:8077/movie/demo/demo/1.mp4', 0); });
  const now = () => page.evaluate(() => ({ brief: JSON.parse(Phone.brief()), box: window.__box, b: Object.assign({}, window.__b) }));
  const go = (on) => page.evaluate((x) => Views.phonePlay(x), on);
  // Its provider answers after 19 seconds: one connection, asked once.
  await page.evaluate(() => { __b.plans = []; const was = Convert.plan; Convert.plan = (o) => { __b.plans.push(JSON.parse(JSON.stringify(o))); return was(o); }; Convert.on = () => true;
    const o = Platform.box.open; Platform.box.open = () => { __b.opens++; window.__box = { state: 'buffering', want: true, playing: false, pos: 0, dur: -1, buf: 0, w: 0, h: 0, audio: [] }; __b.slow = true; }; __b.normal = o; });
  await movie(); await sleep(1000);
  ok('a movie opens at once, its sound not read first', await page.evaluate(() => __b.opens === 1 && !__b.plans.length), JSON.stringify(await now()));
  await sleep(18000);
  ok('...and a slow provider gets its time', await page.evaluate(() => __b.opens === 1), JSON.stringify(await now()));
  await page.evaluate(() => { Platform.box.open = __b.normal; Object.assign(__box, { dur: 600, buf: 20, w: 960, h: 540 }); });
  await sleep(1500);
  await page.evaluate(() => { __box.audio = [{ id: '1:0', codec: 'audio/vnd.dts', ch: 6, on: true, ok: false }]; }); await sleep(1200);
  ok('sound the phone can\'t play goes to the converter then', await page.evaluate(() => __b.plans.length === 1 && __b.plans[0].media.audio[0] === 'dts'), JSON.stringify(await page.evaluate(() => __b.plans)));
  await page.evaluate(() => Views.stopAll()); await sleep(300);
  await page.evaluate(() => { __b.opens = 0; __b.pauses = 0; });
  await movie(); await sleep(3500);
  let s = await now();
  ok('a movie plays', s.box && s.box.playing && s.brief.on && !s.brief.paused, JSON.stringify(s));

  // Asked for by name, so a second tap, or one that comes late, never does the opposite.
  await go(false); await go(false); await sleep(600); s = await now();
  ok('pause pauses, also asked twice', !s.box.want && s.brief.paused === 1, JSON.stringify(s));
  await go(true); await go(true); await sleep(600); s = await now();
  ok('play plays, also asked twice', s.box.want && !s.brief.paused, JSON.stringify(s));

  // Nothing arrives for seven seconds: the box's player waits by itself, and goes on with the same connection.
  const before = await now();
  await page.evaluate(() => { __b.run = false; __box.buf = __box.pos + 0.2; }); await sleep(7000); s = await now();
  ok('a movie that runs dry isn\'t paused or opened again', s.b.pauses === before.b.pauses && s.b.opens === before.b.opens && !s.brief.paused, JSON.stringify(s));
  await go(false); await page.evaluate(() => { __b.run = true; }); await sleep(3000); s = await now();
  ok('paused while it loads, it stays paused when the data comes', !s.box.want && s.brief.paused === 1, JSON.stringify(s));
  await go(true); await sleep(800); s = await now();
  ok('...and play goes on', s.box.playing, JSON.stringify(s));
  // Half a cushion, still loading: not a frozen picture.
  const half = await now();
  await page.evaluate(() => { __b.half = setInterval(() => { if (__box) { __box.state = 'buffering'; __box.playing = false; __box.pos = __b.at || (__b.at = __box.pos); __box.buf = __box.pos + 2; } }, 20); });
  await sleep(6000); s = await now();
  await page.evaluate(() => clearInterval(__b.half));
  ok('a cushion being built isn\'t taken for a frozen picture', s.b.opens === half.b.opens, JSON.stringify(s.b));
  // Nothing at all for long: then it is opened again.
  await page.evaluate(() => { __b.run = false; __box.buf = __box.pos + 0.2; }); await sleep(26000); s = await now();
  ok('with nothing for 20 seconds the movie is opened again', s.b.opens > half.b.opens, JSON.stringify(s.b));
  await page.evaluate(() => { __b.run = true; }); await sleep(1500);
  await page.evaluate(() => Views.stopAll()); await sleep(300);

  // Channels: the rewind buttons only where there is something to go back to.
  const chan = (arch) => page.evaluate(async (a) => {
    const c = Library.channels(Library.ALL).find((x) => { const n = Epg.nowNext(x); return n && n.now && n.now.s < Date.now() - 120000; }) || Library.channels(Library.ALL)[0];
    c.arch = a; Views.startChannel(c, false); await new Promise((r) => setTimeout(r, 2500));
    return { t: Views.phoneTime(), items: Views.quickPhone({}).items.map((i) => i.id) };
  }, arch);
  let c = await chan(0);
  ok('a channel without catch-up: no rewind, no from the start', !(c.t && c.t.seek) && c.items.indexOf('pause') < 0 && c.items.indexOf('start') < 0, JSON.stringify(c));
  await page.evaluate(() => Views.stopAll()); await sleep(300);
  c = await chan(3);
  ok('a channel with catch-up has them', c.items.indexOf('pause') >= 0 && (!c.t || c.t.k !== 'live' || c.t.seek === 1), JSON.stringify(c));
  await page.evaluate(() => { Platform.phone = false; });
  ok('a TV keeps its Rewind button (live pause)', await page.evaluate(() => { Views.playing.arch = 0; return Views.quickPhone({}).items.some((i) => i.id === 'pause'); }));
  await b.close();
  console.log(fails ? fails + ' FAILED' : 'all phone player checks passed');
  process.exit(fails ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(1); });
