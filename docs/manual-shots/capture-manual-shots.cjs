#!/usr/bin/env node
/**
 * Captures the screenshots that illustrate the per-role user manuals (docs/pdf).
 *
 * It does NOT touch your normal dev database. It expects a separate backend started on a scratch MySQL
 * schema (see docs/manual-shots/README.md), serves the built admin app from frontend/dist/admin/browser
 * on its own port and forwards /api to that backend, so no CORS or dev-server is involved.
 *
 *   set NODE_PATH=C:\shifa-shots\node_modules
 *   node docs\manual-shots\capture-manual-shots.cjs [--roles admin,salesperson] [--setup-only] [--skip-setup]
 *
 * Steps: (1) setup through the real API: demo staff for every role, a team, receiving accounts, a few
 * orders with payment proofs (portal + store/POS) so the payment queue and the POS counter are not empty;
 * (2) for each role: sign in, open each page listed in shots.json and save a PNG to images/<role>/;
 * (3) write images/<role>/index.json (what was captured, which manual section it belongs to, caption).
 * docs/render-manual-pdfs.ps1 reads those index files and puts the pictures into the PDFs.
 */
'use strict';

const http = require('http');
const fs = require('fs');
const path = require('path');
const puppeteer = require('puppeteer-core');

const ROOT = __dirname;
const DIST = path.resolve(ROOT, '..', '..', 'frontend', 'dist', 'admin', 'browser');
const OUT = path.join(ROOT, 'images');
const BACKEND = { host: '127.0.0.1', port: Number(process.env.SHOTS_BACKEND_PORT || 8081) };
const WEB_PORT = Number(process.env.SHOTS_WEB_PORT || 4310);
const BASE = `http://127.0.0.1:${WEB_PORT}`;
const EDGE = process.env.SHOTS_BROWSER
  || ['C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe',
      'C:\\Program Files\\Microsoft\\Edge\\Application\\msedge.exe',
      'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe'].find((p) => fs.existsSync(p));

const args = process.argv.slice(2);
const onlyRoles = (args.find((a) => a.startsWith('--roles=')) || '').replace('--roles=', '').split(',').filter(Boolean);
const SETUP_ONLY = args.includes('--setup-only');
const SKIP_SETUP = args.includes('--skip-setup');

const manifest = JSON.parse(fs.readFileSync(path.join(ROOT, 'shots.json'), 'utf8'));
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
const log = (m) => console.log(new Date().toISOString().slice(11, 19) + ' ' + m);

/* ----------------------------------------------------------------------------------------------
 * Tiny web server: static files from the built admin app + /api proxy to the scratch backend.
 * ---------------------------------------------------------------------------------------------- */
const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.css': 'text/css; charset=utf-8',
  '.json': 'application/json', '.svg': 'image/svg+xml', '.png': 'image/png', '.ico': 'image/x-icon',
  '.webmanifest': 'application/manifest+json', '.woff2': 'font/woff2', '.woff': 'font/woff', '.ttf': 'font/ttf',
  '.map': 'application/json',
};

function proxy(req, res) {
  const headers = { ...req.headers, host: `${BACKEND.host}:${BACKEND.port}` };
  delete headers.origin; // same-origin for the backend's CORS check
  delete headers.referer;
  const upstream = http.request({ ...BACKEND, path: req.url, method: req.method, headers }, (r) => {
    res.writeHead(r.statusCode, r.headers);
    r.pipe(res);
  });
  upstream.on('error', (e) => { res.writeHead(502); res.end(String(e)); });
  req.pipe(upstream);
}

