/* One connection between devices (app/js/oneconn.js): which login plays here and since when, and letting it go.
     node tests/unit/oneconn.test.js */
'use strict';
const assert = require('assert'), fs = require('fs'), path = require('path'), vm = require('vm');

function device(o) {
  const c = { console, JSON, Promise, Math, Date: { now: () => c.now }, String, Object, Array, RegExp, decodeURIComponent, encodeURIComponent, now: 1000000,
    setInterval: (f) => { c.tick = f; }, setTimeout: (f, ms) => { c.now += ms; Promise.resolve().then(f); }, polls: 0, stops: 0, toasts: [],
    document: { hidden: false, addEventListener: (n, f) => { c.shown = f; } },
    Platform: { phone: !!o.phone }, Log: { info() {}, warn() {} }, I18n: { t: (s, v) => s.replace('{x}', v && v.x) },
    U: { hash: (s) => 'h' + s.length + s.charAt(0), toast: (m) => c.toasts.push(m),
      getJSON: () => { c.polls++; return Promise.resolve({ user_info: { max_connections: '1', active_cons: String((o.active || [0])[Math.min(c.polls - 1, (o.active || [0]).length - 1)]) } }); } },
    Store: { settings: { playlists: o.lists }, plOf: (ch) => o.lists.filter((p) => p.id === ch.p)[0] || o.lists[0] },
    Library: { find: (k) => (o.chans || []).filter((x) => x.k === k)[0], maxConn: (id) => (o.max || {})[id] || 0 },
    Record: { recs: o.recs || [] }, Source: { api: () => 'http://p/player_api.php' },
    Views: { mode: 'live', playing: null, vodMeta: null, stopAll() { c.stops++; this.playing = null; this.vodMeta = null; this.mode = 'live'; } } };
  vm.createContext(c);
  vm.runInContext(fs.readFileSync(path.join(__dirname, '../../app/js/oneconn.js'), 'utf8') + '\nthis.O = OneConn;', c);
  return c;
}
const X = { id: 'a', type: 'xtream', server: 'http://one.example', user: 'ann', pass: 'secret' };
const M = { id: 'b', type: 'm3u', m3u: 'http://two.example/get.php?username=ann&password=secret&type=m3u_plus' };
const news = { k: 'n1', p: 'a' };

(async () => {
  let d = device({ lists: [X, M, { id: 'c', type: 'm3u', m3u: 'http://free.example/list.m3u' }], chans: [news], max: { a: 1 } });
  assert.strictEqual(d.O.keyOf(X), d.O.keyOf(M), 'the same login at another address, as an M3U link');
  assert.strictEqual(d.O.keyOf({ type: 'm3u', m3u: 'http://free.example/list.m3u' }), '', 'a list without a login');
  assert.ok(d.O.keyOf(X).indexOf('secret') < 0, 'no password in the key');

  assert.strictEqual((await d.O.ask({})).on, 0, 'nothing plays');
  d.Views.playing = news; d.tick(); d.now += 5000;
  let u = await d.O.ask({ k: 'n1' });
  assert.deepStrictEqual([u.on, u.max, u.age], [1, 1, 5000]);
  assert.strictEqual(JSON.stringify(u.wants), JSON.stringify([{ key: d.O.keyOf(X), max: 1 }]));

  assert.strictEqual((await d.O.ask({ op: 'stop', key: 'x|other|h' })).stopped, 0, 'another login is left alone');
  assert.strictEqual(d.stops, 0);
  const s = await d.O.ask({ op: 'stop', key: d.O.keyOf(X), by: 'Pixel' });
  assert.deepStrictEqual([s.stopped, s.free, d.stops], [1, 1, 1]);
  assert.ok(/Pixel/.test(d.toasts[0]));

  d = device({ lists: [X], chans: [news], max: { a: 1 }, active: [1, 1, 0] });
  d.Views.playing = news; d.tick();
  await d.O.ask({ op: 'stop', key: d.O.keyOf(X) });
  assert.strictEqual(d.polls, 3, 'asks the provider until it no longer counts the stream');

  d = device({ lists: [X], chans: [news], max: { a: 1 }, active: [1] });
  d.Views.playing = news; d.tick(); const t0 = d.now;
  assert.strictEqual((await d.O.ask({ op: 'stop', key: d.O.keyOf(X) })).free, 0, 'a provider that never says so');
  assert.ok(d.now - t0 <= 6000, 'is not waited for longer than that');

  d = device({ lists: [X], max: { a: 1 } });
  d.Views.mode = 'vod'; d.Views.vodMeta = { id: 'm', local: true }; d.tick();
  assert.strictEqual((await d.O.ask({})).key, '', 'your own media uses no login');
  d.Views.vodMeta = { id: 'm2', provider: true, p: 'a' }; d.tick();
  assert.strictEqual((await d.O.ask({})).key, d.O.keyOf(X), 'a provider\'s movie does');

  d = device({ lists: [X], chans: [news], max: { a: 1 }, recs: [{ status: 'recording', key: 'n1' }] });
  assert.strictEqual((await d.O.ask({})).rec[0], d.O.keyOf(X), 'a recording is told');

  for (const phone of [false, true]) {
    d = device({ lists: [X], chans: [news], phone });
    d.Views.playing = news; d.tick(); d.now += 60000;
    d.document.hidden = true; d.shown();
    assert.strictEqual((await d.O.ask({})).on, phone ? 1 : 0, 'a hidden TV page has let its stream go');
    d.document.hidden = false; d.shown();
    assert.strictEqual((await d.O.ask({})).age, phone ? 60000 : 0, 'back on a TV counts as a new start, on a phone not');
  }
  console.log('all one connection checks passed');
})().catch((e) => { console.error(e); process.exit(1); });
