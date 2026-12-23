// Страница дневника на компьютере для картинок магазинов: поднимает собранную страницу с выдуманным днём (тем же, что в
// StoreScreens.kt) и снимает её в Chrome. Страница — из ./gradlew.bat :core:webhost:syncWebBundle.
//   node tools/play/store/shoot_web.mjs core/webhost/build/webBundle/files/web feature/diary/build/store/web
import os from 'node:os'; import http from 'node:http'; import fs from 'node:fs'; import path from 'node:path'; import crypto from 'node:crypto'; import {spawn} from 'node:child_process';
const [root, out] = process.argv.slice(2);
const profile = fs.mkdtempSync(path.join(os.tmpdir(), 'store-web-'));
fs.mkdirSync(out, {recursive: true});
const day = Math.floor(Date.UTC(2026, 9, 15) / 864e5), types = {html:'text/html',js:'text/javascript',wasm:'application/wasm',json:'application/json',ttf:'font/ttf',png:'image/png',jpg:'image/jpeg',webp:'image/webp',svg:'image/svg+xml',css:'text/css'};
let n = 0;
const food = (name, meal, g, k, p, f, c, fi, time) => ({id: ++n, name, grams: g, meal, kcal: Math.round(k*g/100), prot: Math.round(p*g/100), fat: Math.round(f*g/100), carb: Math.round(c*g/100), fiber: Math.round(fi*g/100), time, per100: {kcal: k, prot: p, fat: f, carb: c}});
const entries = [food('Овсяная каша на молоке','BREAKFAST',250,105,330,410,1420,130,'08:40'), food('Банан','BREAKFAST',120,95,150,50,2150,260,'08:40'), food('Гречка отварная','LUNCH',200,110,410,110,2130,270,'13:15'), food('Куриная грудка отварная','LUNCH',150,150,2950,350,0,0,'13:15'), food('Огурцы с помидорами','LUNCH',150,48,120,300,360,90,'13:15')];
const kcal = entries.reduce((a, e) => a + e.kcal, 0);
const state = walking => ({v: 2, t: 'day', owner: '', goal: 2000, goalProt: 120, goalFat: 65, goalCarb: 230, goalFiber: 28, fiberGoal: 28, entries, peers: [], date: day, today: day,
  week: [1950,1990,1830,kcal].map((k, i) => ({date: day - 3 + i, kcal: k, goal: 2000, steps: [8200,6400,9100,6240][i]})).concat([1,2,3].map(i => ({date: day + i, kcal: 0, goal: 2000, steps: 0}))),
  browsers: [], grace: 'MIN_5', walks: [], steps: 6240, phoneSteps: walking ? 4310 : 6240, stepsGoal: 8000, said: [],
  ...(walking ? {treadmill: true, live: {speed: 4.5, distance: 1450, kcal: 72, elapsed: 1160}} : {})});
const frame = s => { const b = Buffer.from(s), h = b.length < 126 ? Buffer.from([0x81, b.length]) : b.length < 65536 ? Buffer.from([0x81, 126, b.length >> 8, b.length & 255]) : (() => { const x = Buffer.alloc(10); x[0] = 0x81; x[1] = 127; x.writeBigUInt64BE(BigInt(b.length), 2); return x; })(); return Buffer.concat([h, b]); };
let walking = false;
const server = http.createServer((q, r) => { let p = decodeURIComponent(new URL(q.url, 'http://x').pathname.slice(1)) || 'index.html'; const f = path.join(root, p), z = fs.existsSync(f + '.gzip'); if (!path.resolve(f).startsWith(path.resolve(root)) || !(z || fs.existsSync(f))) { r.writeHead(404); return r.end(); } r.writeHead(200, {'content-type': types[p.split('.').pop()] || 'application/octet-stream', ...(z ? {'content-encoding': 'gzip'} : {})}); r.end(fs.readFileSync(z ? f + '.gzip' : f)); });
server.on('upgrade', (q, s) => { s.write('HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: ' + crypto.createHash('sha1').update(q.headers['sec-websocket-key'] + '258EAFA5-E914-47DA-95CA-C5AB0DC85B11').digest('base64') + '\r\n\r\n'); s.on('error', () => {});
  s.on('data', d => { const l = d[1] & 127, o = l === 126 ? 4 : 2, m = d.subarray(o, o + 4), t = Buffer.from(d.subarray(o + 4)).map((b, i) => b ^ m[i % 4]).toString(); 
    if (t.includes('"hello"')) s.write(frame(JSON.stringify(state(walking)))); if (t.includes('"search"')) { const query = JSON.parse(t).query ?? ''; s.write(frame(JSON.stringify({v: 2, t: 'suggestions', query, items: [{name: 'Творог 5%', grams: 180}, {name: 'Творог 9%', grams: 180}, {name: 'Творожная запеканка', grams: 180}]}))); } }); });