function startWebServer() {
  return new Promise((resolve) => {
    const server = http.createServer((req, res) => {
      if (req.url.startsWith('/api/')) return proxy(req, res);
      const urlPath = decodeURIComponent(req.url.split('?')[0]);
      // No service worker: it would cache and replay stale pages between roles.
      if (/ngsw(-worker)?\.js|ngsw\.json|safety-worker/.test(urlPath)) { res.writeHead(404); return res.end(); }
      let file = path.join(DIST, urlPath);
      if (!file.startsWith(DIST)) { res.writeHead(403); return res.end(); }
      if (!fs.existsSync(file) || fs.statSync(file).isDirectory()) file = path.join(DIST, 'index.html');
      res.writeHead(200, { 'Content-Type': MIME[path.extname(file)] || 'application/octet-stream', 'Cache-Control': 'no-store' });
      fs.createReadStream(file).pipe(res);
    });
    server.listen(WEB_PORT, '127.0.0.1', () => resolve(server));
  });
}

/* ----------------------------------------------------------------------------------------------
 * Setup through the real API
 * ---------------------------------------------------------------------------------------------- */
async function api(token, method, url, body, form) {
  const headers = {};
  if (token) headers.Authorization = 'Bearer ' + token;
  let payload;
  if (form) payload = form;
  else if (body !== undefined) { headers['Content-Type'] = 'application/json'; payload = JSON.stringify(body); }
  const res = await fetch(`http://${BACKEND.host}:${BACKEND.port}${url}`, { method, headers, body: payload });
  const text = await res.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { /* not JSON */ }
  return { status: res.status, ok: res.ok, json, text };
}

async function login(username, password) {
  const r = await api(null, 'POST', '/api/auth/login', { username, password });
  if (!r.ok || !r.json || !r.json.accessToken) throw new Error(`login ${username} failed: ${r.status} ${r.text.slice(0, 200)}`);
  return r.json.accessToken;
}

const asList = (r) => (Array.isArray(r.json) ? r.json : (r.json && (r.json.content || r.json.items)) || []);

async function makeReceipt(browser, amount, utr) {
  const page = await browser.newPage();
  await page.setViewport({ width: 360, height: 640, deviceScaleFactor: 2 });
  await page.setContent(`<!doctype html><html><body style="margin:0;font-family:Segoe UI,Arial,sans-serif;background:#f4f6f8">
    <div style="background:#1F5D3F;color:#fff;padding:28px 20px;text-align:center">
      <div style="font-size:54px;line-height:1">&#10004;</div>
      <div style="font-size:20px;font-weight:700;margin-top:6px">Payment successful</div>
      <div style="font-size:34px;font-weight:800;margin-top:10px">&#8377;${amount}</div></div>
    <div style="background:#fff;margin:14px;border-radius:12px;padding:16px;font-size:14px;color:#222">
      <div style="display:flex;justify-content:space-between;padding:8px 0;border-bottom:1px solid #eee"><span>Paid to</span><b>Shifa Herbal Remedies</b></div>
      <div style="display:flex;justify-content:space-between;padding:8px 0;border-bottom:1px solid #eee"><span>UPI ID</span><b>shifa@hdfcbank</b></div>
      <div style="display:flex;justify-content:space-between;padding:8px 0;border-bottom:1px solid #eee"><span>UPI reference (UTR)</span><b>${utr}</b></div>
      <div style="display:flex;justify-content:space-between;padding:8px 0"><span>Status</span><b style="color:#1F5D3F">Completed</b></div></div>
    <div style="text-align:center;color:#9aa4ad;font-size:12px;margin-top:20px">SAMPLE IMAGE FOR THE USER MANUAL</div>
    </body></html>`);
  const buf = await page.screenshot({ type: 'png' });
  await page.close();
  return buf;
}

async function upload(token, buffer, name) {
  const form = new FormData();
  form.append('file', new Blob([buffer], { type: 'image/png' }), name);
  const r = await api(token, 'POST', '/api/orders/payment-screenshots', undefined, form);
  if (!r.ok) throw new Error('upload failed: ' + r.status + ' ' + r.text.slice(0, 200));
  return r.json.key || r.json.storageKey || r.json.paymentScreenshotKey || Object.values(r.json)[0];
}

