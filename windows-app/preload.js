// What the Windows app adds to the page: window.ghzDesktop. The app's code checks for it to tell the
// Windows app apart from the Android app (window.Capacitor) and from the website (neither).
const { contextBridge, ipcRenderer } = require('electron');
const info = ipcRenderer.sendSync('ghz:info'), wi = ipcRenderer.sendSync('ghz:winfo');
contextBridge.exposeInMainWorld('ghzDesktop', {
  platform: info.platform,          // 'win32' on Windows (later 'linux' / 'darwin')
  version: info.version,
  home: info.home,                  // Documents\Ghz Tuner
  // Saving: call expect(name, sub) right before the page downloads a file called name, then wait(name).
  // The file goes to Documents\Ghz Tuner\<sub>\<name>; wait() gives { ok, at: 'Sync & Share › Stations › x.zip', path } or { ok:false, error }.
  // opts: { reveal: false } = don't open File Explorer, { unique: true } = never overwrite a different file of the same name
  expect: (name, sub, opts) => ipcRenderer.invoke('ghz:expect', String(name), sub == null ? null : String(sub), opts || null),
  wait: name => ipcRenderer.invoke('ghz:wait', String(name)),
  openFolder: sub => ipcRenderer.invoke('ghz:openFolder', sub == null ? '' : String(sub)),
  reveal: at => ipcRenderer.invoke('ghz:reveal', String(at)),
  // v691: widget mode. on = this window is the widget, quick = { power } right after a switch (turn the radio back on)
  widget: {
    on: wi.on, top: wi.top, quick: wi.quick, remember: wi.remember, vis: wi.vis, child: !!wi.child,
    intro: !!wi.intro,                                              // v720: app window only for the intro, then the widget
    skip: on => ipcRenderer.send('ghz:wskip', !!on),

    setRemember: on => ipcRenderer.invoke('ghz:wremember', !!on),
    // v693: the pop-out visualizer window (the page opens it with window.open(..., 'ghzvis'))
    visFrom: face => ipcRenderer.invoke('ghz:visfrom', face == null ? null : String(face)),
    visFull: on => ipcRenderer.invoke('ghz:visfull', !!on),
    // v708: the visualizer window as a moving desktop background (behind the icons). bgOk = this Windows can do it
    bgOk: (() => { try { return !!ipcRenderer.sendSync('ghz:visbgok'); } catch (e) { return false; } })(),
    visBg: on => ipcRenderer.invoke('ghz:visbg', !!on),
    front: name => ipcRenderer.send('ghz:front', String(name || '')),   // v719: bring an open pop-out window to the front
    onVisBg: cb => ipcRenderer.on('ghz:visbgs', (e, on) => cb(!!on)),
    onVisFull: cb => ipcRenderer.on('ghz:visfs', (e, on) => cb(!!on)),
    set: on => ipcRenderer.invoke('ghz:wset', !!on),
    // v695: the switch no longer reloads the page; this tells it which mode the window is in now
    onMode: cb => ipcRenderer.on('ghz:wmode', (e, on) => cb(!!on)),
    move: phase => ipcRenderer.invoke('ghz:wmv', String(phase)),   // v695: 'start' / 'move' / 'end' - the window follows the mouse
    quit: () => ipcRenderer.invoke('ghz:quit'),                    // v695: the widget's close button
    setTop: top => ipcRenderer.invoke('ghz:wtop', !!top),
    fit: (w, h) => ipcRenderer.invoke('ghz:wfit', +w, +h),
    resize: (phase, d) => ipcRenderer.invoke('ghz:wrs', String(phase), String(d || '')),
    expand: on => ipcRenderer.invoke('ghz:wexp', !!on)
  },
  // v694: updates only when the user taps Check for updates. check() -> { version, newer } or { error }; install() downloads it,
  // then the app asks Restart now / Later.
  update: { check: () => ipcRenderer.invoke('ghz:updCheck'), install: () => ipcRenderer.invoke('ghz:updGet') },
  icon: theme => ipcRenderer.invoke('ghz:icon', String(theme)),   // v690: 'iii' | 'vc' | 'sa' - the window, taskbar and shortcut icon
  onResume: cb => ipcRenderer.on('ghz:resume', (e, why) => cb(String(why || 'wake'))),   // v708: Windows woke from sleep / the screen was unlocked
  // v689: tracks play from where they are on the disk, like the Android app. Same calls as its GhzFiles plugin,
  // so the page uses this as its GF: pick({mimes, multiple}) -> {files:[{u, size, type, name}]},
  // exists({list}) -> {missing}, adopt({u, name}) -> {u, name, to} (keeps a received .zip in Documents\Ghz Tuner)
  files: {
    desktop: true,
    pick: o => ipcRenderer.invoke('ghz:pick', o || {}),
    exists: o => ipcRenderer.invoke('ghz:exists', o || {}),
    adopt: o => ipcRenderer.invoke('ghz:adopt', o || {})
  }
});
