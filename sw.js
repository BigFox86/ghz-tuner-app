// network first: always the newest app when online, the last copy when offline
const C = 'ghz-v1';
self.addEventListener('install', e => self.skipWaiting());
self.addEventListener('activate', e => e.waitUntil(self.clients.claim()));
self.addEventListener('fetch', e => {
  const r = e.request; if (r.method !== 'GET' || new URL(r.url).origin !== location.origin) return;
  if (r.headers.has('range')) return;
  e.respondWith(fetch(r).then(res => { if (res.ok && res.status === 200) { const c = res.clone(); caches.open(C).then(x => x.put(r, c)); } return res; })
    .catch(() => caches.match(r).then(m => m || Response.error())));
});