async function setup(browser) {
  log('setup: signing in as admin');
  const adminTok = await login('admin', 'admin123');

  // 1. Demo staff for the roles the seed data does not have.
  for (const u of manifest.users) {
    const r = await api(adminTok, 'POST', '/api/admin/users', { username: u.username, password: u.password, fullName: u.fullName, role: u.role, active: true });
    log(`setup: user ${u.username} (${u.role}) -> ${r.status}${r.ok ? '' : ' ' + r.text.slice(0, 120)}`);
  }

  // 2. A team: the team lead gets four salespeople.
  const leads = await api(adminTok, 'GET', '/api/admin/team/leads');
  const lead = asList(leads).find((l) => /demo\.teamlead/.test(JSON.stringify(l))) || asList(leads)[0];
  const people = asList(await api(adminTok, 'GET', '/api/admin/team/salespeople'));
  if (lead && lead.id) {
    const mine = people.filter((p) => /^sales0[1-4]$/.test(p.username || ''));
    for (const p of (mine.length ? mine : people.slice(0, 4))) {
      const id = p.id || p.userId;
      const r = await api(adminTok, 'PUT', `/api/admin/team/salespeople/${id}`, { teamLeadId: lead.id });
      log(`setup: team ${lead.id} <- salesperson ${id} -> ${r.status}`);
    }
  }

  // 3. Receiving accounts (the Settings screen and the payment forms need them).
  let accounts = asList(await api(adminTok, 'GET', '/api/admin/settings/bank-accounts'));
  if (accounts.length === 0) {
    for (const a of manifest.bankAccounts) {
      const r = await api(adminTok, 'POST', '/api/admin/settings/bank-accounts', a);
      log(`setup: account ${a.displayName} -> ${r.status}${r.ok ? '' : ' ' + r.text.slice(0, 160)}`);
    }
    accounts = asList(await api(adminTok, 'GET', '/api/admin/settings/bank-accounts'));
  }
  const upi = accounts.find((a) => a.accountType === 'UPI_QR' && a.active !== false) || accounts[0];

  // 4. Daily incentive rules, so the Daily Sales & Incentives screen shows something.
  const rules = await api(adminTok, 'GET', '/api/admin/settings/incentive-rules');
  if (rules.ok && rules.json && !rules.json.inForce && manifest.incentiveTiers) {
    const today = new Date(Date.now() + 5.5 * 3600 * 1000).toISOString().slice(0, 10);
    const r = await api(adminTok, 'POST', '/api/admin/settings/incentive-rules', {
      effectiveFrom: today.slice(0, 8) + '01', tiers: manifest.incentiveTiers, note: 'Sample daily bonus slabs for the user manual',
    });
    log(`setup: incentive rules -> ${r.status}${r.ok ? '' : ' ' + r.text.slice(0, 160)}`);
  }

  // 5. Orders with payment proofs: portal orders (payment queue) and part-paid store orders (POS counter).
  const salesTok = await login(manifest.orderMaker.username, manifest.orderMaker.password);
  const products = asList(await api(salesTok, 'GET', '/api/orders/products')).filter((p) => (p.salePrice || p.price) > 0);
  if (products.length < 3 || !upi) { log('setup: not enough products/accounts to create orders - skipping'); return; }
  const price = (p) => Number(p.salePrice ?? p.price);
  let n = 0;
  for (const o of manifest.portalOrders) {
    const p1 = products[(n) % products.length];
    const p2 = products[(n + 1) % products.length];
    const items = [{ productId: p1.id, quantity: 1, rate: price(p1) }, { productId: p2.id, quantity: o.qty2 || 1, rate: price(p2) }];
    const total = items.reduce((s, i) => s + i.quantity * i.rate, 0);
    const paid = Math.min(o.paid, Math.round(total));
    const utr = '4120' + o.mobile.slice(-8);
    const key = await upload(salesTok, await makeReceipt(browser, paid.toLocaleString('en-IN'), utr), 'upi-receipt.png');
    const r = await api(salesTok, 'POST', '/api/orders', {
      customerName: o.name, customerMobile: o.mobile, addressLine: o.address, city: o.city, state: o.state, postalCode: o.pin,
      items, amountReceived: paid, paymentScreenshotKey: key, leadSource: o.leadSource || 'WHATSAPP',
      paymentMethod: 'UPI_QR', paymentAccountId: upi.id, paymentUtr: utr,
    });
    log(`setup: portal order ${o.name} total ${total} paid ${paid} -> ${r.status}${r.ok ? '' : ' ' + r.text.slice(0, 200)}`);
    n += 1;
  }
  for (const o of manifest.storeOrders) {
    const p1 = products[(n) % products.length];
    const items = [{ productId: p1.id, quantity: o.qty || 1, rate: price(p1) }];
    const total = items.reduce((s, i) => s + i.quantity * i.rate, 0);
    const paid = Math.min(o.paid, Math.round(total));
    const utr = '4130' + o.mobile.slice(-8);
    const key = await upload(salesTok, await makeReceipt(browser, paid.toLocaleString('en-IN'), utr), 'upi-receipt.png');
    const r = await api(salesTok, 'POST', '/api/orders/store', {
      customerName: o.name, customerMobile: o.mobile, items, amountReceived: paid, paymentScreenshotKey: key,
      paymentMethod: 'UPI_QR', paymentAccountId: upi.id, paymentUtr: utr,
    });
    log(`setup: store order ${o.name} total ${total} paid ${paid} -> ${r.status}${r.ok ? '' : ' ' + r.text.slice(0, 200)}`);
    n += 1;
  }

  // 6. Nightly figures the admin dashboards show.
  const ins = await api(adminTok, 'POST', '/api/insights/recompute');
  log('setup: insights recompute -> ' + ins.status + (ins.ok ? '' : ' ' + ins.text.slice(0, 200)));
}

