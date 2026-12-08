/* 考研英语二 · 学习台 Service Worker */
const SCOPE = new URL(self.registration.scope);
const CACHE_PREFIX = `english2:${SCOPE.pathname}:`;
const CACHE = `${CACHE_PREFIX}5`;
const LEGACY_CACHE = 'ky2-v8';
const PAGES = new Set(['./', './index.html', './kaoyan-english.html'].map(appUrl));
const ASSETS = new Set([
  './manifest.json',
  './icon-192.png',
  './icon-512.png',
  './icon-maskable-512.png'
].map(appUrl));

function appUrl(path) {
  return new URL(path, SCOPE).href;
}

self.addEventListener('install', (event) => {
  event.waitUntil((async () => {
    const cache = await caches.open(CACHE);
    await cache.addAll([...PAGES, ...ASSETS]);
    await self.skipWaiting();
  })());
});

self.addEventListener('activate', (event) => {
  event.waitUntil((async () => {
    const names = await caches.keys();
    const obsolete = names.filter((name) =>
      name !== CACHE && (name.startsWith(CACHE_PREFIX) || name === LEGACY_CACHE)
    );
    await Promise.all(obsolete.map((name) => caches.delete(name)));
    await self.clients.claim();
  })());
});

async function readCached(url) {
  try {
    const cache = await caches.open(CACHE);
    return await cache.match(url);
  } catch {
    return undefined;
  }
}

self.addEventListener('fetch', (event) => {
  const request = event.request;
  if (request.method !== 'GET') return;

  const url = new URL(request.url);
  url.search = '';
  url.hash = '';
  const isNavigation = request.mode === 'navigate';
  const tracked = isNavigation ? PAGES : ASSETS;
  if (!tracked.has(url.href)) return;

  const network = fetch(request);
  event.waitUntil(network.then(async (response) => {
    if (!response.ok || response.redirected) return;
    const copy = response.clone();
    const cache = await caches.open(CACHE);
    await cache.put(url.href, copy);
  }).catch(() => {}));

  // 页面优先联网。图标和清单可先从缓存读取，后台更新。
  if (isNavigation) {
    event.respondWith(network.catch(async () => (await readCached(url.href)) || Response.error()));
  } else {
    event.respondWith(readCached(url.href)
      .then((cached) => cached || network)
      .catch(() => Response.error()));
  }
});
