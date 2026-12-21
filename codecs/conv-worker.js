/* Ghz Tuner sound converter worker (v612). Runs ghzconv.wasm (FFmpeg, LGPL, sound only) on one file:
   keeps only the sound track; copies it when the phone's player can already play that kind of sound,
   otherwise turns it into AAC (.m4a). Message in: { base, src: {blob} | {url}, size, mode: 'auto'|'aac', probe, kbps }.
   Messages out: { info }, { prog: seconds, dur }, then { probed, info } / { done: true, blob, type, ext, how, info, dur } / { err, rd (a read failed) }. */
'use strict';
let M = null;
const PAGE = 4 << 20;
const COPY = { mp3: ['mp3', 'mp3', 'audio/mpeg'], aac: ['ipod', 'm4a', 'audio/mp4'], flac: ['flac', 'flac', 'audio/flac'], opus: ['webm', 'webm', 'audio/webm'], vorbis: ['webm', 'webm', 'audio/webm'] };
function reader(src) {
  if (src.blob) { const fr = new FileReaderSync(); return (off, len) => new Uint8Array(fr.readAsArrayBuffer(src.blob.slice(off, off + len))); }
  return (off, len) => {   // a phone file read in place (native app): ask the app's own file server for that piece
    const x = new XMLHttpRequest(), u = new URL(src.url), o = (+u.searchParams.get('o') || 0) + off;
    u.searchParams.set('o', String(o)); u.searchParams.set('l', String(len));
    x.open('GET', u.href, false); x.responseType = 'arraybuffer'; x.send();
    if (x.status < 200 || x.status > 299) throw new Error('read failed (' + x.status + ')');
    return new Uint8Array(x.response);
  };
}
function out() {
  const pages = []; let end = 0;
  return {
    write(off, bytes) {
      let i = 0;
      while (i < bytes.length) { const p = Math.floor((off + i) / PAGE), o = (off + i) % PAGE, n = Math.min(bytes.length - i, PAGE - o);
        while (pages.length <= p) pages.push(new Uint8Array(PAGE));
        pages[p].set(bytes.subarray(i, i + n), o); i += n; }
      end = Math.max(end, off + bytes.length);
    },
    blob(type) { const parts = []; for (let p = 0; p * PAGE < end; p++) parts.push(pages[p].subarray(0, Math.min(PAGE, end - p * PAGE))); return new Blob(parts, { type }); },
    get size() { return end; }
  };
}
async function load(base) {
  if (M) return M;
  importScripts(base + 'ghzconv.js');
  M = await GhzConv({ locateFile: f => base + f });
  return M;
}
async function run(d) {
  const m = await load(d.base);
  const read = reader(d.src); let info = {}, o = null, err = '', rd = false;
  m.readAt = (off, buf, len) => { try { const b = read(off, len); m.HEAPU8.set(b, buf); return b.length; } catch (e) { rd = true; err = String(e && e.message || e); return -1; } };
  m.writeAt = (off, buf, len) => o.write(off, m.HEAPU8.subarray(buf, buf + len));
  m.info = s => { const j = JSON.parse(s); Object.assign(info, j); };
  m.progress = t => { postMessage({ prog: t, dur: info.dur || 0 }); return false; };
  m.log = s => { if (!/^\s*$/.test(s)) err = err || s.trim(); };
  const open = () => { info = {}; return m._ghz_open(d.size); };
  if (open() !== 0) { m._ghz_close(); return { err: rd ? err : info.err || err || 'couldn\'t read this file', info, rd }; }
  postMessage({ info });
  if (d.probe) { m._ghz_close(); return { probed: true, info }; }
  const first = Object.assign({}, info), c = COPY[info.codec];
  if (c && d.mode !== 'aac') {
    o = out(); const name = m.stringToNewUTF8(c[0]), r = m._ghz_copy(name); m._free(name);
    if (r === 0 && o.size > 0) { m._ghz_close(); return { done: true, blob: o.blob(c[2]), type: c[2], ext: c[1], how: 'copy', info: first, dur: first.dur }; }
    if (r === -99) { m._ghz_close(); return { err: 'stopped' }; }
    if (open() !== 0) { m._ghz_close(); return { err: info.err || err || 'couldn\'t read this file', info }; }
  }
  if (!info.dec) { m._ghz_close(); return { err: 'this kind of sound (' + info.codec + ') can\'t be decoded', info: first }; }
  o = out(); const r = m._ghz_aac(d.kbps || 192);
  m._ghz_close();
  if (r === -99) return { err: 'stopped' };
  if (r !== 0 || !o.size) return { err: err || 'converting failed (' + r + ')', info: first, rd };
  return { done: true, blob: o.blob('audio/mp4'), type: 'audio/mp4', ext: 'm4a', how: 'aac', info: first, dur: info.out || first.dur };
}
onmessage = e => {
  run(e.data).then(r => postMessage(r), x => postMessage({ err: String(x && x.message || x) }));
};
