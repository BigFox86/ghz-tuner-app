// Ghz Tuner App for Windows: the same web app as the site and the Android app, in its own window.
// The app's files are served from the install folder at ghz://app/ (a fixed address, so saved stations,
// lineups and tracks stay put between starts). Station, lineup and backup files the app makes are saved
// to Documents\Ghz Tuner, like the Android app.
const { app, BrowserWindow, BaseWindow, WebContentsView, protocol, session, ipcMain, shell, dialog, Menu } = require('electron');
const path = require('node:path');
const fs = require('node:fs');
const { Readable } = require('node:stream');

const WWW = path.join(__dirname, 'www');
const SCHEME = 'ghz', HOST = 'app', ORIGIN = SCHEME + '://' + HOST;
const MIME = {
  '.html': 'text/html; charset=utf-8', '.js': 'text/javascript; charset=utf-8', '.mjs': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8', '.json': 'application/json', '.webmanifest': 'application/manifest+json',
  '.wasm': 'application/wasm', '.png': 'image/png', '.jpg': 'image/jpeg', '.jpeg': 'image/jpeg', '.gif': 'image/gif',
  '.webp': 'image/webp', '.svg': 'image/svg+xml', '.ico': 'image/x-icon', '.mp3': 'audio/mpeg', '.m4a': 'audio/mp4',
  '.aac': 'audio/aac', '.ogg': 'audio/ogg', '.opus': 'audio/ogg', '.wav': 'audio/wav', '.flac': 'audio/flac',
  '.mp4': 'video/mp4', '.webm': 'video/webm', '.woff': 'font/woff', '.woff2': 'font/woff2', '.ttf': 'font/ttf', '.otf': 'font/otf'
};

protocol.registerSchemesAsPrivileged([{ scheme: SCHEME, privileges: { standard: true, secure: true, supportFetchAPI: true, stream: true, corsEnabled: true, codeCache: true } }]);

if (!app.requestSingleInstanceLock()) { app.quit(); }
app.setAppUserModelId('app.ghztuner.radio');
// The radio must keep playing and keep its clock when the window is hidden or minimised
app.commandLine.appendSwitch('disable-renderer-backgrounding');
app.commandLine.appendSwitch('disable-background-timer-throttling');
app.commandLine.appendSwitch('disable-backgrounding-occluded-windows');
app.commandLine.appendSwitch('autoplay-policy', 'no-user-gesture-required');

/* ---- the app's own files, and (v689) the person's own track files where they are on the disk ----
   Both are served with byte ranges (the radio joins tracks part way through). A track file is asked for as
   ghz://app/_ghz/f?u=<path>&o=<offset>&l=<length>&t=<type>, the same address the Android app uses; o/l pick a track
   stored inside a share or backup .zip, which plays straight from the zip. */
function sendFile(req, file, o, l, type) {
  let st; try { st = fs.statSync(file); if (!st.isFile()) throw new Error('not a file'); }
  catch (e) { return new Response('ENOENT: no such file ' + file, { status: 404, headers: { 'Content-Type': 'text/plain' } }); }
  o = Math.max(0, Math.min(+o || 0, st.size));
  const size = l != null && l !== '' ? Math.max(0, Math.min(+l, st.size - o)) : st.size - o;
  const head = { 'Content-Type': type || MIME[path.extname(file).toLowerCase()] || 'application/octet-stream', 'Accept-Ranges': 'bytes', 'Cache-Control': 'no-cache' };
  const range = req.headers.get('range'), m = range && /bytes=(\d*)-(\d*)/.exec(range);
  const body = (a, b) => { try { return Readable.toWeb(fs.createReadStream(file, { start: o + a, end: o + b })); } catch (e) { return null; } };
  if (m && size) {
    const a = m[1] === '' ? Math.max(0, size - (+m[2] || 0)) : +m[1], b = m[1] !== '' && m[2] !== '' ? Math.min(+m[2], size - 1) : size - 1;
    if (a >= size || a > b) return new Response(null, { status: 416, headers: { 'Content-Range': 'bytes */' + size } });
    return new Response(req.method === 'HEAD' ? null : body(a, b), { status: 206, headers: { ...head, 'Content-Range': `bytes ${a}-${b}/${size}`, 'Content-Length': String(b - a + 1) } });
  }
  if (req.method === 'HEAD' || !size) return new Response(null, { status: 200, headers: { ...head, 'Content-Length': String(size) } });
  return new Response(body(0, size - 1), { status: 200, headers: { ...head, 'Content-Length': String(size) } });
}
function serve(req) {
  const u = new URL(req.url);
  if (u.pathname === '/_ghz/f') {
    const q = u.searchParams, f = q.get('u');
    if (!f || !path.isAbsolute(f)) return new Response('Bad path', { status: 400 });
    return sendFile(req, path.normalize(f), q.get('o'), q.get('l'), q.get('t'));
  }
  const rel = decodeURIComponent(u.pathname).replace(/^\/+/, '') || 'index.html';
  const file = path.normalize(path.join(WWW, rel));
  if (!file.startsWith(WWW + path.sep)) return new Response('Not allowed', { status: 403 });
  return sendFile(req, file, 0, null, null);
}

/* ---- v689: picking files where they are (the page's file inputs come here), checking they are still there, and
   keeping received / backup .zip files in Documents\Ghz Tuner (moved there, like the Android app) ---- */
