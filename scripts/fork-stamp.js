#!/usr/bin/env node
/* Turns a checkout into a fork's own test build, whose apps update themselves from the fork's releases.
     node scripts/fork-stamp.js <owner/repo> <version, like 0.6.0-alpha.5001>
   Run by .github/workflows/fork-build.yml in its own copy of the code; the changes are never committed (docs/FORK-BUILDS.md).
   The source keeps pointing at TiviBro's own releases, so a fork's branch stays clean for a pull request.

   What changes: where the TV app, the helper and the Android app look for updates; the public key the TV checks an
   update with (made from UPDATE_SIGNING_KEY, the fork's own key, when it is set); the version; the Alpha channel
   always, since every fork build is one; the install count is off, so test builds aren't in TiviBro's numbers; and the
   web editor and the phone app connection start on ports of their own, so a test build runs beside the real app.
   (Phones look for TVs on UDP 47810 as before: both apps can listen there, and each answers with its own port.)
   Downloads that aren't updates (the audio converter and so on) still come from TiviBro.
   Every edit must match exactly once, so a change in the source stops the build instead of shipping half a stamp. */
'use strict';
const fs = require('fs'), path = require('path'), crypto = require('crypto');
const { pkgVersion } = require('./pkg-version.js');
const UPSTREAM = 'ohmybahgosh/TiviBro', KT = 'android/app/src/main/java/app/tivibro/phone/';
// The real app's are 8787 and 47810.  The editor's is one of the ports its setting offers.
const EDITOR_PORT = 18787, PHONE_PORTS = [47830, 47831, 47832, 47833];

/* The edits as [file, text to find, its replacement].  key: the fork's private key (PEM), or '' to leave the TV's
   public key alone (such a TV build has to be updated by hand). */
function edits(repo, version, key) {
  const list = [
    ['app/js/update.js', "var REPO = '" + UPSTREAM + "'", "var REPO = '" + repo + "'"],
    ['app/js/update.js', '  function channel() {\n', "  function channel() {\n    return 'alpha';\n"],
    ['app/js/update.js', '  function countMe() {\n', '  function countMe() {\n    return;\n'],
    ['service/updatefetch.js', 'https://github.com/' + UPSTREAM + '/releases/download/', 'https://github.com/' + repo + '/releases/download/'],
    ['app/js/webedit.js', 'return PORTS.indexOf(p) >= 0 ? p : 8787;', 'return PORTS.indexOf(p) >= 0 ? p : ' + EDITOR_PORT + ';'],
    ['service/companion.js', 'var PORTS = [47810, 47816, 47817, 47818];', 'var PORTS = [' + PHONE_PORTS.join(', ') + '];'],
    // Whether the helper is up, asked by the recorder of a rooted TV: on the port it now has.
    ['service/record-agent.js', 'helperUp(+c.port || 47810,', 'helperUp(+c.port || ' + PHONE_PORTS[0] + ','],
    [KT + 'proto/AppUpdate.kt', 'https://api.github.com/repos/' + UPSTREAM + '/releases?', 'https://api.github.com/repos/' + repo + '/releases?'],
    [KT + 'proto/AppUpdate.kt', 'https://api.github.com/repos/' + UPSTREAM + '/releases/tags/', 'https://api.github.com/repos/' + repo + '/releases/tags/'],
    // Fork builds are the .debug app, always signed with the committed debug key: one updates over another.
    [KT + 'update/Updater.kt', 'fun inPlace(ctx: Context): Boolean = !ctx.packageName.endsWith(".debug")', 'fun inPlace(ctx: Context): Boolean = true'],
    /* A phone with the box APK on it (they are one app to Android) was offered the box APK for ever.  It takes the phone
       APK instead, whose version code fork-build.yml keeps above the box's, or Android would refuse it as older.
       Asked without a Context: a finger touch screen, and not a TV. */
    [KT + 'proto/AppUpdate.kt', /(?=, channel: String = "alpha"\): AppRelease\? \{\n        var best)/, ' && !android.content.res.Resources.getSystem().configuration.let { it.touchscreen == android.content.res.Configuration.TOUCHSCREEN_FINGER && (it.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) != android.content.res.Configuration.UI_MODE_TYPE_TELEVISION }'],
    ['app/js/log.js', /^var TIVIBRO_VERSION = .*$/m, "var TIVIBRO_VERSION = '" + version + "';"],
    ['app/appinfo.json', /"version": "[^"]*"/, '"version": "' + pkgVersion(version) + '"'],
    ['service/package.json', /"version": "[^"]*"/, '"version": "' + pkgVersion(version) + '"']
  ];
  if (key) {
    const pem = crypto.createPublicKey(key).export({ type: 'spki', format: 'pem' }).trim().split('\n');
    list.push(['service/updatesig.js', /var PUBLIC_KEY = \[[\s\S]*?\]\.join\('\\n'\);/, 'var PUBLIC_KEY = ' + JSON.stringify(pem.concat('')) + ".join('\\n');"]);
  }
  return list;
}

// One edit on a file's text; throws unless the text to find is there exactly once.
function apply(text, find, put, file) {
  const n = typeof find === 'string' ? text.split(find).length - 1 : (text.match(new RegExp(find.source, 'g' + find.flags)) || []).length;
  if (n !== 1) throw new Error(file + ': found ' + n + ' times, expected once: ' + find);
  return text.replace(find, () => put);
}

// The stamped text of every file that changes, { file: text }; nothing is written.
function stamp(root, repo, version, key) {
  if (!/^[\w.-]+\/[\w.-]+$/.test(repo)) throw new Error('Not a repository: ' + repo);
  const out = {};
  edits(repo, version, key).forEach(([file, find, put]) => {
    out[file] = apply(out[file] != null ? out[file] : fs.readFileSync(path.join(root, file), 'utf8'), find, put, file);
  });
  return out;
}

module.exports = { stamp };
if (require.main === module) {
  const [repo, version] = process.argv.slice(2), root = path.join(__dirname, '..');
  if (!repo || !version) { console.error('usage: fork-stamp.js <owner/repo> <version>'); process.exit(1); }
  const files = stamp(root, repo, version, process.env.UPDATE_SIGNING_KEY || '');
  Object.keys(files).forEach((f) => fs.writeFileSync(path.join(root, f), files[f]));
  console.log('Stamped ' + version + ' (webOS ' + pkgVersion(version) + ') for ' + repo + ': ' + Object.keys(files).join(', '));
}
