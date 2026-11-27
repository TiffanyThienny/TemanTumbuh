// Screenshots with exact viewport emulation over the Chrome DevTools Protocol (headless Edge).
// Usage: node cdp-shots.mjs <outDir> <baseUrl> <page1,page2,...>
// Use http://localhost:<port>: Next 16 dev blocks HMR from other origins (127.0.0.1), which shows up as console errors.
// Also reports, per page and size: horizontal overflow (scrollWidth > innerWidth), console errors and
// failed requests. No dependency: Node's built-in fetch and WebSocket. Read-only against the app.
import { spawn } from 'node:child_process';
import { mkdirSync, writeFileSync, rmSync, mkdtempSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

const [outDir, base = 'http://localhost:3100', pagesArg = 'login,register'] = process.argv.slice(2);
const pages = pagesArg.split(',');
const sizes = [[320, 640], [360, 800], [375, 812], [390, 844], [412, 915], [414, 896], [480, 900], [768, 1024], [1024, 768], [1280, 800], [1440, 900]];
const edge = 'C:\\Program Files (x86)\\Microsoft\\Edge\\Application\\msedge.exe';
const port = 9300 + Math.floor(Math.random() * 500);
const profile = mkdtempSync(join(tmpdir(), 'tt-cdp-'));
mkdirSync(outDir, { recursive: true });
const proc = spawn(edge, ['--headless=new', '--disable-gpu', `--remote-debugging-port=${port}`, `--user-data-dir=${profile}`, 'about:blank'], { stdio: 'ignore' });
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
let target;
for (let i = 0; i < 50 && !target; i++) {
  try { target = (await (await fetch(`http://127.0.0.1:${port}/json/list`)).json()).find((t) => t.type === 'page'); } catch { await sleep(200); }
}
const ws = new WebSocket(target.webSocketDebuggerUrl);
await new Promise((r) => ws.addEventListener('open', r));
let id = 0; const waiting = new Map(); const events = [];
ws.addEventListener('message', (m) => {
  const msg = JSON.parse(m.data);
  if (msg.id && waiting.has(msg.id)) { waiting.get(msg.id)(msg); waiting.delete(msg.id); } else if (msg.method) events.push(msg);
});
const send = (method, params = {}) => new Promise((r) => { const i = ++id; waiting.set(i, r); ws.send(JSON.stringify({ id: i, method, params })); });
await send('Page.enable'); await send('Runtime.enable'); await send('Network.enable'); await send('Log.enable');
const report = [];
try {
  for (const p of pages) {
    for (const [w, h] of sizes) {
      events.length = 0;
      await send('Emulation.setDeviceMetricsOverride', { width: w, height: h, deviceScaleFactor: 1, mobile: w < 768 });
      await send('Emulation.setTouchEmulationEnabled', { enabled: w < 768 });
      await send('Page.navigate', { url: `${base}/${p}` });
      for (let i = 0; i < 60; i++) { await sleep(250); if (events.some((e) => e.method === 'Page.loadEventFired')) break; }
      await sleep(1200);
      const res = await send('Runtime.evaluate', { expression: 'JSON.stringify({sw: document.documentElement.scrollWidth, iw: window.innerWidth})', returnByValue: true });
      const { sw, iw } = JSON.parse(res.result.result.value);
      const shot = await send('Page.captureScreenshot', { format: 'png', captureBeyondViewport: false });
      const file = join(outDir, `${p}_${w}x${h}.png`);
      writeFileSync(file, Buffer.from(shot.result.data, 'base64'));
      const consoleErrors = events.filter((e) => (e.method === 'Runtime.consoleAPICalled' && e.params.type === 'error') || (e.method === 'Log.entryAdded' && e.params.entry.level === 'error')).length;
      const failed = events.filter((e) => e.method === 'Network.loadingFailed').length;
      const http4xx5xx = events.filter((e) => e.method === 'Network.responseReceived' && e.params.response.status >= 400).length;
      report.push({ page: p, size: `${w}x${h}`, innerWidth: iw, scrollWidth: sw, overflow: sw > iw, consoleErrors, failedRequests: failed, httpErrors: http4xx5xx });
    }
  }
} finally {
  ws.close(); proc.kill(); await sleep(500); try { rmSync(profile, { recursive: true, force: true }); } catch {}
}
writeFileSync(join(outDir, 'report.json'), JSON.stringify(report, null, 2));
console.table(report);
