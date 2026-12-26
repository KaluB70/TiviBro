/* Darts in Sports: which guide titles are darts, one card per broadcast, and its channels, time and reminder. */
'use strict';
process.env.TZ = 'UTC';
let fail = 0;
const ok = (name, cond, got) => { if (!cond) { fail++; console.log('FAIL ' + name + (got === undefined ? '' : '  got ' + JSON.stringify(got))); } };
const MIN = 60000, H = 60 * MIN, T0 = Date.parse('2026-12-27T19:20:00Z');
const realNow = Date.now; let now = T0; Date.now = () => now;

const chans = ['UK| Sky Sports Darts', 'FI| Viaplay Urheilu', 'DE| Sport1', 'NL| Viaplay TV', 'XX| Hidden Sports', 'US| News'].map((n, i) => ({ k: 'c' + i, n, g: 'g' + i, num: i + 1 }));
const guide = {
  c0: [{ s: T0 - 3 * H, e: T0 - H, t: 'Live: World Darts Championship' }, { s: T0 - 20 * MIN, e: T0 + 3 * H, t: 'Live: World Darts Championship' }, { s: T0 + 5 * H, e: T0 + 6 * H, t: 'World Darts Championship Highlights' }],
  c1: [{ s: T0 - 10 * MIN, e: T0 + 3 * H, t: 'Darts: MM-kisat, 3. kierros' }, { s: T0 + 20 * H, e: T0 + 23 * H, t: 'Darts: MM-kisat (uusinta)' }],
  c2: [{ s: T0 - 5 * MIN, e: T0 + 2 * H, t: 'Darts live: Die WM in London' }, { s: T0 + 24 * H, e: T0 + 27 * H, t: 'Darts: Premier League' }],
  c3: [{ s: T0 + 24 * H, e: T0 + 27 * H, t: 'Darts: WK, vierde ronde' }, { s: T0 + 30 * H, e: T0 + 31 * H, t: 'Darts: WK', rp: 1 }],
  c4: [{ s: T0 + 48 * H, e: T0 + 50 * H, t: 'PDC World Matchplay' }],
  c5: [{ s: T0 - 10 * MIN, e: T0 + H, t: 'Dodge Dart: the story' }]
};
const saved = [];
let updated = () => {}, passes = 0;
global.Store = { settings: { sportsLeagues: ['darts'] }, edits: { hiddenChannels: {}, hiddenGroups: { g4: 1 }, reminders: saved }, saveSettings() {}, saveEdits() {} };
global.Library = { data: { channels: chans }, find: k => chans.find(c => c.k === k), name: c => c.n, isFav: k => k === 'c1' };
global.Epg = { onUpdate: f => { updated = f; }, search: () => [], epgId: c => c.k,
  during(from, to, cb) { passes++; Object.keys(guide).forEach(k => guide[k].forEach(p => { if (p.e > from && p.s < to) cb(k, p); })); } };
global.fetch = () => { throw new Error('darts must ask nobody outside'); };
const Sports = require('../../app/js/sports.js');

['Live: PDC World Darts Championship', 'Darts: MM-kisat', 'Dart: Mistrzostwa Świata', 'VM i dart', 'Dart Dünya Şampiyonası', 'Tikanheitto: SM-finaali', 'Freccette: Mondiali', 'Fléchettes : Championnat du monde', 'Pikado: Svjetsko prvenstvo', 'Дартс. Чемпионат мира', 'Dardos: Campeonato del Mundo', 'डार्ट्स विश्व चैंपियनशिप', 'Premier League Darts']
  .forEach(t => ok('darts: ' + t, Sports._dartsText(t)));
['Dodge Dart: the story', 'Poison Dart Frogs', 'Joe Dart in Concert', 'World Darts Championship Highlights', 'Darts: MM-kisat (uusinta)', 'Darts WM: Zusammenfassung', 'Dart: skrót dnia', 'VM i dart: Høydepunkter', 'Дартс. Обзор', 'Premier League: Arsenal v Leeds', '']
  .forEach(t => ok('not darts: ' + t, !Sports._dartsText(t)));
const kind = t => Sports._dartsKind(Sports._dartsText(t));
ok('the same tournament in several languages', ['World Darts Championship', 'Darts: MM-kisat', 'Darts WM', 'Darts: WK', 'Dart: Mistrzostwa Świata', 'Дартс. Чемпионат мира'].every(t => kind(t) === 'world'));
ok('other tournaments aren\'t the world championship', kind('Darts: World Matchplay') === 'matchplay' && kind('World Cup of Darts') === 'cup' && kind('Darts: Premier League') === 'premier');

