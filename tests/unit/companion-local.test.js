/* TiviBro on a phone (service/companion.js local, app/js/platform.js phone): the helper's connection for the phone app
   is always on there, answers only the phone itself (127.0.0.1) and isn't found by others on the network; a TV or box
   keeps answering the whole network.  And the hidden page knows it is one.
     node tests/unit/companion-local.test.js */
'use strict';
const assert = require('assert'), fs = require('fs'), os = require('os'), path = require('path'), vm = require('vm'), http = require('http'), dgram = require('dgram');
const Companion = require('../../service/companion.js');

// A companion made with these options, its server's address and whether it opened a discovery socket.
function started(local) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'tb-local-'));
  let bound = null, udp = 0;
  const listen = http.Server.prototype.listen, sock = dgram.createSocket;
  http.Server.prototype.listen = function (port, host, cb) { bound = host; return listen.call(this, 0, '127.0.0.1', cb); };
  dgram.createSocket = function () { udp++; const s = new (require('events'))(); s.bind = () => {}; s.close = () => {}; s.setBroadcast = () => {}; return s; };
  const c = Companion.create({ dir, local, version: 'test', log: () => {}, launch: (p, cb) => cb(null), sysinfo: (cb) => cb({}), app: () => ({}), editor: () => null });
  const on = c.on;
  return new Promise((resolve) => {
    const res = { writeHead() {}, end() { http.Server.prototype.listen = listen; dgram.createSocket = sock; c.stop(); fs.rmSync(dir, { recursive: true, force: true }); resolve({ on, bound, udp }); } };
    const req = new (require('events'))(); req.method = 'POST';
    c.control(req, res, '/companion/set');
    process.nextTick(() => { req.emit('data', Buffer.from(JSON.stringify({ on: true }))); req.emit('end'); });
  });
}

(async () => {
  assert.deepStrictEqual(await started(true), { on: true, bound: '127.0.0.1', udp: 0 }, 'on a phone: on by itself, only this phone, not discoverable');
  assert.deepStrictEqual(await started(undefined), { on: false, bound: '0.0.0.0', udp: 1 }, 'on a TV or box: off until turned on, then the home network');
  const src = fs.readFileSync(path.join(__dirname, '../../app/js/platform.js'), 'utf8');
  const phone = (A) => { const c = { window: A ? { TiviBroAndroid: A } : {} }; vm.createContext(c); vm.runInContext(src + '\nthis.P = Platform;', c); return c.P.phone; };
  assert.strictEqual(phone({ phone: () => true }), true, 'the phone app\'s hidden page');
  assert.strictEqual(phone({}), false, 'a box');
  assert.strictEqual(phone(null), false, 'webOS');
  console.log('all local companion checks passed');
  process.exit(0);
})().catch((e) => { console.error(e); process.exit(1); });
