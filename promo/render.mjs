// Usage: node render.mjs stills 1.2 3.4 ...   |   node render.mjs frames <fps> <workers>
import { createRequire } from 'module';
import { pathToFileURL } from 'url';
import fs from 'fs';
const require = createRequire(import.meta.url);
const { chromium } = require('playwright');
const [mode, ...args] = process.argv.slice(2);
const url = pathToFileURL(new URL('./' + (process.env.AD || 'ad.html'), import.meta.url).pathname).href + (process.env.HASH || '');

async function page(browser) {
  const p = await browser.newPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 1 });
  await p.goto(url); await p.evaluate(() => document.fonts.ready); await p.waitForTimeout(300);
  return p;
}
const browser = await chromium.launch();
if (mode === 'meta') {
  const p = await page(browser);
  fs.mkdirSync(process.env.OUTDIR || 'out', { recursive: true });
  fs.writeFileSync(`${process.env.OUTDIR || 'out'}/meta.json`, JSON.stringify(await p.evaluate(() => ({ DURATION, SFX }))));
} else if (mode === 'stills') {
  fs.mkdirSync((process.env.OUTDIR || 'out') + '/stills', { recursive: true });
  const p = await page(browser);
  for (const t of args) { await p.evaluate(t => seek(+t), t); await p.screenshot({ path: `${process.env.OUTDIR || 'out'}/stills/s_${String(t).padStart(5, '0')}.png` }); }
} else {
  const fps = +args[0] || 30, W = +args[1] || 4;
  fs.mkdirSync((process.env.OUTDIR || 'out') + '/frames', { recursive: true });
  const n = Math.round(await (await page(browser)).evaluate(() => DURATION) * fps);
  await Promise.all([...Array(W)].map(async (_, w) => {
    const p = await page(browser);
    for (let i = w; i < n; i += W) {
      await p.evaluate(t => seek(t), i / fps);
      await p.screenshot({ path: `${process.env.OUTDIR || 'out'}/frames/f_${String(i).padStart(5, '0')}.jpg`, type: 'jpeg', quality: 92 });
    }
  }));
  console.log('frames', n);
}
await browser.close();