const fwd = p => String(p).split(path.sep).join('/');
const EXT = {
  audio: ['mp3', 'm4a', 'aac', 'ogg', 'oga', 'opus', 'wav', 'flac', 'wma', 'aif', 'aiff', 'ape', 'wv', 'mka', 'ac3', 'amr', 'mid', 'midi'],
  video: ['mp4', 'm4v', 'mkv', 'webm', 'mov', 'avi', 'wmv', 'flv', '3gp', 'ts', 'mpg', 'mpeg'],
  zip: ['zip'], json: ['json']
};
function filtersFor(mimes) {
  const ms = (mimes || []).map(String), f = [];
  if (ms.some(m => m.startsWith('audio'))) f.push({ name: 'Sound files', extensions: EXT.audio });
  if (ms.some(m => m.startsWith('video'))) f.push({ name: 'Video files (their sound is used)', extensions: EXT.video });
  if (ms.some(m => /zip/.test(m))) f.push({ name: 'Ghz Tuner files (.zip)', extensions: EXT.zip });
  if (ms.some(m => /json/.test(m))) f.push({ name: 'Backups (.json)', extensions: EXT.json });
  if (f.length > 1) f.unshift({ name: 'All the files the app can use', extensions: [].concat(...f.map(x => x.extensions)) });
  f.push({ name: 'All files', extensions: ['*'] });
  return f;
}
ipcMain.handle('ghz:pick', async (e, o) => {
  o = o || {};
  const w = BrowserWindow.fromWebContents(e.sender) || win;
  const r = await dialog.showOpenDialog(w, { properties: ['openFile'].concat(o.multiple ? ['multiSelections'] : []), filters: filtersFor(o.mimes) });
  if (r.canceled) return { files: [] };
  const files = [];
  for (const p of r.filePaths) { try { const st = fs.statSync(p); if (st.isFile()) files.push({ u: fwd(p), size: st.size, type: MIME[path.extname(p).toLowerCase()] || '', name: path.basename(p) }); } catch (err) {} }
  return { files };
});
ipcMain.handle('ghz:exists', (e, o) => ({ missing: ((o && o.list) || []).filter(p => { try { return !fs.statSync(path.normalize(String(p))).isFile(); } catch (err) { return true; } }) }));
function zipSub(file, name) {
  const g = guessSub(name); if (g) return g;
  try {   // a renamed file: look in the zip's table of contents (at its end) for what is inside
    const fd = fs.openSync(file, 'r'), sz = fs.fstatSync(fd).size, n = Math.min(sz, 1 << 20), b = Buffer.alloc(n);
    fs.readSync(fd, b, 0, n, sz - n); fs.closeSync(fd);
    if (b.includes('ghz-backup.json')) return 'Backups';
  } catch (err) {}
  return 'Sync & Share';
}
ipcMain.handle('ghz:adopt', (e, o) => {
  const src = path.normalize(String((o && o.u) || '')), home = HOME();
  if (!src || !fs.existsSync(src)) throw new Error('The file isn\'t there any more');
  if (src.toLowerCase().startsWith((home + path.sep).toLowerCase())) return { u: fwd(src), name: path.basename(src) };   // already in Documents\Ghz Tuner: used where it is
  const name = path.basename(src), sub = zipSub(src, name), dir = path.join(home, safeSub(sub));
  fs.mkdirSync(dir, { recursive: true });
  const size = fs.statSync(src).size, ext = path.extname(name), base = name.slice(0, name.length - ext.length);
  let to = path.join(dir, name);
  for (let k = 2; fs.existsSync(to); k++) {
    try { if (fs.statSync(to).size === size) return { u: fwd(to), name: path.basename(to), to: sub };   // the same file is already there: use that one
    } catch (err) {}
    to = path.join(dir, base + ' (' + k + ')' + ext);
  }
  try { fs.renameSync(src, to); }
  catch (err) { if (err.code !== 'EXDEV') throw err; fs.copyFileSync(src, to); try { fs.unlinkSync(src); } catch (e2) {} }   // another drive: copy, then remove the original
  return { u: fwd(to), name: path.basename(to), to: sub };
});