/* ----------------------------------------------------------------------------------------------
 * Screens
 * ---------------------------------------------------------------------------------------------- */
async function settle(page, extraMs) {
  await page.waitForNetworkIdle({ idleTime: 700, concurrency: 1, timeout: 12000 }).catch(() => {});
  await page.waitForFunction(
    () => !document.querySelector('.spinner-border:not(.spinner-border-sm), .placeholder-glow, .skeleton, [aria-busy="true"]'),
    { timeout: 6000 },
  ).catch(() => {});
  await sleep(extraMs ?? 700);
}

async function runStep(page, step) {
  if (step.click) {
    await page.waitForSelector(step.click, { timeout: 8000 });
    await page.click(step.click);
  } else if (step.clickText) {
    const [sel, text] = step.clickText;
    const ok = await page.evaluate((s, t) => {
      const el = [...document.querySelectorAll(s)].find((e) => (e.textContent || '').trim().toLowerCase().includes(t.toLowerCase()));
      if (el) { el.click(); return true; }
      return false;
    }, sel, text);
    if (!ok) throw new Error(`no ${sel} containing "${text}"`);
  } else if (step.type) {
    await page.waitForSelector(step.type[0], { timeout: 8000 });
    await page.type(step.type[0], step.type[1], { delay: 20 });
  } else if (step.select) {
    await page.select(step.select[0], step.select[1]);
  } else if (step.hide) {
    await page.evaluate((s) => document.querySelectorAll(s).forEach((e) => { e.style.display = 'none'; }), step.hide);
  } else if (step.scrollTo) {
    await page.evaluate((s) => { const el = document.querySelector(s); if (el) el.scrollIntoView({ block: 'start' }); }, step.scrollTo);
  }
  await sleep(step.wait ?? 500);
}

