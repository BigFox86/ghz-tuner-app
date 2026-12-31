// Ghz Tuner App for Windows: the same web app as the site and the Android app, in its own window.
// The app's files are served from the install folder at ghz://app/ (a fixed address, so saved stations,
// lineups and tracks stay put between starts). Station, lineup and backup files the app makes are saved
// to Documents\Ghz Tuner, like the Android app.
const { app, BrowserWindow, protocol, session, ipcMain, shell, dialog, Menu } = require('electron');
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
const wSave = () => { try { fs.writeFileSync(WFILE(), JSON.stringify({ on: wd.on, top: wd.top, zoom: wd.zoom, x: wd.x, y: wd.y, remember: wd.remember, vis: wd.vis })); } catch (e) {} };
/* v693 (Mike): "Remember where the windows were" (on by default). Off: every start is the plain app window at its
   standard size, no widget, no visualizer window. */
const startFresh = !wd.remember;
if (startFresh) { wd.on = false; wd.vis = null; }
/* v693 (Mike): in widget mode the visualizer pops out into a window of its own: move it to any screen, full screen
   there, and the radio (the widget) stays where it is. The page moves its visualizer screen into that window. */
let visWin = null, visFrom = null;
const visState = () => { if (!visWin || visWin.isDestroyed()) return null;
  return { open: true, face: visFrom, full: visWin.isFullScreen(), b: visWin.isFullScreen() ? (visWin.ghzB || visWin.getNormalBounds()) : visWin.getNormalBounds() }; };
