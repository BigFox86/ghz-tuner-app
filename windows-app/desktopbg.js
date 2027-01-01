// v708 (Mike): the visualizer window as a moving desktop background - it sits behind the desktop icons, above the wallpaper.
// Windows keeps the wallpaper in a window of class WorkerW (asked for with message 0x052C to Progman); a window made a child of
// that WorkerW shows between the wallpaper and the icons. Windows 11 24H2 moved that WorkerW inside Progman; both layouts are handled.
// Windows only; everywhere else (and if anything fails) on() returns false and the window stays as it is.
let U = null;
function api() {
  if (U !== null) return U;
  U = false;
  if (process.platform !== 'win32') return U;
  try {
    const koffi = require('koffi'), u = koffi.load('user32.dll');
    const RECT = koffi.struct('GHZ_RECT', { left: 'long', top: 'long', right: 'long', bottom: 'long' });
    U = {
      FindWindowW: u.func('__stdcall', 'FindWindowW', 'intptr', ['str16', 'str16']),
      FindWindowExW: u.func('__stdcall', 'FindWindowExW', 'intptr', ['intptr', 'intptr', 'str16', 'str16']),
      SendMessageTimeoutW: u.func('__stdcall', 'SendMessageTimeoutW', 'intptr', ['intptr', 'uint', 'uintptr', 'intptr', 'uint', 'uint', 'void *']),
      SetParent: u.func('__stdcall', 'SetParent', 'intptr', ['intptr', 'intptr']),
      GetWindowLongPtrW: u.func('__stdcall', 'GetWindowLongPtrW', 'intptr', ['intptr', 'int']),
      SetWindowLongPtrW: u.func('__stdcall', 'SetWindowLongPtrW', 'intptr', ['intptr', 'int', 'intptr']),
      SetWindowPos: u.func('__stdcall', 'SetWindowPos', 'bool', ['intptr', 'intptr', 'int', 'int', 'int', 'int', 'uint']),
      GetWindowRect: u.func('__stdcall', 'GetWindowRect', 'bool', ['intptr', koffi.out(koffi.pointer(RECT))]),
      ShowWindow: u.func('__stdcall', 'ShowWindow', 'bool', ['intptr', 'int'])
    };
  } catch (e) { U = false; }
  return U;
}
const hwndOf = w => { const b = w.getNativeWindowHandle(); return b.length >= 8 ? b.readBigInt64LE(0) : BigInt(b.readInt32LE(0)); };
const nz = h => h && BigInt(h) !== 0n;
// the WorkerW that holds the wallpaper, behind the icons
function wallHost(A) {
  const progman = A.FindWindowW('Progman', null); if (!nz(progman)) return null;
  A.SendMessageTimeoutW(progman, 0x052C, 0xD, 1, 0, 1000, null);   // ask Explorer to split the wallpaper off into its own WorkerW
  A.SendMessageTimeoutW(progman, 0x052C, 0, 0, 0, 1000, null);
  // older Windows: the icons (SHELLDLL_DefView) live in a top-level WorkerW; the wallpaper WorkerW is the next one after it
  let w = 0n, host = null;
  for (let i = 0; i < 400; i++) { w = A.FindWindowExW(0, w, 'WorkerW', null); if (!nz(w)) break;
    if (nz(A.FindWindowExW(w, 0, 'SHELLDLL_DefView', null))) { const n = A.FindWindowExW(0, w, 'WorkerW', null); if (nz(n)) host = n; break; } }
  if (host) return host;
  // Windows 11 24H2 and later: the icons and a WorkerW are both children of Progman; the WorkerW is the wallpaper layer
  const inner = A.FindWindowExW(progman, 0, 'WorkerW', null);
  return nz(inner) ? inner : null;
}
const GWL_STYLE = -16, WS_CHILD = 0x40000000n, WS_POPUP = 0x80000000n, WS_CAPTION = 0x00C00000n, WS_THICKFRAME = 0x00040000n, WS_SYSMENU = 0x00080000n, WS_MINMAX = 0x00030000n;
// put window w behind the icons, covering the screen it's on. rect = that screen in physical pixels
function on(w, rect) {
  const A = api(); if (!A) return false;
  try {
    const h = hwndOf(w), host = wallHost(A); if (!host) return false; w.ghzHost = host;
    const st = BigInt(A.GetWindowLongPtrW(h, GWL_STYLE));
    w.ghzBgSt = st;
    A.SetWindowLongPtrW(h, GWL_STYLE, ((st & ~(WS_POPUP | WS_CAPTION | WS_THICKFRAME | WS_SYSMENU | WS_MINMAX)) | WS_CHILD));
    if (!nz(A.SetParent(h, host))) { A.SetWindowLongPtrW(h, GWL_STYLE, st); return false; }
    const hr = {}; A.GetWindowRect(host, hr);
    A.SetWindowPos(h, 0, rect.x - (hr.left || 0), rect.y - (hr.top || 0), rect.width, rect.height, 0x0040 | 0x0020);   // SWP_SHOWWINDOW | SWP_FRAMECHANGED
    A.ShowWindow(h, 5);
    return true;
  } catch (e) { return false; }
}
function off(w) {
  const A = api(); if (!A) return false;
  try { const h = hwndOf(w); A.SetParent(h, 0); if (w.ghzBgSt != null) A.SetWindowLongPtrW(h, GWL_STYLE, w.ghzBgSt); w.ghzBgSt = null;
    A.SetWindowPos(h, 0, 0, 0, 0, 0, 0x0001 | 0x0002 | 0x0004 | 0x0020 | 0x0040); return true; } catch (e) { return false; }   // NOSIZE NOMOVE NOZORDER FRAMECHANGED SHOW
}
// v714: put it back where it belongs if anything moved it (Mike saw it pushed up off the screen once, with a menu open)
function keep(w, rect) {
  const A = api(); if (!A) return false;
  try { const h = hwndOf(w), me = {}, hr = {}; A.GetWindowRect(h, me); const host = w.ghzHost; if (!host) return false; A.GetWindowRect(host, hr);
    if (me.left === rect.x && me.top === rect.y && me.right - me.left === rect.width && me.bottom - me.top === rect.height) return true;
    A.SetWindowPos(h, 0, rect.x - (hr.left || 0), rect.y - (hr.top || 0), rect.width, rect.height, 0x0040 | 0x0010); return true;   // SHOWWINDOW | NOACTIVATE
  } catch (e) { return false; } }
module.exports = { on, off, keep, ok: () => !!api() };
