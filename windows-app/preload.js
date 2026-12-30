// What the Windows app adds to the page: window.ghzDesktop. The app's code checks for it to tell the
// Windows app apart from the Android app (window.Capacitor) and from the website (neither).
const { contextBridge, ipcRenderer } = require('electron');
const info = ipcRenderer.sendSync('ghz:info');
contextBridge.exposeInMainWorld('ghzDesktop', {
  platform: info.platform,          // 'win32' on Windows (later 'linux' / 'darwin')
  version: info.version,
  home: info.home,                  // Documents\Ghz Tuner
  // Saving: call expect(name, sub) right before the page downloads a file called name, then wait(name).
  // The file goes to Documents\Ghz Tuner\<sub>\<name>; wait() gives { ok, at: 'Sync & Share › Stations › x.zip', path } or { ok:false, error }.
  expect: (name, sub) => ipcRenderer.invoke('ghz:expect', String(name), sub == null ? null : String(sub)),
  wait: name => ipcRenderer.invoke('ghz:wait', String(name)),
  openFolder: sub => ipcRenderer.invoke('ghz:openFolder', sub == null ? '' : String(sub)),
  reveal: at => ipcRenderer.invoke('ghz:reveal', String(at))
});
