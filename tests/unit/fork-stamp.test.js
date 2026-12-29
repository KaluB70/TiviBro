/* A fork's test build (scripts/fork-stamp.js): every edit still finds its place in the source, the updaters look at
   the fork only, and an update signed with the fork's key passes the check on the TV.
     node tests/unit/fork-stamp.test.js */
'use strict';
const fs = require('fs'), path = require('path'), crypto = require('crypto'), Module = require('module');
let fails = 0;
const ok = (n, c, x) => { console.log((c ? 'PASS ' : 'FAIL ') + n + (x !== undefined && !c ? '  ' + x : '')); if (!c) fails++; };
const { stamp } = require('../../scripts/fork-stamp.js'), root = path.join(__dirname, '../..');
const pair = () => crypto.generateKeyPairSync('rsa', { modulusLength: 2048, privateKeyEncoding: { type: 'pkcs8', format: 'pem' }, publicKeyEncoding: { type: 'spki', format: 'pem' } });
const key = pair().privateKey, V = '0.6.0-alpha.5001';
let f = {};
try { f = stamp(root, 'someone/TiviBro', V, key); ok('every edit finds its place, once', true); } catch (e) { ok('every edit finds its place, once', false, e.message); process.exit(1); }

ok('no updater looks at TiviBro\'s own releases any more', Object.keys(f).every((n) => f[n].indexOf('ohmybahgosh/TiviBro/releases') < 0 && !/REPO = 'ohmybahgosh/.test(f[n])));
ok('the TV app reads the fork\'s releases, on Alpha, and isn\'t counted', /var REPO = 'someone\/TiviBro'/.test(f['app/js/update.js']) && /function channel\(\) \{\n    return 'alpha';/.test(f['app/js/update.js']) && /function countMe\(\) \{\n    return;/.test(f['app/js/update.js']));
ok('the version is stamped, and webOS gets a number of its own', f['app/js/log.js'].indexOf("var TIVIBRO_VERSION = '" + V + "';") >= 0 && JSON.parse(f['app/appinfo.json']).version === '0.5.15001' && JSON.parse(f['service/package.json']).version === '0.5.15001');

ok('the web editor and the phone app connection have ports of their own', /\? p : 18787;/.test(f['app/js/webedit.js']) && /var PORTS = \[[^\]]*\b18787\b/.test(f['app/js/webedit.js']) && /var PORTS = \[47830, /.test(f['service/companion.js']));
ok('a rooted TV\'s recorder looks for the helper on its new port', /helperUp\(\+c\.port \|\| 47830,/.test(f['service/record-agent.js']));
ok('…and phones still find it where they look for every TiviBro', /var PORT = 47810;/.test(f['service/companion.js']) && /udp\.bind\(PORT,/.test(f['service/companion.js']) && /reuseAddr: true/.test(f['service/companion.js']));

const kt = f['android/app/src/main/java/app/tivibro/phone/proto/AppUpdate.kt'], wf = fs.readFileSync(path.join(root, '.github/workflows/fork-build.yml'), 'utf8');
ok('a phone with the box APK is offered the phone APK', /tv: Boolean = app\.tivibro\.phone\.BuildConfig\.\w+ && !android\.content\.res\.Resources\.getSystem\(\)/.test(kt));
ok('…which counts as newer than the box APK', /= phone \]; then export .*TB_VERSION_CODE=\$\(\(200000 \+ N\)\)/.test(wf) && /= tv \]; then export .*TB_VERSION_CODE=\$\(\(100000 \+ N\)\)/.test(wf));

const load = (src) => { const m = new Module('updatesig'); m._compile(src, 'updatesig.js'); return m.exports; };
const Sig = load(f['service/updatesig.js']), m = { version: '0.5.15002', ipkUrl: 'https://github.com/someone/TiviBro/releases/download/v/x.ipk', sha256: 'ab'.repeat(32) };
const by = (k) => Object.assign({}, m, { sig: Sig.sign(m, k) });
ok('an update signed with the fork\'s key is accepted', Sig.verify(by(key)));
ok('one signed with another key is not', !Sig.verify(by(pair().privateKey)));
ok('without a key the TV\'s own key stays', !stamp(root, 'someone/TiviBro', V, '')['service/updatesig.js']);
let threw = false; try { stamp(root, "x'; evil", V, ''); } catch (e) { threw = true; }
ok('only a repository name is taken', threw);
ok('the source itself is untouched', /ohmybahgosh\/TiviBro/.test(fs.readFileSync(path.join(root, 'app/js/update.js'), 'utf8')));
process.exit(fails ? 1 : 0);
