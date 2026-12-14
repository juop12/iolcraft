import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { spawn } from 'node:child_process';
import puppeteer from 'puppeteer-core';
import { fileURLToPath } from 'node:url';

const ROOT = path.dirname(fileURLToPath(import.meta.url)); // this trailer/ folder
const CHROME = '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome';
const MODE = process.argv[2] || 'preview'; // 'preview' or 'full'
const FPS = 60;
const DURATION = 58.0;

// Tiny local static server so Chrome loads assets with zero CORS issues
const MIME = { '.html': 'text/html; charset=utf-8', '.jpg': 'image/jpeg', '.png': 'image/png', '.json': 'application/json' };
const server = http.createServer((req, res) => {
  const rel = decodeURIComponent((req.url || '/').split('?')[0]).replace(/^\/+/, '') || 'trailer.html';
  const fp = path.join(ROOT, rel);
  if (!fs.existsSync(fp) || fs.statSync(fp).isDirectory()) { res.writeHead(404); res.end('Not found'); return; }
  res.writeHead(200, { 'Content-Type': MIME[path.extname(fp)] || 'application/octet-stream' });
  fs.createReadStream(fp).pipe(res);
});

await new Promise(r => server.listen(0, '127.0.0.1', r));
const port = server.address().port;
console.log(`Static server on http://127.0.0.1:${port}`);

const browser = await puppeteer.launch({
  executablePath: CHROME,
  headless: 'new',
  args: ['--no-sandbox', '--disable-gpu-sandbox', '--window-size=1920,1080'],
});
const page = await browser.newPage();
await page.setViewport({ width: 1920, height: 1080, deviceScaleFactor: 1 });
await page.goto(`http://127.0.0.1:${port}/trailer.html`, { waitUntil: 'networkidle0' });
await page.evaluate(() => window.__ready);
console.log('All visual assets loaded in Chrome!');

if (MODE === 'preview') {
  const prevDir = path.join(ROOT, 'out', 'previews');
  fs.mkdirSync(prevDir, { recursive: true });
  const stamps = [3.5, 7.8, 9.6, 11.2, 14.0, 17.8, 20.8, 24.0, 27.0, 30.0, 32.5, 37.0, 39.0, 41.0, 43.2, 45.0, 49.5, 52.0, 54.4, 56.5];
  for (const t of stamps) {
    await page.evaluate(ts => window.renderFrame(ts), t);
    const dataUrl = await page.evaluate(() => document.getElementById('stage').toDataURL('image/jpeg', 0.90));
    const buf = Buffer.from(dataUrl.slice(dataUrl.indexOf(',') + 1), 'base64');
    fs.writeFileSync(path.join(prevDir, `t_${String(Math.round(t * 10)).padStart(3, '0')}.jpg`), buf);
  }
  console.log(`Rendered ${stamps.length} preview frames in ${prevDir}`);
} else {
  const outMp4 = path.join(ROOT, 'out', 'IOL_Craft_Trailer_HackaIOL_2026.mp4');
  const audioWav = path.join(ROOT, 'audio', 'master_mix.wav');
  const totalFrames = Math.round(FPS * DURATION);
  console.log(`Rendering ${totalFrames} frames (1920x1080 @ ${FPS}fps) -> ${outMp4}`);

  const ff = spawn('ffmpeg', [
    '-y',
    '-f', 'image2pipe',
    '-vcodec', 'mjpeg',
    '-framerate', String(FPS),
    '-i', 'pipe:0',
    '-i', audioWav,
    '-c:v', 'libx264',
    '-preset', 'medium',
    '-crf', '18',
    '-pix_fmt', 'yuv420p',
    '-movflags', '+faststart',
    '-c:a', 'aac',
    '-b:a', '192k',
    '-shortest',
    outMp4,
  ], { stdio: ['pipe', 'inherit', 'inherit'] });

  const t0 = Date.now();
  for (let f = 0; f < totalFrames; f++) {
    const t = f / FPS;
    const b64 = await page.evaluate(ts => {
      window.renderFrame(ts);
      const url = document.getElementById('stage').toDataURL('image/jpeg', 0.95);
      return url.slice(url.indexOf(',') + 1);
    }, t);
    const buf = Buffer.from(b64, 'base64');
    if (!ff.stdin.write(buf)) {
      await new Promise(r => ff.stdin.once('drain', r));
    }
    if (f % 300 === 0 || f === totalFrames - 1) {
      const elapsed = ((Date.now() - t0) / 1000).toFixed(1);
      console.log(`Frame ${f + 1}/${totalFrames} (${((f + 1) / totalFrames * 100).toFixed(1)}%) — ${elapsed}s`);
    }
  }
  ff.stdin.end();
  await new Promise((res, rej) => ff.on('close', code => code === 0 ? res() : rej(new Error(`ffmpeg exited ${code}`))));
  console.log(`DONE! Saved ${outMp4}`);
}

await browser.close();
server.close();
