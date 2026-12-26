/* Darts in Sports through the TV's remote and a real paired phone client: turned on with Blue, one card for a
   broadcast on two channels, its page, a reminder, and no request to ESPN.
   MOCK_DARTS=1 node tests/mock/mock_provider.js; npm run serve; node tests/soak/sports-darts.js */
'use strict';
const assert = require('assert').strict;
const { chromium } = require('playwright');
const { init, helpers } = require('../../scripts/demo/record.js');
const phone = require('../../scripts/companion/tb-phone.js');
const APP = process.env.APP || 'http://127.0.0.1:8078/index.html', HELPER = 'http://127.0.0.1:47811';

async function control(path, data) {
  const res = await fetch(HELPER + path, { method: data ? 'POST' : 'GET', headers: { 'Content-Type': 'application/json' }, body: data ? JSON.stringify(data) : undefined });
  assert(res.ok, `${path} failed: ${res.status}`);
  return res.json();
}

/* Blue, down to Darts, OK, Show Darts, Back: as a viewer does it. */
async function enable(page) {
  const current = page.locator('#modal .mi.focus');
  await helpers(page).press('blue', '', 0);
  await current.waitFor();
  for (let i = 0; i < 28 && !(await current.innerText()).includes('Darts'); i++) await page.keyboard.press('ArrowDown');
  assert.match(await current.innerText(), /Darts/);
  await page.keyboard.press('Enter');
  await current.filter({ hasText: 'Show Darts' }).waitFor();
  await page.keyboard.press('Enter');
  await current.filter({ hasText: 'Darts' }).waitFor();
  await page.keyboard.press('Escape');
  await page.locator('#modal').waitFor({ state: 'hidden' });
}

/* The whole walk, on the TV and on the phone. */
async function run() {
  const before = await control('/companion/status');
  await control('/companion/set', { on: true });
  const p = await control('/companion/pair', { open: true });
  const cred = await phone.pair({ host: '127.0.0.1', port: p.port }, p.pairing.code, { name: 'Darts soak' });
  const ask = (op, id, opts) => phone.ask(cred, 'sports', { op, id }, opts).then(r => r.data);
  const browser = await chromium.launch();
  try {
    const ctx = await browser.newContext({ viewport: { width: 1920, height: 1080 }, locale: 'en-US' });
    ctx.setDefaultTimeout(5000);
    let espn = 0;
    await ctx.route(/https:\/\/[^/]*espn\.com\//, r => { espn++; return r.fulfill({ json: { events: [] } }); });
    const page = await ctx.newPage(), errors = [];
    page.on('pageerror', e => errors.push(e.message));
    await page.addInitScript(init({ time: Date.now(), settings: { lang: 'en', sportsLeagues: [] } })[0]);
    await page.goto(APP);
    await page.waitForFunction(() => window.Library && Library.count() > 0 && Net.port === 47811);
    await page.waitForFunction(() => { let n = 0; Epg.during(Date.now(), Date.now() + 2 * 86400e3, (k, x) => { if (/darts/i.test(x.t)) n++; }); return n >= 3; }, null, { timeout: 30000 });
    await page.evaluate(() => Views.switchTab('sports'));
    assert.equal((await ask('list')).rows.length, 0, 'off until turned on');
    await enable(page);
    const cards = page.locator('#spStage .sp-card');
    await cards.first().waitFor();
    assert.equal(await cards.count(), 2);
    assert.match(await page.locator('.sp-shelf h3').innerText(), /Darts/);
    assert.match(await cards.first().innerText(), /MM-kisat[\s\S]*On now[\s\S]*Summit Sports 2.*\+1/);      // a Favorite here, so first and named its way
    assert.doesNotMatch(await page.locator('#spStage').innerText(), /Highlights|\bLIVE\b/);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/darts-row.png` });
    console.log('PASS turned on with Blue: one card for the broadcast on two channels, highlights left out');

    await page.keyboard.press('Enter');
    const detail = page.locator('#spPage');
    await detail.waitFor();
    assert.equal(await detail.locator('.sp-chrow').count(), 2);
    assert.match(await detail.innerText(), /Summit Sports 2[\s\S]*MM-kisat[\s\S]*Summit Sports 1[\s\S]*World Darts Championship/);
    assert.doesNotMatch(await detail.innerText(), /FIS|Remind me|\bLIVE\b/);
    if (process.env.SHOTS) await page.screenshot({ path: `${process.env.SHOTS}/darts-page.png` });
    await page.keyboard.press('Enter');
    await page.waitForFunction(() => Views.full && Views.playing && /Summit Sports 2/.test(Views.playing.n));
    await page.keyboard.press('Escape');
    if (await page.evaluate(() => Views.full)) { await page.locator('#osd').waitFor({ state: 'hidden', timeout: 20000 }); await page.keyboard.press('Escape'); }
    await detail.waitFor();
    await page.keyboard.press('Escape');
    await detail.waitFor({ state: 'hidden' });
    console.log('PASS its page: both channels, Watch, and Back to it');

    await page.keyboard.press('ArrowRight');
    await page.keyboard.press('Enter');
    await detail.getByText('Remind me', { exact: true }).waitFor();
    await page.keyboard.press('Escape');
    const row = (await ask('list')).rows.find(r => r.id === 'lg:darts');
    assert.equal(row.t, 'Darts'); assert.equal(row.games.length, 2);
    const [on, next] = row.games, full = await ask('game', on.id);
    assert.equal(on.state, 'in'); assert.equal(full.chans.length, 2); assert.equal(full.sum, null);
    await assert.rejects(ask('remind', on.id), /haven't started/);
    assert.deepEqual(await ask('remind', next.id), { on: 1 });
    assert.equal(await page.evaluate(() => Store.edits.reminders[0].s), next.s);
    assert.deepEqual(await ask('remind', next.id), { on: 0 });
    assert.equal((await ask('game', on.id, { lang: 'fr' })).league, 'Fléchettes');
    assert.equal(espn, 0, 'darts alone asks ESPN nothing');
    assert.deepEqual(errors, []);
    console.log('PASS the phone: the same cards and channels, reminders, translated, nothing asked of ESPN');
  } finally {
    await browser.close();
    await control('/companion/forget', { id: cred.phone });
    if (!before.on) await control('/companion/set', { on: false });
  }
}
run().catch(e => { console.error(e); process.exitCode = 1; });
