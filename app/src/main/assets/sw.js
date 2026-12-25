// CineSync Lightweight Service Worker for PWA & Background Lifecycle
const CACHE_NAME = 'cinesync-v1';

self.addEventListener('install', (event) => {
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(self.clients.claim());
});

self.addEventListener('fetch', (event) => {
  // Let network handle media streams and API requests directly
  if (event.request.url.includes('/api/') || 
      event.request.url.includes('.mp4') || 
      event.request.url.includes('.mp3') || 
      event.request.url.includes('.m4a') || 
      event.request.url.includes('googlevideo') || 
      event.request.url.includes('saavn')) {
    return;
  }
  event.respondWith(
    fetch(event.request).catch(() => caches.match(event.request))
  );
});
