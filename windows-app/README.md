# Ghz Tuner App for Windows

The same app as the website and the Android app, installed on the PC in its own window (Electron, which uses the
same Chrome engine as the Android app). GitHub Actions (`.github/workflows/windows.yml`) builds it on every push
to `main` and puts the installer on the **windows-latest** release:

https://github.com/BigFox86/ghz-tuner-app/releases/download/windows-latest/ghz-tuner-setup.exe

The installed app checks that release by itself (at start and every 6 hours) and offers to restart into a new version.

## What is different from the website

- Its own window and taskbar icon. F11 = full screen, F12 = developer tools, Ctrl+R = reload.
- The radio keeps playing and keeps time when the window is minimised or hidden.
- Widget mode (v691): the widget button with the face's settings buttons makes the window just the bare face
  (frameless, see-through). Hover shows resize glyphs at the corners and edges (zooms the page, so the face keeps its
  layout, 0.5x-2.5x) and a faint frame to drag it by; settings open full size centred on its screen. Basic options >
  Widget mode: keep on top. Switching makes a new window (Windows can't add or remove a frame) and turns the radio
  back on if it was on. State in userData/widget.json.
- v695: the page lives in a WebContentsView that moves between the normal window and the widget window (BaseWindow), so
  switching never reloads it and the radio keeps playing. Widget: edges/corners resize (ghz:wrs), the move glyph and the desktop
  players' title bar move it (ghz:wmv), the X quits (ghz:quit). Sharing (ghzshare) and Radio Tabs (ghzft) pop out like the visualizer.
- Pop-out visualizer (v693): in widget mode a Visualizer tab opens the visualizer screen in its own window
  (window.open 'ghzvis'; the page moves its visualizer screen into it, same process, so it keeps drawing). Its full
  screen button fills the screen that window is on. Remember where the windows were (default on) restores both at start.
- Station, lineup and backup files it makes are saved to **Documents\Ghz Tuner** (Backups, Sync & Share\Stations,
  Sync & Share\Lineups, Sync & Share\Broadcasts, the same folders as the Android app), and File Explorer opens on them.
- Sharing (making station and lineup files) stays in this app. The page tells it apart by `window.ghzDesktop`
  (the Android app has `window.Capacitor`, the website neither).
- Tracks you add play from where they are on the computer (the app only remembers the path, like the Android app);
  a station, lineup or backup .zip you open is moved into Documents\Ghz Tuner and its tracks play from inside it.
  Converted tracks are saved to Documents\Ghz Tuner\Converted tracks. Tracks added before v689 stay in the app's storage.
- Saved stations, lineups and settings live in the app's own storage (`%APPDATA%\Ghz Tuner App`), separate from the
  browser version. To move them across: in the browser version make a backup **with audio** (Options > Basic options >
  Backups), then in this app choose Restore from a backup and pick that .zip.

## Files

- `main.js` - the window, the `ghz://app/` address the app's files are served from (with byte ranges, so tracks can
  start part way through), saving to Documents\Ghz Tuner, updates.
- `preload.js` - `window.ghzDesktop` for the page.
- `icons/` - one .ico/.png per menu theme (iii, vc, sa), made by `scripts/icons.py` from `splash/logo/`; installed beside the app (extraResources) so shortcuts can use them. The App icon setting switches the window icon and re-points the desktop, Start menu and taskbar-pin shortcuts.
- `scripts/prepare-www.mjs` - copies the site files from the repository root into `www/` (leaving out the service worker)
  and the icon into `build/`.

## Try it on a computer

    cd windows-app
    npm install
    npm start          # runs it from the source
    npm run dist       # makes dist\ghz-tuner-setup.exe (on Windows)

## Later

The same code can make a Linux app (`electron-builder --linux`, an AppImage) and a Mac app. An iPhone app would be
a separate wrapper like the Android one (Capacitor for iOS), built on a Mac.
