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

/* ---- the app's own files, with byte ranges (the radio joins tracks part way through) ---- */
function serve(req) {
  const u = new URL(req.url);
  let rel = decodeURIComponent(u.pathname).replace(/^\/+/, '') || 'index.html';
  const file = path.normalize(path.join(WWW, rel));
  if (!file.startsWith(WWW + path.sep) && file !== WWW) return new Response('Not allowed', { status: 403 });
  let st; try { st = fs.statSync(file); if (st.isDirectory()) return new Response('Not found', { status: 404 }); }
  catch (e) { return new Response('Not found', { status: 404 }); }
  const type = MIME[path.extname(file).toLowerCase()] || 'application/octet-stream';
  const head = { 'Content-Type': type, 'Accept-Ranges': 'bytes', 'Cache-Control': 'no-cache' };
  const range = req.headers.get('range'), size = st.size;
  const m = range && /bytes=(\d*)-(\d*)/.exec(range);
  if (m && size) {
    let a = m[1] === '' ? Math.max(0, size - (+m[2] || 0)) : +m[1], b = m[1] !== '' && m[2] !== '' ? Math.min(+m[2], size - 1) : size - 1;
    if (a >= size || a > b) return new Response(null, { status: 416, headers: { 'Content-Range': 'bytes */' + size } });
    return new Response(Readable.toWeb(fs.createReadStream(file, { start: a, end: b })), { status: 206,
      headers: { ...head, 'Content-Range': `bytes ${a}-${b}/${size}`, 'Content-Length': String(b - a + 1) } });
  }
  if (req.method === 'HEAD') return new Response(null, { status: 200, headers: { ...head, 'Content-Length': String(size) } });
  return new Response(Readable.toWeb(fs.createReadStream(file)), { status: 200, headers: { ...head, 'Content-Length': String(size) } });
}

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
function want(name, sub) {
  let settle; const done = new Promise(r => { settle = r; });
  expect.set(name, { sub: sub == null ? guessSub(name) : sub, done, settle });
}
function hookDownloads(ses) {
  ses.on('will-download', (e, item) => {
    const name = item.getFilename();
    if (!expect.has(name)) want(name, null);
    const w = expect.get(name), dir = path.join(HOME(), safeSub(w.sub));
    try { fs.mkdirSync(dir, { recursive: true }); } catch (err) {}
    const to = path.join(dir, name.replace(/[<>:"/\\|?*\x00-\x1f]/g, '_'));
    item.setSavePath(to);
    item.once('done', (ev, state) => {
      expect.delete(name);
      if (state === 'completed') {
        w.settle({ ok: true, at: path.relative(HOME(), to).split(path.sep).join(' › '), path: to });
        if (w.reveal !== false) shell.showItemInFolder(to);
      } else w.settle({ ok: false, error: state === 'cancelled' ? 'declined' : 'The file couldn\'t be saved (' + state + ')' });
    });
  });
}
ipcMain.handle('ghz:expect', (e, name, sub) => { want(String(name), sub == null ? null : String(sub)); return true; });
ipcMain.handle('ghz:wait', async (e, name) => { const w = expect.get(String(name)); return w ? w.done : { ok: false, error: 'No save is waiting' }; });
ipcMain.handle('ghz:openFolder', async (e, sub) => { const d = path.join(HOME(), safeSub(sub)); fs.mkdirSync(d, { recursive: true }); return shell.openPath(d); });
ipcMain.handle('ghz:reveal', (e, rel) => { const p = path.join(HOME(), safeSub(String(rel).split(' › ').join('/'))); if (fs.existsSync(p)) shell.showItemInFolder(p); return fs.existsSync(p); });
ipcMain.on('ghz:info', e => { e.returnValue = { platform: process.platform, version: app.getVersion(), home: HOME() }; });

/* ---- the window ---- */
const STATE = () => path.join(app.getPath('userData'), 'window.json');
function loadState() { try { return JSON.parse(fs.readFileSync(STATE(), 'utf8')); } catch (e) { return {}; } }
function saveState(win) {
  try { const s = { ...win.getNormalBounds(), max: win.isMaximized(), full: win.isFullScreen() }; fs.writeFileSync(STATE(), JSON.stringify(s)); } catch (e) {}
}
let win = null;
function createWindow() {
  const s = loadState();
  win = new BrowserWindow({
    width: s.width || 1280, height: s.height || 820, x: s.x, y: s.y, minWidth: 360, minHeight: 480,
    title: 'Ghz Tuner App', backgroundColor: '#000000', autoHideMenuBar: true, show: false,
    icon: path.join(WWW, 'icons', 'icon-512.png'),
    webPreferences: { preload: path.join(__dirname, 'preload.js'), contextIsolation: true, sandbox: true, nodeIntegration: false,
      backgroundThrottling: false, spellcheck: false, autoplayPolicy: 'no-user-gesture-required' }
  });
  Menu.setApplicationMenu(null);
  if (s.max) win.maximize();
  if (s.full) win.setFullScreen(true);
  win.once('ready-to-show', () => win.show());
  win.on('close', () => saveState(win));
  win.webContents.on('page-title-updated', ev => ev.preventDefault());
  // links to other sites open in the normal browser
  win.webContents.setWindowOpenHandler(({ url }) => { if (/^https?:|^mailto:/i.test(url)) shell.openExternal(url); return { action: 'deny' }; });
  win.webContents.on('will-navigate', (ev, url) => { if (!url.startsWith(ORIGIN)) { ev.preventDefault(); if (/^https?:|^mailto:/i.test(url)) shell.openExternal(url); } });
  // F11 full screen, F12 developer tools, Ctrl+R reload
  win.webContents.on('before-input-event', (ev, i) => {
    if (i.type !== 'keyDown') return;
    if (i.key === 'F11') { win.setFullScreen(!win.isFullScreen()); ev.preventDefault(); }
    else if (i.key === 'F12') { win.webContents.toggleDevTools(); ev.preventDefault(); }
    else if ((i.control || i.meta) && !i.shift && i.key.toLowerCase() === 'r') { win.webContents.reload(); ev.preventDefault(); }
  });
  win.webContents.on('render-process-gone', (ev, d) => { if (d.reason !== 'clean-exit') setTimeout(() => win && !win.isDestroyed() && win.webContents.reload(), 1000); });
  win.loadURL(ORIGIN + '/index.html');
}

app.on('second-instance', () => { if (win) { if (win.isMinimized()) win.restore(); win.show(); win.focus(); } });
app.on('window-all-closed', () => app.quit());

app.whenReady().then(() => {
  protocol.handle(SCHEME, serve);
  const ses = session.defaultSession;
  hookDownloads(ses);
  // The radio asks for nothing unusual; keep the defaults but allow fullscreen, sound and keeping storage
  ses.setPermissionRequestHandler((wc, perm, cb) => cb(['fullscreen', 'media', 'persistent-storage', 'notifications', 'clipboard-sanitized-write', 'sensors', 'idle-detection', 'screen-wake-lock'].includes(perm)));
  createWindow();
  if (app.isPackaged) {
    try {
      const { autoUpdater } = require('electron-updater');
      autoUpdater.autoDownload = true;
      autoUpdater.on('update-downloaded', async info => {
        const r = await dialog.showMessageBox(win, { type: 'info', buttons: ['Restart now', 'Later'], defaultId: 0, cancelId: 1,
          title: 'Ghz Tuner App', message: 'A new version (' + info.version + ') is ready.', detail: 'Restart the app to use it. Your stations, lineups and tracks stay as they are.' });
        if (r.response === 0) autoUpdater.quitAndInstall();
      });
      autoUpdater.on('error', () => {});
      autoUpdater.checkForUpdates().catch(() => {});
      setInterval(() => autoUpdater.checkForUpdates().catch(() => {}), 6 * 3600 * 1000);
    } catch (e) {}
  }
});
