// Copies the web app from the repository root (the same files GitHub Pages serves) into www/ for Capacitor.
// The service worker is left out: the native app loads its files from inside the APK.
import { cpSync, rmSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
const here = dirname(dirname(fileURLToPath(import.meta.url))), repo = join(here, '..'), www = join(here, 'www');
rmSync(www, { recursive: true, force: true }); mkdirSync(www);
for (const f of ['splash', 'sync-share', 'icons', 'codecs', 'manifest.webmanifest']) cpSync(join(repo, f), join(www, f), { recursive: true });
let html = readFileSync(join(repo, 'index.html'), 'utf8');
const reg = /<script>\/\* hosted build: offline copy of the app shell \*\/[\s\S]*?<\/script>/;
if (!reg.test(html)) console.warn('note: service worker snippet not found (fine if build.py changed)');
html = html.replace(reg, '');
// v602: the app's own build number, so Basic options > Updates can tell whether the android-latest release is newer
const build = parseInt(process.env.APP_BUILD || '0', 10) || 0;
html = html.replace('</head>', '<script>window.__ghzBuild = ' + build + ';</script></head>');
writeFileSync(join(www, 'index.html'), html);
console.log('www ready:', Math.round(html.length / 1048576 * 10) / 10, 'MB index.html');
