/* A login that allows one stream at a time, used on two devices (458 and the like from the provider): the phone app
   asks each device which login it plays with (phone.js ask "conn") and has the one started first let go before the
   other opens.  A recording is only told about, never stopped.  Chromium 53-compatible. */
var OneConn = (function () {
  'use strict';
  var SETTLE_MS = 5000, STEP_MS = 700;
  var what = '', since = 0;

  /* The account, whichever of the provider's addresses it is used at: the name and a hash of the password.  '' for what
     has no login of a provider (a plain list, a file, Tvheadend). */
  function keyOf(p) {
    if (!p) return '';
    if (p.type === 'stalker') return 's|' + String(p.mac || '').toUpperCase();
    var user = p.user, pass = p.pass;
    if (p.type === 'm3u') { user = param(p.m3u, 'username'); pass = param(p.m3u, 'password'); }
    else if (p.type && p.type !== 'xtream') return '';
    return user && pass ? 'x|' + user + '|' + U.hash(String(pass)) : '';
  }
  function param(u, name) {
    var m = new RegExp('[?&]' + name + '=([^&#]*)', 'i').exec(String(u || ''));
    try { return m ? decodeURIComponent(m[1]) : ''; } catch (e) { return m[1]; }
  }
  function byId(id) { return Store.settings.playlists.filter(function (p) { return p.id === id; })[0]; }
  function limit(p) { return p ? +Library.maxConn(p.id) || 0 : 0; }

  // The playlist what plays now comes from, or null.
  function playlist() {
    var v = Views.mode === 'vod' ? Views.vodMeta : null;
    if (Views.mode === 'vod') return v && v.provider ? byId(v.p) || Store.settings.playlists[0] : null;
    return Views.playing ? Store.plOf(Views.playing) : null;
  }
  // A page in the background has closed its stream.  (A phone's page is hidden by design; its app says when it ends.)
  function away() { return document.hidden && !Platform.phone; }
  function name() {
    if (away()) return '';
    if (Views.mode === 'vod') return Views.vodMeta ? 'vod:' + Views.vodMeta.id : '';
    return Views.playing ? Views.mode + ':' + Views.playing.k : '';
  }
  function tick() { var n = name(); if (n !== what) { what = n; since = Date.now(); } }

  function recording() {
    if (typeof Record === 'undefined') return [];
    return Record.recs.filter(function (r) { return r.status === 'recording'; }).map(function (r) {
      var c = r.key && Library.find(r.key);
      return c ? keyOf(Store.plOf(c)) : '';
    }).filter(Boolean);
  }
  /* The logins something about to play may use: a channel's own (k), else those of every playlist that is on (a movie
     is only known by its id until it is opened). */
  function wants(a) {
    var c = a.k && Library.find(a.k), l = c ? [Store.plOf(c)] : a.k ? [] : Store.settings.playlists.filter(function (p) { return !p.off; });
    return l.map(function (p) { return { key: keyOf(p), max: limit(p) }; }).filter(function (x) { return x.key; });
  }
  function use(a) {
    tick();
    var p = what ? playlist() : null;
    return { on: what ? 1 : 0, key: keyOf(p), max: limit(p), age: what ? Date.now() - since : 0, rec: recording(), wants: wants(a) };
  }

  /* Whether the provider has stopped counting the stream that was just closed: its account page asked until it says so.
     Not longer than SETTLE_MS, and a short wait where it can't be asked. */
  function settled(p) {
    var end = Date.now() + SETTLE_MS;
    function later(ms, f) { return new Promise(function (r) { setTimeout(function () { r(f()); }, ms); }); }
    if (p.type && p.type !== 'xtream') return later(1500, function () { return 0; });
    function look() {
      return U.getJSON(Source.api(p, ''), 3000).then(function (j) {
        var u = j && j.user_info;
        if (u && +u.active_cons < (+u.max_connections || 1)) return 1;
        return Date.now() + STEP_MS >= end ? 0 : later(STEP_MS, look);
      }, function () { return later(1000, function () { return 0; }); });
    }
    return later(400, look);
  }
  function stop(a) {
    var u = use({}), p = playlist();
    if (!u.on || !u.key || u.key !== a.key) return Promise.resolve({ stopped: 0, free: 1 });
    Log.info('phone', 'Stopped: ' + (a.by || 'another device') + ' plays with this login, which allows one connection');
    // Out of the full screen first, as with Back: its channel banner stayed over the list.
    if (Views.full && !Platform.phone) Views.runAction('exit', 'player');
    Views.stopAll(); tick();
    U.toast(I18n.t('Stopped here: {x} is using this login now, and it allows one connection.', { x: a.by || I18n.t('another device') }), 7000);
    return settled(p).then(function (free) { return { stopped: 1, free: free }; });
  }

  function ask(a) { return a.op === 'stop' ? stop(a) : Promise.resolve(use(a)); }
  setInterval(tick, 1000);
  document.addEventListener('visibilitychange', tick);
  return { ask: ask, keyOf: keyOf };
})();
