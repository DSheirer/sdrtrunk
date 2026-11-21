// Service worker for the installable web app.  It keeps a copy of the page's own files (HTML, styles, scripts and
// icons) so the app opens, and says sdrtrunk can't be reached, when this device is offline.  The network always comes
// first, so a newer sdrtrunk's files are used as soon as they're served.  It never stores calls, audio, events or any
// other API data: those requests aren't touched.
const CACHE = 'sdrtrunk-app-v1';
const SHELL = /^\/(index\.html|app\.css|themes\.css|manifest\.json|js\/.*\.js|icons\/.*|images\/sdrtrunk\/.*)?$/;

self.addEventListener('install', () => self.skipWaiting());

self.addEventListener('activate', (event) => {
  event.waitUntil((async () => {
    for (const name of await caches.keys()) {
      if (name !== CACHE) {
        await caches.delete(name);
      }
    }
    await self.clients.claim();
  })());
});

self.addEventListener('fetch', (event) => {
  const request = event.request;
  const url = new URL(request.url);
  if (request.method !== 'GET' || url.origin !== self.location.origin || !SHELL.test(url.pathname)) {
    return;
  }
  event.respondWith((async () => {
    try {
      const response = await fetch(request);
      if (response.ok) {
        const copy = response.clone();
        caches.open(CACHE).then((cache) => cache.put(request, copy));
      }
      return response;
    } catch (e) {
      const cached = await caches.match(request, {ignoreSearch: true});
      if (cached) {
        return cached;
      }
      throw e;
    }
  })());
});