/* ---- saving: Documents\Ghz Tuner\<folder>\<file>, the same folders the Android app uses ---- */
const HOME = () => path.join(app.getPath('documents'), 'Ghz Tuner');
const safeSub = s => String(s || '').split(/[\\/]+/).map(p => p.replace(/[<>:"|?*\x00-\x1f]/g, '').trim()).filter(p => p && p !== '.' && p !== '..').join(path.sep);
function guessSub(name) {
  if (/backup/i.test(name)) return 'Backups';
  if (/\(Ghz Tuner synced station\)/i.test(name)) return 'Sync & Share/Broadcasts';
  if (/\(Ghz Tuner station\)/i.test(name)) return 'Sync & Share/Stations';
  if (/\(Ghz Tuner lineup\)/i.test(name)) return 'Sync & Share/Lineups';
  return '';
}
const expect = new Map();   // file name -> { sub, done: Promise, settle }
function want(name, sub, reveal, unique) {
  let settle; const done = new Promise(r => { settle = r; });
  expect.set(name, { sub: sub == null ? guessSub(name) : sub, done, settle, reveal: reveal !== false, unique: !!unique });
}
function hookDownloads(ses) {
  ses.on('will-download', (e, item) => {
    const name = item.getFilename();
    if (!expect.has(name)) want(name, null);
    const w = expect.get(name), dir = path.join(HOME(), safeSub(w.sub));
    try { fs.mkdirSync(dir, { recursive: true }); } catch (err) {}
    let to = path.join(dir, name.replace(/[<>:"/\\|?*\x00-\x1f]/g, '_'));
    if (w.unique) {   // converted tracks: a different file with the same name must not be overwritten (one already playing from it)
      const ext = path.extname(to), base = to.slice(0, to.length - ext.length), sz = item.getTotalBytes();
      for (let k = 2; fs.existsSync(to) && k < 500; k++) { try { if (sz > 0 && fs.statSync(to).size === sz) { w.reuse = to; break; } } catch (err) {} to = base + ' (' + k + ')' + ext; }
    }
    if (w.reuse) {   // the same converted track is already there: use it, write nothing
      expect.delete(name); item.cancel();
      w.settle({ ok: true, at: path.relative(HOME(), to).split(path.sep).join(' › '), path: to, u: fwd(to) }); return;
    }
    item.setSavePath(to);
    item.once('done', (ev, state) => {
      expect.delete(name);
      if (state === 'completed') {
        w.settle({ ok: true, at: path.relative(HOME(), to).split(path.sep).join(' › '), path: to, u: fwd(to) });
        if (w.reveal) shell.showItemInFolder(to);
      } else w.settle({ ok: false, error: state === 'cancelled' ? 'declined' : 'The file couldn\'t be saved (' + state + ')' });
    });
  });
}
ipcMain.handle('ghz:expect', (e, name, sub, o) => { o = o || {}; want(String(name), sub == null ? null : String(sub), o.reveal, o.unique); return true; });
ipcMain.handle('ghz:wait', async (e, name) => { const w = expect.get(String(name)); return w ? w.done : { ok: false, error: 'No save is waiting' }; });
ipcMain.handle('ghz:openFolder', async (e, sub) => { const d = path.join(HOME(), safeSub(sub)); fs.mkdirSync(d, { recursive: true }); return shell.openPath(d); });
ipcMain.handle('ghz:reveal', (e, rel) => { const p = path.join(HOME(), safeSub(String(rel).split(' › ').join('/'))); if (fs.existsSync(p)) shell.showItemInFolder(p); return fs.existsSync(p); });
ipcMain.on('ghz:info', e => { e.returnValue = { platform: process.platform, version: app.getVersion(), home: HOME() }; });

/* ---- v690 (Mike): the app icon follows the App icon setting (a fixed logo or the menu theme), like the Android app.
   The window / taskbar icon changes at once; the desktop and Start menu shortcuts (and a taskbar pin, where Windows
   lets it) are pointed at the theme's .ico, which Windows may show only after a while or a restart. ---- */
const ICONS = () => app.isPackaged ? path.join(process.resourcesPath, 'icons') : path.join(__dirname, 'icons');
const ICON_FILE = () => path.join(app.getPath('userData'), 'icon.json');
const iconTheme = () => { try { const t = JSON.parse(fs.readFileSync(ICON_FILE(), 'utf8')).theme; return ['iii', 'vc', 'sa'].includes(t) ? t : 'iii'; } catch (e) { return 'iii'; } };
const iconPath = (t, ext) => path.join(ICONS(), t + '.' + (ext || (process.platform === 'win32' ? 'ico' : 'png')));
function shortcutsTo(t) {
  if (process.platform !== 'win32' || !app.isPackaged) return;
  const ico = iconPath(t, 'ico'), name = 'Ghz Tuner App.lnk', ad = app.getPath('appData');
  const links = [path.join(app.getPath('desktop'), name), path.join(ad, 'Microsoft', 'Windows', 'Start Menu', 'Programs', name),
    path.join(ad, 'Microsoft', 'Internet Explorer', 'Quick Launch', 'User Pinned', 'TaskBar', name)];
  for (const l of links) {
    try { if (!fs.existsSync(l)) continue; const cur = shell.readShortcutLink(l);
      if (cur.icon === ico || path.basename(cur.target || '').toLowerCase() !== path.basename(process.execPath).toLowerCase()) continue;   // already done, or not our shortcut
      shell.writeShortcutLink(l, 'update', { icon: ico, iconIndex: 0 }); } catch (e) {}
  }
}
function setTheme(t) {
  t = ['iii', 'vc', 'sa'].includes(t) ? t : 'iii';
  try { if (win && !win.isDestroyed() && fs.existsSync(iconPath(t))) win.setIcon(iconPath(t)); } catch (e) {}
  if (t === iconTheme() && !setTheme.first) return;
  setTheme.first = false;
  try { fs.writeFileSync(ICON_FILE(), JSON.stringify({ theme: t })); } catch (e) {}
  shortcutsTo(t);
}
setTheme.first = true;   // the first call after a start (or an update, which puts the shortcuts back to Liberty) checks the shortcuts
ipcMain.handle('ghz:icon', (e, t) => { setTheme(String(t || '')); return true; });

/* ---- the window ---- */
const STATE = () => path.join(app.getPath('userData'), 'window.json');
function loadState() { try { return JSON.parse(fs.readFileSync(STATE(), 'utf8')); } catch (e) { return {}; } }
function saveState(win) {
  try { const s = { ...win.getNormalBounds(), max: win.isMaximized(), full: win.isFullScreen() }; fs.writeFileSync(STATE(), JSON.stringify(s)); } catch (e) {}
}
let win = null;
/* ---- v691 (Mike): widget mode. The widget button on the face turns the window into just the radio face: no border, no
   background, see-through around the face. Hover shows glyphs at the corners and along the edges to resize it (in
   proportion, by zooming the page, so the face keeps its layout) and a faint frame to drag it by. Opening settings
   while it is a widget shows them full size in the middle of the face's screen, then it goes back to being a widget.
   Switching mode makes a new window (Windows can't add or remove a border on an open window); the radio is live on the
   clock, so it simply picks up where the broadcast is, and comes back on if it was on. ---- */
const WFILE = () => path.join(app.getPath('userData'), 'widget.json');
const WZ = [0.5, 2.5];
const WD0 = { on: false, top: false, zoom: 1, remember: true, vis: null };
let wd = (() => { try { return Object.assign({}, WD0, JSON.parse(fs.readFileSync(WFILE(), 'utf8'))); } catch (e) { return Object.assign({}, WD0); } })();
const wSave = () => { try { fs.writeFileSync(WFILE(), JSON.stringify({ on: wd.on, top: wd.top, zoom: wd.zoom, x: wd.x, y: wd.y, bw: wd.bw, bh: wd.bh, remember: wd.remember, vis: wd.vis, pops: wd.pops || {}, skip: !!wd.skip })); } catch (e) {} };
/* v693 (Mike): "Remember where the windows were" (on by default). Off: every start is the plain app window at its
   standard size, no widget, no visualizer window. */
const startFresh = !wd.remember;
if (startFresh) { wd.on = false; wd.vis = null; wd.x = wd.y = wd.bw = wd.bh = undefined; wd.zoom = 1; }   // v720: the widget at its standard size too
/* v720 (Mike): the app always starts in widget mode. With the intro on, it plays in the app window first and the page switches to the
   widget when it ends (introWidget); with Skip intro on (the page tells us, wd.skip) it opens as the widget straight away */
let introWidget = !wd.skip; wd.on = !!wd.skip;
/* v693 (Mike): in widget mode the visualizer pops out into a window of its own: move it to any screen, full screen
   there, and the radio (the widget) stays where it is. The page moves its visualizer screen into that window.
   v695 (Mike): Sharing and Radio Tabs pop out the same way (ghzshare, ghzft). */
const POPS = { ghzvis: { title: 'Ghz Tuner Visualizer', w: 960, h: 540, mw: 240, mh: 150 },
  ghzshare: { title: 'Ghz Tuner Files', w: 640, h: 720, mw: 360, mh: 420 },
  ghzft: { title: 'Ghz Tuner Radio Tabs', w: 560, h: 480, mw: 340, mh: 300, hx: 480 },   // v717 (Mike): only two options, so a shorter window (hx = tallest it comes back)
  ghzset: { title: 'Ghz Tuner Settings', w: 700, h: 860, mw: 380, mh: 480, bare: true },   // v697 (Mike): Settings in widget mode
  ghzinfo: { title: "What's Playing", w: 560, h: 380, mw: 320, mh: 220, bare: true } };   // v720 (Mike): bare = no title bar (their own X closes them)   // v706 (Mike): What's playing in widget mode   // v697 (Mike): Settings in widget mode
const popWins = {};   // frame name -> its open window
let visWin = null, visFrom = null;
const visState = () => { if (!visWin || visWin.isDestroyed()) return null;
  return { open: true, face: visFrom, full: visWin.isFullScreen(), b: visWin.ghzBg && visWin.ghzBgB ? visWin.ghzBgB : visWin.isFullScreen() ? (visWin.ghzB || visWin.getNormalBounds()) : visWin.getNormalBounds() }; };
function visKeep() { if (visWin && !visWin.isDestroyed()) { wd.vis = visState(); wSave(); } }
function popsClose() { for (const k of Object.keys(popWins)) { const p = popWins[k]; if (p && !p.isDestroyed()) p.close(); } }
let wExp = null, wRs = null, wBase = null, wMv = null;
const clampZ = z => Math.max(WZ[0], Math.min(WZ[1], z));
function onScreen(b) {   // keep at least part of the widget on a screen (a screen may have been unplugged)
  const { screen } = require('electron'), d = screen.getDisplayMatching(b), a = d.workArea;
  const x = Math.min(Math.max(b.x, a.x - b.width + 80), a.x + a.width - 80), y = Math.min(Math.max(b.y, a.y), a.y + a.height - 60);
  return { x: Math.round(x), y: Math.round(y), width: b.width, height: b.height };
}
/* v695 (Mike: switching to and from widget mode turned the radio off): the app's page lives in a view that moves from one
   window to the other, so it never reloads - the radio keeps playing through the switch. */
let page = null;
const appIcon = () => fs.existsSync(iconPath(iconTheme())) ? iconPath(iconTheme()) : path.join(WWW, 'icons', 'icon-512.png');
function layout() { if (!win || win.isDestroyed() || !page) return; const b = win.getContentBounds(); page.setBounds({ x: 0, y: 0, width: b.width, height: b.height }); }
function makePage() {
  page = new WebContentsView({ webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false,
    backgroundThrottling: false, spellcheck: false, autoplayPolicy: 'no-user-gesture-required' } });
  const wc = page.webContents;
  wc.on('did-finish-load', () => { wc.setZoomFactor(win && win.ghzWidget && !wExp ? clampZ(wd.zoom || 1) : 1); if (win && !win.isDestroyed() && !win.isVisible()) win.show(); });
  wc.on('page-title-updated', ev => ev.preventDefault());
  // links to other sites open in the normal browser; the pop-out windows (widget mode only) open here
  wc.setWindowOpenHandler(({ url, frameName }) => {
    const P = POPS[frameName];
    if (P && win && (!url || url === 'about:blank')) {   // v696: they stay open (and can come back at a start) in the normal window too
      const v = frameName === 'ghzvis' ? wd.vis && wd.vis.b : wd.pops && wd.pops[frameName];
      const ok = v && require('electron').screen.getAllDisplays().some(d => { const a = d.workArea; return v.x < a.x + a.width - 60 && v.x + v.width > a.x + 60 && v.y < a.y + a.height - 40 && v.y + v.height > a.y; });
      return { action: 'allow', overrideBrowserWindowOptions: Object.assign({ width: P.w, height: P.h, minWidth: P.mw, minHeight: P.mh, title: P.title, backgroundColor: '#000000',
        autoHideMenuBar: true, frame: !P.bare, transparent: false, resizable: true, maximizable: true, fullscreenable: frameName === 'ghzvis', hasShadow: true, alwaysOnTop: false, show: true,
        icon: appIcon() }, ok ? { x: v.x, y: v.y, width: v.width, height: P.hx ? Math.min(v.height, P.hx) : v.height } : {}) };
    }
    if (/^https?:|^mailto:/i.test(url)) shell.openExternal(url); return { action: 'deny' }; });
  wc.on('did-create-window', (cw, d) => {
    const name = d.frameName; if (!POPS[name]) return;
    if (popWins[name] && !popWins[name].isDestroyed() && popWins[name] !== cw) popWins[name].close();
    popWins[name] = cw; cw.setMenu(null);
    const keepB = () => { if (cw.isDestroyed() || cw.isFullScreen() || cw.ghzBg) return; cw.ghzB = cw.getNormalBounds(); if (name !== 'ghzvis') { wd.pops = Object.assign({}, wd.pops, { [name]: cw.ghzB }); wSave(); } };
    cw.on('moved', () => { keepB(); if (name === 'ghzvis') visKeep(); }); cw.on('resized', () => { keepB(); if (name === 'ghzvis') visKeep(); });
    cw.on('closed', () => { if (popWins[name] === cw) delete popWins[name]; });
    cw.ghzB = cw.getNormalBounds();
    if (name !== 'ghzvis') return;
    if (visWin && !visWin.isDestroyed() && visWin !== cw) visWin.close();
    visWin = cw;
    const tell = () => { if (page) page.webContents.send('ghz:visfs', cw.isFullScreen()); visKeep(); };
    cw.on('enter-full-screen', tell); cw.on('leave-full-screen', tell);
    cw.webContents.on('before-input-event', (ev, i) => { if (i.type === 'keyDown' && (i.key === 'F11' || (i.key === 'Escape' && cw.isFullScreen()))) { cw.setFullScreen(i.key === 'F11' ? !cw.isFullScreen() : false); ev.preventDefault(); } });
    cw.on('closed', () => { if (visWin === cw) { visWin = null; try { bgExitOff(); } catch (e) {} if (!quitting && !switching && !mainClosing) { wd.vis = null; wSave(); } } });
    if (wd.vis && wd.vis.full && wd.vis.open) setTimeout(() => !cw.isDestroyed() && cw.setFullScreen(true), 300);
    setTimeout(tell, 400);
    /* v703 (Mike): in widget mode the visualizer window always stays behind the radio - whenever it comes forward, the widget goes back on top of it */
    const under = () => setTimeout(() => { try { if (win && !win.isDestroyed() && win.ghzWidget && !wExp && !cw.isDestroyed() && !cw.ghzBg && win.isVisible() && !win.isMinimized()) win.moveTop(); } catch (e) {} }, 0);
    for (const ev of ['focus', 'show', 'restore', 'enter-full-screen', 'leave-full-screen']) cw.on(ev, under); under(); setTimeout(under, 500);
  });
  wc.on('will-navigate', (ev, url) => { if (!url.startsWith(ORIGIN)) { ev.preventDefault(); if (/^https?:|^mailto:/i.test(url)) shell.openExternal(url); } });
  // F11 full screen, F12 developer tools, Ctrl+R reload
  wc.on('before-input-event', (ev, i) => {
    if (i.type !== 'keyDown') return;
    if (i.key === 'F11' && win && !win.ghzWidget) { win.setFullScreen(!win.isFullScreen()); ev.preventDefault(); }
    else if (i.key === 'F12') { wc.toggleDevTools(); ev.preventDefault(); }
    else if ((i.control || i.meta) && !i.shift && i.key.toLowerCase() === 'r') { wc.reload(); ev.preventDefault(); }
    else if (i.control && i.key === '0' && win && win.ghzWidget) ev.preventDefault();   // no zooming by keys: the widget's size is its zoom
  });
  wc.on('zoom-changed', ev => ev.preventDefault && ev.preventDefault());
  wc.on('render-process-gone', (ev, d) => { if (d.reason !== 'clean-exit') setTimeout(() => !wc.isDestroyed() && wc.reload(), 1000); });
  wc.loadURL(ORIGIN + '/index.html');
}
let switching = false, mainClosing = false;
function createWindow() {
  const s = startFresh && !createWindow.n ? {} : loadState(), widget = wd.on, first = !createWindow.n; createWindow.n = 1;
  const opt = widget
    ? { width: Math.round((wd.bw || 820) * clampZ(wd.zoom || 1)), height: Math.round((wd.bh || 340) * clampZ(wd.zoom || 1)), x: wd.x, y: wd.y, frame: false, transparent: true, backgroundColor: '#00000000', hasShadow: false,
        resizable: false, maximizable: false, fullscreenable: false, alwaysOnTop: !!wd.top }
    : { width: s.width || 1280, height: s.height || 820, x: s.x, y: s.y, minWidth: 360, minHeight: 480, backgroundColor: '#000000', autoHideMenuBar: true };
  const w = new BaseWindow(Object.assign(opt, { title: 'Ghz Tuner App', show: false, icon: appIcon() }));
  w.ghzWidget = widget; win = w; wExp = null; wRs = null; wMv = null; if (!widget) wBase = null;
  Menu.setApplicationMenu(null); try { w.setMenu(null); } catch (e) {}
  if (!page) makePage();
  page.setBackgroundColor(widget ? '#00000000' : '#000000');
  w.contentView.addChildView(page); layout();
  for (const ev of ['resize', 'resized', 'maximize', 'unmaximize', 'enter-full-screen', 'leave-full-screen', 'restore', 'show']) w.on(ev, () => { if (win === w) layout(); });
  if (!widget) { if (s.max) w.maximize(); if (s.full) w.setFullScreen(true); }
  else if (wd.top) w.setAlwaysOnTop(true, 'floating');
  page.webContents.setZoomFactor(widget ? clampZ(wd.zoom || 1) : 1);
  w.on('focus', () => { if (win === w && page) page.webContents.focus(); });
  w.on('close', () => { if (win !== w || switching) return; if (!w.ghzWidget) saveState(w); visKeep(); mainClosing = true; w.ghzGone = true; popsClose(); });
  w.on('moved', () => { if (win === w && w.ghzWidget && !wExp && !wMv) { const b = w.getBounds(); wd.x = b.x; wd.y = b.y; wSave(); } });
  w.on('closed', () => { if (win === w && !switching) { win = null; app.quit(); } });
  if (!first) { w.show(); w.focus(); }   // the page is already there (a mode switch); the first window shows once the page has loaded
  return w;
}
const wOf = e => page && e.sender === page.webContents && win && !win.isDestroyed() ? win : null;
ipcMain.on('ghz:winfo', e => { if (!page || e.sender !== page.webContents) { e.returnValue = { on: false, top: false, quick: null, child: true }; return; }
  e.returnValue = { on: !!wd.on, top: !!wd.top, quick: null, remember: !!wd.remember, intro: introWidget, vis: wd.vis && wd.vis.open ? { face: wd.vis.face || null } : null }; });
ipcMain.on('ghz:wskip', (e, on) => { if (!!on !== !!wd.skip) { wd.skip = !!on; wSave(); } });   // v720: Skip intro, for the next start
ipcMain.handle('ghz:wremember', (e, on) => { wd.remember = !!on; wSave(); return wd.remember; });
ipcMain.handle('ghz:visfrom', (e, face) => { visFrom = face || null; visKeep(); return true; });
ipcMain.handle('ghz:visfull', (e, on) => { if (visWin && !visWin.isDestroyed()) visWin.setFullScreen(!!on); return true; });
/* v708 (Mike): the visualizer window as a moving desktop background, behind the desktop icons (Windows only). While it's on the
   window can't be clicked (the desktop gets the clicks), so the radio's Visualizer tab, the visualizer page's switch or closing the app
   turns it off again */
const DBG = require('./desktopbg');
/* v710 (Mike): clicks behind the desktop icons go to the desktop, so the way out is a small window of its own in the
   top-left corner: it shows for a few seconds when the mode starts, then whenever the mouse goes into that corner */
let bgExit = null, bgPoll = null;
const EXIT_HTML = '<!DOCTYPE html><html><head><style>html,body{margin:0;background:transparent;overflow:hidden;user-select:none}'
  + 'button{position:absolute;left:8px;top:8px;display:flex;align-items:center;gap:8px;height:36px;padding:0 14px 0 10px;border:1px solid rgba(255,255,255,.6);border-radius:18px;'
  + 'background:rgba(20,22,28,.9);color:#fff;font:13px Segoe UI,Tahoma,sans-serif;cursor:pointer;box-shadow:0 2px 8px rgba(0,0,0,.6)}button:hover{background:#2b6fd6;opacity:1}'
  + 'button{transition:opacity 1.6s}body.dim button{opacity:.2;transition-duration:2.4s}'
  + 'svg{width:16px;height:16px}</style></head><body><button onclick="console.log(\'ghz-bg-exit\')" title="Leave Desktop background">'
  + '<svg viewBox="0 0 16 16"><path d="M6 1.5v4.5H1.5M10 1.5v4.5h4.5M6 14.5V10H1.5M10 14.5V10h4.5" fill="none" stroke="#fff" stroke-width="1.8"/></svg>Exit desktop background</button></body></html>';
function bgExitOn(w, d) {
  bgExitOff();
  const { screen } = require('electron'), wa = d.bounds;
  bgExit = new BrowserWindow({ x: wa.x, y: wa.y, width: 250, height: 54, frame: false, transparent: true, resizable: false, movable: false, minimizable: false, maximizable: false,
    fullscreenable: false, skipTaskbar: true, alwaysOnTop: true, show: false, hasShadow: false, backgroundColor: '#00000000', webPreferences: { contextIsolation: true, sandbox: true } });
  bgExit.setAlwaysOnTop(true, 'screen-saver'); bgExit.setMenu(null);
  bgExit.loadURL('data:text/html;charset=utf-8,' + encodeURIComponent(EXIT_HTML));
  bgExit.webContents.on('console-message', (...a) => { const m = a[0] && a[0].message != null ? a[0].message : a[2]; if (m === 'ghz-bg-exit') setTimeout(() => visBgSet(false), 0); });
  /* v712 (Mike): it never goes away completely - it fades to faint, and lights up again near the corner */
  let until = Date.now() + 5000, shown = true;
  const show = on => { if (!bgExit || bgExit.isDestroyed() || on === shown) return; shown = on; bgExit.webContents.executeJavaScript(`document.body.classList.toggle('dim', ${!on})`).catch(() => {});
    try { bgExit.setIgnoreMouseEvents(!on); } catch (e) {} };   // faint = clicks go through to the desktop icons under it
  bgExit.once('ready-to-show', () => bgExit.showInactive());
  bgPoll = setInterval(() => { if (!bgExit || bgExit.isDestroyed()) return; const c = screen.getCursorScreenPoint();
    const inCorner = c.x >= wa.x && c.y >= wa.y && c.x < wa.x + 60 && c.y < wa.y + 60, onIt = c.x >= wa.x && c.y >= wa.y && c.x < wa.x + 250 && c.y < wa.y + 54;
    if (inCorner || onIt) until = Math.max(until, Date.now() + 2500);
    show(Date.now() < until); }, 200);
}
function bgExitOff() { clearInterval(bgPoll); bgPoll = null; if (bgExit && !bgExit.isDestroyed()) bgExit.destroy(); bgExit = null; }
let bgKeep = null;
async function visBgSet(on) {
  const w = visWin; if (!w || w.isDestroyed()) { bgExitOff(); return { on: false, ok: false }; }
  const { screen } = require('electron');
  if (on && !w.ghzBg) {
    if (w.isFullScreen()) {   // v714: wait until Windows has really left full screen, or it moves the window afterwards
      await new Promise(r => { let done = false; const go = () => { if (!done) { done = true; setTimeout(r, 350); } }; w.once('leave-full-screen', go); setTimeout(go, 1500); w.setFullScreen(false); });
      if (w.isDestroyed() || w.ghzBg) return { on: !!(w && !w.isDestroyed() && w.ghzBg), ok: true }; }
    w.ghzBgB = w.getNormalBounds(); const d = screen.getDisplayMatching(w.ghzBgB), r = screen.dipToScreenRect ? screen.dipToScreenRect(null, d.bounds) : d.bounds;
    w.ghzBg = true; w.setSkipTaskbar(true);
    if (!DBG.on(w, r)) { w.ghzBg = false; w.setSkipTaskbar(false); return { on: false, ok: false }; }
    try { bgExitOn(w, d); } catch (e) {}
    clearInterval(bgKeep); bgKeep = setInterval(() => { if (!w.isDestroyed() && w.ghzBg) DBG.keep(w, r); else { clearInterval(bgKeep); bgKeep = null; } }, 1000);
    if (page) page.webContents.send('ghz:visbgs', true); return { on: true, ok: true };
  }
  if (!on) { bgExitOff(); clearInterval(bgKeep); bgKeep = null; }
  if (!on && w.ghzBg) { DBG.off(w); w.ghzBg = false; w.setSkipTaskbar(false);
    /* v716 (Mike: sometimes came back smaller, in the narrow layout without the switch): Windows can still be settling the
       window's scale after it leaves the desktop, so the size is put back again until it holds; the icon is set again too */
    const B = w.ghzBgB, fix = () => { if (!B || w.isDestroyed() || w.ghzBg) return; const n = w.getBounds();
      if (Math.abs(n.width - B.width) > 2 || Math.abs(n.height - B.height) > 2 || Math.abs(n.x - B.x) > 2 || Math.abs(n.y - B.y) > 2) w.setBounds(B); };
    if (B) { w.setBounds(B); for (const t of [120, 400, 900, 1800]) setTimeout(fix, t); }
    try { w.setIcon(appIcon()); } catch (e) {}
    w.show(); w.focus();
    if (page) page.webContents.send('ghz:visbgs', false); }
  return { on: !!w.ghzBg, ok: true };
}
ipcMain.handle('ghz:visbg', (e, on) => visBgSet(on));
ipcMain.on('ghz:front', (e, name) => {   // v719 (Mike): a face button for a window that's already open brings it to the front
  const w = name === 'ghzvis' ? visWin : popWins[name]; if (!w || w.isDestroyed() || w.ghzBg) return;
  if (w.isMinimized()) w.restore(); w.show(); w.moveTop(); w.focus(); });
ipcMain.on('ghz:visbgok', e => { e.returnValue = process.platform === 'win32' && DBG.ok(); });
ipcMain.handle('ghz:wset', (e, on) => {   // into / out of widget mode: a new window (Windows can't add or remove a border on an open window), same page
  introWidget = false; const old = wOf(e); if (!old || !!on === !!wd.on) return false;
  if (!old.ghzWidget) saveState(old); else if (wExp) { const b = wExp; wd.x = b.x; wd.y = b.y; }
  switching = true;
  try {
    // v696 (Mike): only the radio face changes - a visualizer, Sharing or Radio Tabs window stays open and working
    wd.on = !!on; wSave();
    if (on && wd.x == null) { const b = old.getBounds(); wd.x = b.x + 40; wd.y = b.y + 40; }
    old.contentView.removeChildView(page);
    createWindow(); old.destroy();
  } finally { switching = false; }
  page.webContents.send('ghz:wmode', !!wd.on);
  return true;
});
ipcMain.handle('ghz:wtop', (e, top) => { wd.top = !!top; wSave(); if (win && win.ghzWidget) win.setAlwaysOnTop(wd.top, 'floating'); return wd.top; });
ipcMain.handle('ghz:wfit', (e, cw, ch) => {   // the page's size for the bare face (CSS px at zoom 1)
  const w = wOf(e); if (!w || !w.ghzWidget || wExp || wRs || wMv) return;
  wBase = { w: Math.max(100, +cw || 0), h: Math.max(60, +ch || 0) };
  if (wd.bw !== wBase.w || wd.bh !== wBase.h) { wd.bw = wBase.w; wd.bh = wBase.h; wSave(); }   /* v696 (Mike: after a restart the widget came up squeezed, like portrait): the next start opens at this size */
  const z = clampZ(wd.zoom || 1), b = w.getBounds();
  w.setBounds(onScreen({ x: b.x, y: b.y, width: Math.round(wBase.w * z), height: Math.round(wBase.h * z) }));
  page.webContents.setZoomFactor(z);
});
ipcMain.handle('ghz:wrs', (e, phase, d) => {   // resizing from an edge or corner: d = n, s, e, w, ne, nw, se, sw
  const w = wOf(e); if (!w || !w.ghzWidget || wExp || !wBase) return;
  const { screen } = require('electron'), p = screen.getCursorScreenPoint();
  if (phase === 'start') { wRs = { b: w.getBounds(), z: clampZ(wd.zoom || 1), p, d: String(d || 'se') }; return; }
  if (!wRs) return;
  if (phase === 'move') {
    const { b, z, d: dir } = wRs, dx = p.x - wRs.p.x, dy = p.y - wRs.p.y;
    const sx = dir.includes('e') ? (b.width + dx) / b.width : dir.includes('w') ? (b.width - dx) / b.width : null;
    const sy = dir.includes('s') ? (b.height + dy) / b.height : dir.includes('n') ? (b.height - dy) / b.height : null;
    const k = sx == null ? sy : sy == null ? sx : (Math.abs(sx - 1) > Math.abs(sy - 1) ? sx : sy);
    const wa = screen.getDisplayMatching(b).workArea;
    const nz = clampZ(Math.min(z * k, wa.width / wBase.w, wa.height / wBase.h)), W = Math.round(wBase.w * nz), H = Math.round(wBase.h * nz);
    const x = dir.includes('w') ? b.x + b.width - W : dir.includes('e') ? b.x : Math.round(b.x + (b.width - W) / 2);
    const y = dir.includes('n') ? b.y + b.height - H : dir.includes('s') ? b.y : Math.round(b.y + (b.height - H) / 2);
    wd.zoom = nz; page.webContents.setZoomFactor(nz); w.setBounds({ x, y, width: W, height: H });
    return;
  }
  wRs = null; const b = w.getBounds(); wd.x = b.x; wd.y = b.y; wSave();
});
/* v695 (Mike): moving the widget - the move glyph at the top of the face, or a desktop player's title bar. The window
   follows the mouse pointer (size kept, so Windows' scaling can't creep it bigger or smaller on the way). */
ipcMain.handle('ghz:wmv', (e, phase) => {
  const w = wOf(e); if (!w || !w.ghzWidget || wExp) return;
  const { screen } = require('electron'), p = screen.getCursorScreenPoint();
  if (phase === 'start') { wMv = { b: w.getBounds(), p }; return; }
  if (!wMv) return;
  if (phase === 'move') { const { b } = wMv; w.setBounds({ x: b.x + p.x - wMv.p.x, y: b.y + p.y - wMv.p.y, width: b.width, height: b.height }); return; }
  wMv = null; const b = w.getBounds(); wd.x = b.x; wd.y = b.y; wSave();
});
ipcMain.handle('ghz:quit', () => { app.quit(); return true; });   // v695: the widget's close button
ipcMain.handle('ghz:wexp', (e, on) => {   // settings open: full size in the middle of the face's screen; closed: back to the widget
  const w = wOf(e); if (!w || !w.ghzWidget) return;
  const { screen } = require('electron');
  if (on && !wExp) {
    wExp = w.getBounds(); const a = screen.getDisplayMatching(wExp).workArea;
    const W = Math.min(1180, Math.round(a.width * .92)), H = Math.min(860, Math.round(a.height * .92));
    page.webContents.setZoomFactor(1); w.setBounds({ x: Math.round(a.x + (a.width - W) / 2), y: Math.round(a.y + (a.height - H) / 2), width: W, height: H });
    w.focus();
  } else if (!on && wExp) {
    const b = wExp; wExp = null; page.webContents.setZoomFactor(clampZ(wd.zoom || 1)); w.setBounds(b);
  }
});

app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.show(); win.focus(); } });
let quitting = false;
app.on('before-quit', () => { quitting = true; visKeep(); });
app.on('will-quit', () => { try { if (page && !page.webContents.isDestroyed()) page.webContents.close(); } catch (e) {} });
app.on('window-all-closed', () => app.quit());

app.whenReady().then(() => {
  protocol.handle(SCHEME, serve);
  /* v708 (Mike: silent after the PC woke from sleep): tell the page so it opens the sound output again */
  try { const { powerMonitor } = require('electron'); for (const ev of ['resume']) powerMonitor.on(ev, () => { try { if (page && !page.webContents.isDestroyed()) page.webContents.send('ghz:resume', ev); } catch (e) {} }); } catch (e) {}
  const ses = session.defaultSession;
  hookDownloads(ses);
  // The radio asks for nothing unusual; keep the defaults but allow fullscreen, sound and keeping storage
  ses.setPermissionRequestHandler((wc, perm, cb) => cb(['fullscreen', 'media', 'persistent-storage', 'notifications', 'clipboard-sanitized-write', 'sensors', 'idle-detection', 'screen-wake-lock'].includes(perm)));
  createWindow();
});

// v694 (Mike): updates are manual only. Nothing asks GitHub at start or on a timer; the page's Check for updates button
// (Back End Tools > Updates) calls ghz:updCheck, and Download and install calls ghz:updGet.
let upd = null;
function updater() {
  if (upd) return upd;
  const { autoUpdater } = require('electron-updater');
  autoUpdater.autoDownload = false; autoUpdater.autoInstallOnAppQuit = false;
  autoUpdater.on('update-downloaded', async info => {
    const r = await dialog.showMessageBox(win, { type: 'info', buttons: ['Restart now', 'Later'], defaultId: 0, cancelId: 1,
      title: 'Ghz Tuner App', message: 'A new version (' + info.version + ') is ready.', detail: 'Restart the app to use it. Your stations, lineups and tracks stay as they are.' });
    if (r.response === 0) autoUpdater.quitAndInstall();
  });
  autoUpdater.on('error', () => {});
  return (upd = autoUpdater);
}
ipcMain.handle('ghz:updCheck', async () => {
  if (!app.isPackaged) return { error: 'not an installed copy' };
  try { const r = await updater().checkForUpdates(), v = r && r.updateInfo && r.updateInfo.version;
    return { version: v || app.getVersion(), newer: !!(v && r.isUpdateAvailable !== false && v !== app.getVersion()) };
  } catch (e) { return { error: (e && e.message) || String(e) }; }
});
ipcMain.handle('ghz:updGet', async () => {
  if (!app.isPackaged) return { error: 'not an installed copy' };
  try { await updater().downloadUpdate(); return { ok: true }; } catch (e) { return { error: (e && e.message) || String(e) }; }
});
