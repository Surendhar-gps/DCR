const CACHE_NAME = 'doffice-shell-v2';
const SHELL_ASSETS = ['/manifest.webmanifest', '/favicon.svg', '/icon-192.png', '/icon-512.png'];

self.addEventListener('install', (event) => {
  event.waitUntil(
    caches.open(CACHE_NAME).then((cache) => cache.addAll(SHELL_ASSETS).catch(() => {}))
  );
  self.skipWaiting();
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys().then((keys) =>
      Promise.all(keys.filter((k) => k !== CACHE_NAME).map((k) => caches.delete(k)))
    )
  );
  self.clients.claim();
});

self.addEventListener('fetch', (event) => {
  const { request } = event;
  if (request.method !== 'GET') return;

  const url = new URL(request.url);
  if (url.origin !== self.location.origin) return;
  if (
    url.pathname.startsWith('/api/') ||
    url.pathname.startsWith('/@') ||
    url.pathname.startsWith('/src/') ||
    url.pathname.startsWith('/node_modules/')
  ) {
    return;
  }

  if (request.mode === 'navigate') {
    event.respondWith(
      fetch(request).catch(() => caches.match('/index.html'))
    );
    return;
  }

  event.respondWith(
    caches.match(request).then((cached) => {
      const networkFetch = fetch(request)
        .then((res) => {
          if (res && res.ok && res.type === 'basic') {
            const clone = res.clone();
            caches.open(CACHE_NAME).then((cache) => cache.put(request, clone));
          }
          return res;
        })
        .catch(() => cached);
      return cached || networkFetch;
    })
  );
});

self.addEventListener('push', (event) => {
  let payload = { title: 'D-Office', body: 'You have a new notification.', url: '/' };
  if (event.data) {
    try {
      payload = { ...payload, ...event.data.json() };
    } catch {
      payload.body = event.data.text() || payload.body;
    }
  }

  const actions = [];
  if (payload.doneToken) {
    actions.push({ action: 'done', title: 'Mark as done' });
  }
  if (payload.snoozeToken) {
    actions.push({ action: 'snooze', title: 'Snooze 10m' });
  }

  event.waitUntil(
    self.registration.showNotification(payload.title || 'D-Office', {
      body: payload.body || '',
      icon: '/icon-192.png',
      badge: '/icon-192.png',
      actions,
      data: {
        url: payload.url || '/',
        doneToken: payload.doneToken || null,
        snoozeToken: payload.snoozeToken || null,
      },
    })
  );
});

self.addEventListener('notificationclick', (event) => {
  event.notification.close();
  const data = event.notification?.data || {};
  const action = event.action || '';
  let targetUrl = data.url || '/';

  if (action === 'done' && data.doneToken) {
    targetUrl = `/reminders/done?token=${encodeURIComponent(data.doneToken)}`;
  } else if (action === 'snooze' && data.snoozeToken) {
    targetUrl = `/reminders/done?action=snooze&token=${encodeURIComponent(data.snoozeToken)}&minutes=10`;
  }

  event.waitUntil(
    self.clients.matchAll({ type: 'window', includeUncontrolled: true }).then((clientList) => {
      if ((action === 'done' || action === 'snooze') && clientList.length > 0) {
        const token = action === 'done' ? data.doneToken : data.snoozeToken;
        if (token) {
          clientList[0].postMessage({
            type: 'REMINDER_PUSH_ACTION',
            action,
            token,
            minutes: 10,
          });
          if ('focus' in clientList[0]) {
            return clientList[0].focus();
          }
        }
      }
      for (const client of clientList) {
        if ('focus' in client) {
          client.navigate?.(targetUrl);
          return client.focus();
        }
      }
      if (self.clients.openWindow) {
        return self.clients.openWindow(targetUrl);
      }
      return undefined;
    })
  );
});