(async () => {
  await Sports.refresh();
  const rows = Sports.rows(), row = rows[0], g = row && row.items;
  ok('one row, Darts, from the guide', rows.length === 1 && row.id === 'lg:darts' && row.title === 'Darts' && row.sub === 'From your guide', rows);
  ok('on now, two tomorrow at the same time, and one only in a hidden group', g.length === 4 && g.map(x => x.state).join() === 'in,pre,pre,pre', g.map(x => x.name));
  const cs = Sports.channels(g[0]);
  ok('one card for the evening on three channels, the Favorite first, named as it names it', cs.length === 3 && cs[0].c.k === 'c1' && g[0].name === 'Darts: MM-kisat, 3. kierros', cs.map(x => x.c.k));
  ok('the ended session, repeats and highlights are left out', !g.some(x => x.s < T0 - H || /Highlights|uusinta/.test(x.name)) && !g.some(x => x.s === T0 + 30 * H));
  ok('different tournaments at one time are two cards', g[1].s === g[2].s && g[1].id !== g[2].id && Sports.channels(g[1]).length === 1);
  ok('in a hidden group: marked', Sports.channels(g[3])[0].hid === true);
  ok('found by its id', Sports.byId(g[1].id) === g[1] && Sports.byId('darts:1') === null);
  ok('its day', Sports.day('darts', 0).length === 1 && Sports.day('darts', 1).length === 2);
  ok('no live score claimed: not in Live now, no game page read', !rows.some(r => r.id === 'live') && await Sports.summary(g[0]) === null);
  ok('a reminder for the broadcast\'s own times', Sports.remind(g[1], Sports.channels(g[1])[0].c) === true && saved[0].s === T0 + 24 * H && saved[0].e === T0 + 27 * H && saved[0].t === g[1].name, saved);
  ok('none for one that is on', Sports.remind(g[0], cs[0].c) === null);
  ok('the guide is looked through once', passes === 1, passes);
  // The evening ends; the guide brings another.
  now = T0 + 4 * H;
  ok('over: gone', !Sports.rows()[0].items.some(x => x.id === g[0].id));
  guide.c2.push({ s: now + H, e: now + 2 * H, t: 'Darts: European Tour' }); updated();
  ok('a guide update is seen', Sports.rows()[0].items.some(x => x.name === 'Darts: European Tour') && passes === 2, passes);
  // HD and 4K with one guide listing: both are offered.
  const pass = (ms) => { now += ms || 20000; updated(); return Sports.all().filter(x => x.lg === 'darts'); };
  chans.push({ k: 'c6', n: 'DE| Sport1 4K', g: 'g2', num: 7, of: 'c2' }); Epg.keyOf = c => c.of || c.k;
  const tour = pass().find(x => x.name === 'Darts: European Tour');
  ok('channels sharing one guide listing are all offered', Sports.channels(tour).map(x => x.c.k).sort().join() === 'c2,c6', Sports.channels(tour).map(x => x.c.k));
  /* Ids: the first listing of a broadcast ends, or the guide moves it, and the page open on it still finds it; two
     tournaments starting together keep theirs when the first is over. */
  const A = now + 10 * H;
  guide.c0 = [{ s: A, e: A + H, t: 'World Darts Championship' }, { s: A + 40 * H, e: A + 41 * H, t: 'Darts: Premier League' }]; guide.c1 = [{ s: A + 10 * MIN, e: A + 4 * H, t: 'Darts: MM-kisat' }]; guide.c2 = [{ s: A, e: A + 3 * H, t: 'Darts: World Matchplay' }]; guide.c3 = [];
  const at = (k) => Sports.all().filter(x => x.lg === 'darts').find(x => Sports.channels(x).some(y => y.c.k === k));
  pass(); const world = at('c1').id, match = at('c2').id;
  ok('two tournaments at once have an id each', world !== match, [world, match]);
  now = A + 2 * H; pass();
  ok('the id stays when the first channel is done', at('c1').id === world && at('c2').id === match && Sports.byId(world).name === 'Darts: MM-kisat', [world, at('c1').id, match, at('c2').id]);
  guide.c1[0] = { s: A + 25 * MIN, e: A + 4 * H, t: 'Darts: MM-kisat' }; pass();
  ok('and when the guide moves it a little', at('c1').id === world, [world, at('c1').id]);
  const c1 = guide.c1; guide.c1 = []; pass(); ok('gone from the guide: no page', Sports.byId(world) === null); guide.c1 = c1; pass();
  ok('back in it: the same one', at('c1').id === world, [world, at('c1').id]);
  now = A + 5 * H; pass();
  ok('over: its id finds nothing, nor another broadcast', Sports.byId(world) === null && Sports.byId(match) === null);
  Store.settings.sportsLeagues = ['nfl'];
  ok('hidden with Blue: no darts', !Sports.all().some(x => x.lg === 'darts'));
  Date.now = realNow;
  console.log(fail ? fail + ' failures' : 'all sports darts tests passed');
  process.exit(fail ? 1 : 0);
})();