function visKeep() { if (visWin && !visWin.isDestroyed()) { wd.vis = visState(); wSave(); } }
let quick = null, wExp = null, wRs = null, wBase = null;   // quick: { power } handed to the new page after a mode switch
const clampZ = z => Math.max(WZ[0], Math.min(WZ[1], z));
function onScreen(b) {   // keep at least part of the widget on a screen (a screen may have been unplugged)
  const { screen } = require('electron'), d = screen.getDisplayMatching(b), a = d.workArea;
  const x = Math.min(Math.max(b.x, a.x - b.width + 80), a.x + a.width - 80), y = Math.min(Math.max(b.y, a.y), a.y + a.height - 60);
  return { x: Math.round(x), y: Math.round(y), width: b.width, height: b.height };
}
function createWindow() {
  const s = startFresh && !createWindow.n ? {} : loadState(), widget = wd.on; createWindow.n = 1;
  const opt = widget
    ? { width: 820, height: 340, x: wd.x, y: wd.y, frame: false, transparent: true, backgroundColor: '#00000000', hasShadow: false,
        resizable: false, maximizable: false, fullscreenable: false, alwaysOnTop: !!wd.top }
    : { width: s.width || 1280, height: s.height || 820, x: s.x, y: s.y, minWidth: 360, minHeight: 480, backgroundColor: '#000000', autoHideMenuBar: true };
  const w = new BrowserWindow(Object.assign(opt, {
    title: 'Ghz Tuner App', show: false,
    icon: fs.existsSync(iconPath(iconTheme())) ? iconPath(iconTheme()) : path.join(WWW, 'icons', 'icon-512.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false,
      backgroundThrottling: false, spellcheck: false, autoplayPolicy: 'no-user-gesture-required' }
  }));
  w.ghzWidget = widget; win = w; wExp = null; wRs = null; wBase = null;
  Menu.setApplicationMenu(null);
  if (!widget) { if (s.max) w.maximize(); if (s.full) w.setFullScreen(true); }
  else { w.webContents.setZoomFactor(clampZ(wd.zoom || 1)); if (wd.top) w.setAlwaysOnTop(true, 'floating'); }
  w.webContents.on('did-finish-load', () => { if (w.ghzWidget) w.webContents.setZoomFactor(wExp ? 1 : clampZ(wd.zoom || 1)); });
  w.once('ready-to-show', () => w.show());
  w.on('close', () => { if (!w.ghzWidget) saveState(w); });
  w.on('moved', () => { if (w.ghzWidget && !wExp) { const b = w.getBounds(); wd.x = b.x; wd.y = b.y; wSave(); } });
  w.webContents.on('page-title-updated', ev => ev.preventDefault());
  // links to other sites open in the normal browser
  w.webContents.setWindowOpenHandler(({ url, frameName }) => {
    if (frameName === 'ghzvis' && w.ghzWidget && (!url || url === 'about:blank')) {   // v693: the visualizer window
      const v = wd.vis && wd.vis.b, ok = v && require('electron').screen.getAllDisplays().some(d => { const a = d.workArea; return v.x < a.x + a.width - 60 && v.x + v.width > a.x + 60 && v.y < a.y + a.height - 40 && v.y + v.height > a.y; });
      return { action: 'allow', overrideBrowserWindowOptions: Object.assign({ width: 960, height: 540, minWidth: 240, minHeight: 150, title: 'Ghz Tuner Visualizer', backgroundColor: '#000000',
        autoHideMenuBar: true, frame: true, transparent: false, resizable: true, maximizable: true, fullscreenable: true, hasShadow: true, alwaysOnTop: false, show: true,
        icon: fs.existsSync(iconPath(iconTheme())) ? iconPath(iconTheme()) : undefined }, ok ? { x: v.x, y: v.y, width: v.width, height: v.height } : {}) };
    }
    if (/^https?:|^mailto:/i.test(url)) shell.openExternal(url); return { action: 'deny' }; });
  w.webContents.on('did-create-window', (cw, d) => {
    if (d.frameName !== 'ghzvis') return;
    if (visWin && !visWin.isDestroyed() && visWin !== cw) visWin.close();
    visWin = cw; cw.setMenu(null);
    const tell = () => { if (!w.isDestroyed()) w.webContents.send('ghz:visfs', cw.isFullScreen()); visKeep(); };
    cw.on('enter-full-screen', tell); cw.on('leave-full-screen', tell);
    cw.on('moved', () => { if (!cw.isFullScreen()) cw.ghzB = cw.getNormalBounds(); visKeep(); }); cw.on('resized', () => { if (!cw.isFullScreen()) cw.ghzB = cw.getNormalBounds(); visKeep(); });
    cw.webContents.on('before-input-event', (ev, i) => { if (i.type === 'keyDown' && (i.key === 'F11' || (i.key === 'Escape' && cw.isFullScreen()))) { cw.setFullScreen(i.key === 'F11' ? !cw.isFullScreen() : false); ev.preventDefault(); } });
    cw.on('closed', () => { if (visWin === cw) { visWin = null; if (!quitting && !w.isDestroyed() && !w.ghzGone) { wd.vis = null; wSave(); } } });
    cw.ghzB = cw.getNormalBounds();
    if (wd.vis && wd.vis.full && wd.vis.open) setTimeout(() => !cw.isDestroyed() && cw.setFullScreen(true), 300);
    setTimeout(tell, 400);
  });
  w.on('close', () => { if (w.ghzWidget && visWin && !visWin.isDestroyed()) { visKeep(); w.ghzGone = true; visWin.close(); } });
  w.webContents.on('will-navigate', (ev, url) => { if (!url.startsWith(ORIGIN)) { ev.preventDefault(); if (/^https?:|^mailto:/i.test(url)) shell.openExternal(url); } });
  // F11 full screen, F12 developer tools, Ctrl+R reload
  w.webContents.on('before-input-event', (ev, i) => {
    if (i.type !== 'keyDown') return;
    if (i.key === 'F11' && !w.ghzWidget) { w.setFullScreen(!w.isFullScreen()); ev.preventDefault(); }
    else if (i.key === 'F12') { w.webContents.toggleDevTools(); ev.preventDefault(); }
    else if ((i.control || i.meta) && !i.shift && i.key.toLowerCase() === 'r') { w.webContents.reload(); ev.preventDefault(); }
    else if (i.control && i.key === '0' && w.ghzWidget) ev.preventDefault();   // no zooming by keys: the widget's size is its zoom
  });
  w.webContents.on('zoom-changed', ev => ev.preventDefault && ev.preventDefault());
  w.webContents.on('render-process-gone', (ev, d) => { if (d.reason !== 'clean-exit') setTimeout(() => !w.isDestroyed() && w.webContents.reload(), 1000); });
  w.loadURL(ORIGIN + '/index.html');
  return w;
}
const wOf = e => { const w = BrowserWindow.fromWebContents(e.sender); return w && w === win ? w : null; };
ipcMain.on('ghz:winfo', e => { const w = BrowserWindow.fromWebContents(e.sender); if (w && w !== win) { e.returnValue = { on: false, top: false, quick: null, child: true }; return; }
  e.returnValue = { on: !!wd.on, top: !!wd.top, quick, remember: !!wd.remember, vis: wd.on && wd.vis && wd.vis.open ? { face: wd.vis.face || null } : null }; quick = null; });