await new Promise(r => server.listen(0, '127.0.0.1', r));
const chrome = spawn('C:/Program Files/Google/Chrome/Application/chrome.exe', ['--headless=new', '--remote-debugging-port=0', '--user-data-dir=' + profile, '--hide-scrollbars', '--use-angle=d3d11', '--ignore-gpu-blocklist', 'about:blank'], {stdio: 'ignore'});
const wait = ms => new Promise(r => setTimeout(r, ms));
let tab; for (let i = 0; i < 40 && !tab; i++) { await wait(250); try { const port = fs.readFileSync(path.join(profile, 'DevToolsActivePort'), 'utf8').split('\n')[0]; tab = (await (await fetch(`http://127.0.0.1:${port}/json`)).json()).find(t => t.type === 'page'); } catch {} }
const ws = new WebSocket(tab.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r); let id = 0; const calls = new Map();
ws.onmessage = e => { const m = JSON.parse(e.data); if (m.id) { calls.get(m.id)?.(m.result ?? m.error); calls.delete(m.id); } else if (m.method === 'Runtime.exceptionThrown') console.log('ошибка страницы:', m.params.exceptionDetails.exception?.description?.slice(0, 300)); };
const cdp = (method, params = {}) => new Promise(r => { calls.set(++id, r); ws.send(JSON.stringify({id, method, params})); });
const shot = async name => { const r = await cdp('Page.captureScreenshot', {format: 'png'}); fs.writeFileSync(path.join(out, name + '.png'), Buffer.from(r.data, 'base64')); console.log(name); };
await cdp('Page.enable'); await cdp('Runtime.enable');
// Мир живёт по часам: снимаем всегда днём.
await cdp('Page.addScriptToEvaluateOnNewDocument', {source: 'Date.prototype.getHours = () => 13'}); await cdp('Emulation.setEmulatedMedia', {features: [{name: 'prefers-color-scheme', value: 'light'}]});
const size = (w, h) => cdp('Emulation.setDeviceMetricsOverride', {width: w, height: h, deviceScaleFactor: 3, mobile: false});
const open = async (w, h, q = '') => { await size(w, h); await cdp('Page.navigate', {url: `http://127.0.0.1:${server.address().port}/` + q}); };
const click = async (x, y) => { for (const type of ['mousePressed', 'mouseReleased']) await cdp('Input.dispatchMouseEvent', {type, x, y, button: 'left', clickCount: 1}); };
try {
  await open(820, 640); await wait(4500); await click(410, 595); await wait(300);
  for (const c of 'творог 180') { await cdp('Input.dispatchKeyEvent', {type: 'char', text: c}); await wait(40); }
  await wait(1500); await shot('typing');
  // Мир прогулки: дневник уходит кликом по миру, как у человека. Мимо дневника кликнуть можно только в широком окне — размер меняем после.
  walking = true; await open(1280, 800, '?scene=blossom&seed=' + (process.env.SEED ?? 7)); await wait(9000); await click(90, 560); await wait(1000);
  // Табличка события и кнопка настроек режутся краем кадра — на картинке без них.
  await cdp('Runtime.evaluate', {expression: "setInterval(() => { for (const e of document.body.querySelectorAll('*')) if (e.id !== 'atlas' && getComputedStyle(e).position === 'fixed') e.style.opacity = 0; }, 50)"});
  for (const [name, w, h] of [['walk', 820, 640], ['walk-google', 540, 960], ['walk-apple', 660, 1434], ['walk-ipad', 1376, 1032]]) { await size(w, h); await wait(1500); await shot(name); }
} finally { ws.close(); chrome.kill(); server.close(); setTimeout(() => { fs.rmSync(profile, {recursive: true, force: true, maxRetries: 5}); process.exit(0); }, 1000); }