async function shoot(page, role, shot, outDir, captured) {
  const file = path.join(outDir, shot.id + '.png');
  const vp = manifest.viewport;
  if (shot.path) {
    // The menu is shown as the narrow icon rail unless the picture is about the menu itself: it leaves
    // more room for the page, which is what most pictures are about.
    await page.evaluate((v) => { try { localStorage.setItem('shifa:sidebar-collapsed', v); } catch { /* ignore */ } },
      shot.expandMenu ? '0' : '1');
    await page.goto(BASE + shot.path, { waitUntil: 'domcontentloaded' });
    await settle(page, shot.settle);
  }
  // Things that are not part of what we explain: the "Install app" button squeezes the search box.
  // (Specific on purpose: the app styles this button with !important rules of its own.)
  await page.addStyleTag({
    content: 'html body button.btn.shifa-install-btn, html body .shifa-appbar .shifa-install-btn { display: none !important; visibility: hidden !important; }',
  });
  if (shot.openGroup) {
    await page.evaluate((t) => {
      const el = [...document.querySelectorAll('.shifa-sidebar__grouptoggle')]
        .find((e) => (e.textContent || '').trim().toLowerCase().includes(t.toLowerCase()));
      if (el && el.getAttribute('aria-expanded') !== 'true' && !el.classList.contains('is-open')) el.click();
    }, shot.openGroup);
    await sleep(500);
  }
  const url = new URL(page.url());
  if (/^\/(login|forbidden)/.test(url.pathname) && !/^\/(login|forbidden)/.test(shot.path || '')) {
    throw new Error('redirected to ' + url.pathname);
  }
  for (const step of shot.steps || []) await runStep(page, step);
  const text = await page.evaluate(() => document.body.innerText || '');
  const bad = text.slice(0, 4000).match(/could not load[^\n]*|something went wrong[^\n]*|forbidden[^\n]*/i);
  if (bad && !shot.allowErrorText) {
    throw new Error('error text on screen: ' + bad[0].slice(0, 100));
  }
  if (shot.height) await page.setViewport({ ...vp, height: shot.height });
  if (shot.height) await sleep(400);
  if (shot.clip) {
    const el = await page.$(shot.clip);
    if (!el) throw new Error('clip element not found: ' + shot.clip);
    await el.screenshot({ path: file, type: 'png' });
  } else {
    await page.screenshot({ path: file, type: 'png' });
  }
  if (shot.height) await page.setViewport(vp);
  captured.push({ id: shot.id, file: shot.id + '.png', section: shot.section, title: shot.title, caption: shot.caption });
  log(`  ok   ${role}/${shot.id}`);
}

