/* A TV that plays, for the phone app on an emulator (tests/android/one-connection.sh): TiviBro's side of the helper
   (relay_dev.js, 127.0.0.1:47811) with a real stream from the mock provider at PROVIDER.  It plays while the file FLAG is
   there, started when that was made, as with its remote; the phone's "stop" (app/js/oneconn.js) takes the file away.
     PROVIDER=http://127.0.0.1:8087 FLAG=/tmp/tv-on node tests/mock/other_tv.js */
'use strict';
const fs = require('fs'), http = require('http');
const H = 'http://127.0.0.1:47811', P = process.env.PROVIDER, FLAG = process.env.FLAG;
const post = (u, b) => fetch(H + u, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(b) });
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
// The app's own key (oneconn.js keyOf, util.js hash: plain multiplication, which rounds, so not Math.imul).
const hash = (s) => { let h = 0x811c9dc5; for (const c of s) { h ^= c.charCodeAt(0); h = (h * 0x01000193) >>> 0; } return h.toString(36); };
const KEY = 'x|demo|' + hash('demo');
const since = () => { try { return fs.statSync(FLAG).mtimeMs; } catch (e) { return 0; } };
let req = null, flowing = false;
function let_go() { if (req) req.destroy(); req = null; flowing = false; }
async function stream(id) {
  for (;;) {
    if (since() && !req) {
      const r = req = http.get(P + '/live/demo/demo/' + id + '.ts', (res) => {
        if (res.statusCode !== 200) { console.log('tv: refused ' + res.statusCode); res.resume(); req = null; return; }
        flowing = true; console.log('tv: playing'); res.resume(); res.on('close', () => { if (req === r) { req = null; flowing = false; } });
      });
      r.on('error', () => { if (req === r) req = null; });
    }
    if (!since() && req) let_go();
    await wait(1000);
  }
}
async function conn(a) {
  if (a.op !== 'stop') { const t = since(); return { on: t ? 1 : 0, key: t ? KEY : '', max: 1, age: t ? Date.now() - t : 0, rec: [], wants: [] }; }
  if (!since() || a.key !== KEY) return { stopped: 0, free: 1 };
  fs.unlinkSync(FLAG); let_go(); await wait(500);
  console.log('tv: stopped for ' + a.by);
  return { stopped: 1, free: 1 };
}
(async () => {
  const l = await fetch(P + '/player_api.php?username=demo&password=demo&action=get_live_streams').then((r) => r.json());
  stream(l[0].stream_id);
  for (let seq = 0; ;) {
    try {
      const j = await fetch(H + '/companion/next?since=' + seq).then((r) => r.json());
      seq = Math.max(seq, j.seq || 0);
      for (const c of j.cmds) { seq = Math.max(seq, c.id); if (c.type === 'ask') await post('/companion/answer', c.what === 'conn' ? { id: c.id, ok: true, data: await conn(c.args) } : c.what === 'playlist' ? { id: c.id, ok: true, data: { msg: 'Added' } } : { id: c.id, ok: false, error: 'no' }); }
    } catch (e) { await wait(1000); }
  }
})();
