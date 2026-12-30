// Copies the web app from the repository root (the same files GitHub Pages serves) into www/ for the Windows app.
// The service worker is left out: the Windows app loads its files from inside the install folder.
import { cpSync, rmSync, mkdirSync, readFileSync, writeFileSync, copyFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
const here = dirname(dirname(fileURLToPath(import.meta.url))), repo = join(here, '..'), www = join(here, 'www');
rmSync(www, { recursive: true, force: true }); mkdirSync(www);
for (const f of ['splash', 'sync-share', 'icons', 'codecs', 'manifest.webmanifest']) cpSync(join(repo, f), join(www, f), { recursive: true });
let html = readFileSync(join(repo, 'index.html'), 'utf8');
const reg = /<script>\/\* hosted build: offline copy of the app shell \*\/[\s\S]*?<\/script>/;
if (!reg.test(html)) console.warn('note: service worker snippet not found (fine if build.py changed)');
html = html.replace(reg, '');
writeFileSync(join(www, 'index.html'), html);
mkdirSync(join(here, 'build'), { recursive: true });
copyFileSync(join(repo, 'icons', 'icon-512.png'), join(here, 'build', 'icon.png'));   // electron-builder makes the .ico from it
console.log('www ready:', Math.round(html.length / 1048576 * 10) / 10, 'MB index.html');