ipcMain.handle('ghz:wremember', (e, on) => { wd.remember = !!on; wSave(); return wd.remember; });
ipcMain.handle('ghz:visfrom', (e, face) => { visFrom = face || null; visKeep(); return true; });
ipcMain.handle('ghz:visfull', (e, on) => { if (visWin && !visWin.isDestroyed()) visWin.setFullScreen(!!on); return true; });
ipcMain.handle('ghz:wset', (e, on, power) => {   // into / out of widget mode
  const old = wOf(e); if (!old || !!on === !!wd.on) return false;
  if (!old.ghzWidget) saveState(old);
  old.ghzGone = true; if (visWin && !visWin.isDestroyed()) visWin.close(); wd.vis = null;   // the visualizer goes back into the player
  wd.on = !!on; wSave(); quick = { power: !!power };
  if (on && wd.x == null) { const b = old.getBounds(); wd.x = b.x + 40; wd.y = b.y + 40; }
  createWindow(); old.destroy(); return true;
});
ipcMain.handle('ghz:wtop', (e, top) => { wd.top = !!top; wSave(); if (win && win.ghzWidget) win.setAlwaysOnTop(wd.top, 'floating'); return wd.top; });
ipcMain.handle('ghz:wfit', (e, cw, ch) => {   // the page's size for the bare face (CSS px at zoom 1)
  const w = wOf(e); if (!w || !w.ghzWidget || wExp || wRs) return;
  wBase = { w: Math.max(100, +cw || 0), h: Math.max(60, +ch || 0) };
  const z = clampZ(wd.zoom || 1), b = w.getBounds();
  w.setBounds(onScreen({ x: b.x, y: b.y, width: Math.round(wBase.w * z), height: Math.round(wBase.h * z) }));
});
ipcMain.handle('ghz:wrs', (e, phase, d) => {   // resizing from a glyph: d = n, s, e, w, ne, nw, se, sw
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
    wd.zoom = nz; w.webContents.setZoomFactor(nz); w.setBounds({ x, y, width: W, height: H });
    return;
  }
  wRs = null; const b = w.getBounds(); wd.x = b.x; wd.y = b.y; wSave();
});
ipcMain.handle('ghz:wexp', (e, on) => {   // settings open: full size in the middle of the face's screen; closed: back to the widget
  const w = wOf(e); if (!w || !w.ghzWidget) return;
  const { screen } = require('electron');
  if (on && !wExp) {
    wExp = w.getBounds(); const a = screen.getDisplayMatching(wExp).workArea;
    const W = Math.min(1180, Math.round(a.width * .92)), H = Math.min(860, Math.round(a.height * .92));
    w.webContents.setZoomFactor(1); w.setBounds({ x: Math.round(a.x + (a.width - W) / 2), y: Math.round(a.y + (a.height - H) / 2), width: W, height: H });
    w.focus();
  } else if (!on && wExp) {
    const b = wExp; wExp = null; w.webContents.setZoomFactor(clampZ(wd.zoom || 1)); w.setBounds(b);
  }
});

app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.show(); win.focus(); } });
let quitting = false;
app.on('before-quit', () => { quitting = true; visKeep(); });
app.on('window-all-closed', () => app.quit());

app.whenReady().then(() => {
  protocol.handle(SCHEME, serve);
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
