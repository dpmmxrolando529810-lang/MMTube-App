const CACHE_NAME = 'mmtube-pwa-v4';
const ASSETS = ['./', './index.html', './styles.css', './app.js', './manifest.json', './icon.svg'];

self.addEventListener('install', (event) => {
  self.skipWaiting();
  event.waitUntil(caches.open(CACHE_NAME).then((cache) => cache.addAll(ASSETS)));
});

self.addEventListener('activate', (event) => {
  event.waitUntil((async () => {
    if (self.registration.navigationPreload) {
      await self.registration.navigationPreload.enable().catch(() => {});
    }
    const keys = await caches.keys();
    await Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)));
    await self.clients.claim();
  })());
});

// 2026 Zero-Stall Stale-While-Revalidate + Navigation Preload (~10ms instant local open)
self.addEventListener('fetch', (event) => {
  if (event.request.method !== 'GET') return;
  const url = new URL(event.request.url);
  if (url.origin !== self.location.origin) return;

  event.respondWith((async () => {
    const cache = await caches.open(CACHE_NAME);
    const cached = await cache.match(event.request);
    const networkPromise = (async () => {
      try {
        const preloaded = event.request.mode === 'navigate' ? await event.preloadResponse : null;
        const res = preloaded || await fetch(event.request);
        if (res && res.ok) cache.put(event.request, res.clone());
        return res;
      } catch {
        return cached;
      }
    })();
    return cached || networkPromise;
  })());
});
