/* A login that allows one connection, used on another device too (app/js/oneconn.js): a phone asks which login plays
   here, and has it let go so the provider doesn't refuse the other device.
     MOCK_ONE_REQUEST=1 MOCK_ONE_CODE=458 node tests/mock/mock_provider.js &
     npm run serve &
     node tests/soak/one-connection.js */
'use strict';
const { chromium } = require('playwright');
const R = require('../../scripts/demo/record.js'), C = require('../../scripts/companion/tb-phone.js');
const APP = process.env.APP || 'http://127.0.0.1:8078/index.html', H = 'http://127.0.0.1:47811', P = 'http://127.0.0.1:8077';
let fails = 0;
const ok = (n, c, x) => { console.log((c ? 'PASS ' : 'FAIL ') + n + (x !== undefined && !c ? '  ' + JSON.stringify(x).slice(0, 400) : '')); if (!c) fails++; };
const ctl = (u, b) => fetch(H + u, { method: b ? 'POST' : 'GET', headers: b ? { 'Content-Type': 'application/json' } : {}, body: b ? JSON.stringify(b) : undefined }).then((r) => r.json());
const used = () => fetch(P + '/player_api.php?username=demo&password=demo').then((r) => r.json()).then((j) => +j.user_info.active_cons);

(async () => {
  let s = await ctl('/companion/status');
  for (const p of s.phones) await ctl('/companion/forget', { id: p.id });
  await ctl('/companion/set', { on: true });
  s = await ctl('/companion/pair', { open: true });
  const cred = await C.pair({ host: '127.0.0.1', port: s.port }, s.pairing.code, { name: 'Pixel' });
  const conn = (a) => C.ask(cred, 'conn', a, { seal: true }).then((r) => r.data);
  const b = await chromium.launch({ args: ['--autoplay-policy=no-user-gesture-required'] });
  const page = await (await b.newContext({ viewport: { width: 1920, height: 1080 } })).newPage();
  const errs = []; page.on('pageerror', (e) => errs.push(e.message));
  await page.addInitScript(R.init({ time: Date.now(), settings: { playlists: [Object.assign({}, R.SETTINGS.playlists[0], { plRefresh: -1 })] } })[0]);
  await page.goto(APP);
  await page.waitForFunction(() => window.Library && Library.count() > 0 && Library.maxConn(Store.settings.active) === 1, null, { timeout: 60000 });
  await page.waitForTimeout(3000);
  const k = await page.evaluate(() => Library.channels(Library.ALL).filter((c) => /^US\| /.test(c.n))[0].k);
  const play = () => page.evaluate((x) => { Views.switchTab('live'); Views.startChannel(Library.find(x), false, Views.goFull); }, k).then(() => page.waitForFunction(() => { const v = document.querySelector('video'); return v && v.currentTime > 0.5; }, null, { timeout: 20000 }));

  let u = await conn({ k });
  ok('nothing plays: said so, with the login the channel would use', !u.on && u.wants.length === 1 && u.wants[0].max === 1, u);
  await play(); u = await conn({});
  ok('a channel plays: its login, and that it allows one', u.on === 1 && u.max === 1 && u.key && u.age < 60000, u);
  ok('no password in it', u.key.split('|')[2] !== 'demo', u);
  ok('the provider counts one stream', await used() === 1, await used());
  const no = await conn({ op: 'stop', key: 'x|someone|else' });
  ok('another login\'s device doesn\'t stop it', !no.stopped && (await conn({})).on === 1, no);
  await page.evaluate(() => { window.__touch = 0; const t = Awake.touch; Awake.touch = function () { window.__touch++; return t.apply(this, arguments); }; });
  await conn({}); await conn({});
  ok('looking doesn\'t keep the screensaver away', await page.evaluate(() => window.__touch) === 0);
  const r = await conn({ op: 'stop', key: u.key, by: 'Pixel' });
  ok('it lets go for the phone', r.stopped === 1 && r.free === 1, r);
  ok('...and only answers once the provider has let the stream go', await used() === 0, await used());
  const next = await fetch(P + '/live/demo/demo/' + String(k).replace(/\D/g, '') + '.ts').catch((e) => e);
  ok('...so the other device isn\'t refused', next.status !== 458, next.status);
  if (next.body) await next.body.cancel();
  const said = await page.evaluate(() => (document.getElementById('toast') || {}).innerText || '');
  ok('the TV says why', /Pixel/.test(said), said);
  ok('the full screen is left, its banner too', await page.evaluate(() => !Views.full && document.getElementById('osd').classList.contains('hidden')));
  await page.screenshot({ path: process.env.SHOT || '/tmp/one-connection.png' });
  ok('nothing plays on it any more', !(await conn({})).on && await page.evaluate(() => !Views.playing));
  ok('no page errors', !errs.length, errs);
  await b.close();
  console.log(fails ? fails + ' FAILED' : 'all one connection checks passed');
  process.exit(fails ? 1 : 0);
})().catch((e) => { console.error(e); process.exit(1); });