async function captureRole(browser, role, cfg, state) {
  const outDir = path.join(OUT, role);
  fs.rmSync(outDir, { recursive: true, force: true });
  fs.mkdirSync(outDir, { recursive: true });
  const context = await browser.createBrowserContext();
  const page = await context.newPage();
  const vp = manifest.viewport;
  await page.setViewport(vp);
  // Diagnostics: script errors and failing API calls are written to the log, so a blank or empty
  // screen can be explained without guessing.
  page.on('pageerror', (e) => log(`  [${role}] page error: ${String(e.message || e).slice(0, 220)}`));
  page.on('console', (m) => {
    const text = m.text();
    // The service worker is deliberately answered with 404 (it would replay stale pages); ignore its noise.
    if (m.type() === 'error' && !/NG05604|bad HTTP response code \(404\)/.test(text)) {
      log(`  [${role}] console error: ${text.slice(0, 240)}`);
    }
  });
  page.on('requestfailed', (r) => log(`  [${role}] request failed: ${r.url().replace(BASE, '').slice(0, 120)}`));
  page.on('response', (r) => {
    if (r.status() >= 400 && r.url().includes('/api/')) log(`  [${role}] ${r.status()} ${r.request().method()} ${r.url().replace(BASE, '')}`);
  });
  const tourIds = ['main-shell-v1', ...manifest.tourRoles.map((r) => 'main-shell-v1-' + r)];
  await page.evaluateOnNewDocument((ids) => {
    try { localStorage.setItem('shifa.tourSeen.v1', JSON.stringify(ids)); } catch { /* ignore */ }
  }, tourIds);

  const captured = [];
  try {
    // The sign-in page (before signing in) - the same picture serves every role.
    await page.goto(BASE + '/login', { waitUntil: 'domcontentloaded' });
    await settle(page, 600);
    if (!state.loginShot) {
      fs.mkdirSync(path.join(OUT, '_common'), { recursive: true });
      // Just the sign-in card with some air around it (the page itself is mostly empty).
      const card = await page.$('form');
      const box = card && await card.boundingBox();
      const clip = box
        ? { x: Math.max(0, box.x - 90), y: Math.max(0, box.y - 270), width: Math.min(vp.width, box.width + 180), height: Math.min(vp.height - Math.max(0, box.y - 270), box.height + 350) }
        : { x: 0, y: 0, width: vp.width, height: Math.min(vp.height, 620) };
      await page.screenshot({ path: path.join(OUT, '_common', 'login.png'), type: 'png', clip });
      state.loginShot = true;
    }
    await page.type('#username', cfg.username, { delay: 10 });
    await page.type('#password', cfg.password, { delay: 10 });
    await Promise.all([
      page.waitForFunction(() => !location.pathname.startsWith('/login'), { timeout: 25000 }),
      page.click('button[type="submit"]'),
    ]);
    await settle(page, 1200);
    log(`${role}: signed in as ${cfg.username}, landed on ${new URL(page.url()).pathname}`);

    // Common pictures first (they depend on the signed-in shell).
    const common = [
      { id: 'home', path: cfg.home, section: 'role-quickstarts', title: 'Your home screen', caption: cfg.homeCaption || 'This is where you land after signing in. The menu is on the left (on a phone it opens from the top-left button and the bottom bar).', settle: 1600, expandMenu: true, openGroup: cfg.openGroup },
      { id: 'account-menu', path: cfg.home, section: 'signing-in', title: 'Account menu', caption: 'Click your name (top right) for My Profile, this manual, the guided tour and Logout.', steps: [{ click: 'button[aria-label="Account menu"]', wait: 600 }], settle: 900 },
      { id: 'notifications', path: cfg.home, section: 'notifications', title: 'Notifications bell', caption: 'The bell shows live notifications for you or your role. Click one to open the order or page it is about.', steps: [{ click: '[data-tour="notif-bell"] button', wait: 900 }], settle: 900 },
    ];
    for (const s of [...common, ...cfg.shots]) {
      try {
        await shoot(page, role, s, outDir, captured);
      } catch (e) {
        log(`  FAIL ${role}/${s.id}: ${e.message}`);
        // Keep a picture of the failure (git-ignored) so the cause can be seen.
        try { await page.screenshot({ path: path.join(outDir, '_failed-' + s.id + '.png'), type: 'png' }); } catch { /* ignore */ }
      }
    }
  } catch (e) {
    log(`${role}: aborted: ${e.message}`);
  } finally {
    fs.writeFileSync(path.join(outDir, 'index.json'), JSON.stringify(captured, null, 2));
    await context.close();
  }
  return captured.length;
}

/* ----------------------------------------------------------------------------------------------
 * main
 * ---------------------------------------------------------------------------------------------- */
(async () => {
  if (!fs.existsSync(path.join(DIST, 'index.html'))) throw new Error('Build the admin app first: ' + DIST);
  if (!EDGE) throw new Error('No Edge/Chrome found; set SHOTS_BROWSER');
  const server = await startWebServer();
  const browser = await puppeteer.launch({
    executablePath: EDGE, headless: true, defaultViewport: null,
    args: ['--hide-scrollbars', '--disable-gpu', '--no-first-run', '--disable-features=Translate'],
  });
  try {
    if (!SKIP_SETUP) await setup(browser);
    if (SETUP_ONLY) return;
    const state = {};
    for (const [role, cfg] of Object.entries(manifest.roles)) {
      if (onlyRoles.length && !onlyRoles.includes(role)) continue;
      log(`== ${role}`);
      const n = await captureRole(browser, role, cfg, state);
      log(`== ${role}: ${n} screenshots`);
    }
  } finally {
    await browser.close();
    server.close();
  }
})().then(() => process.exit(process.exitCode || 0))
  .catch((e) => { console.error('FATAL', e); process.exit(1); }); // exit explicitly: open SSE sockets keep node alive
