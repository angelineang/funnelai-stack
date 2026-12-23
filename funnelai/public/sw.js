/* AntcoreAI PWA service worker.
   Offline shell only: app HTML/assets are cached so the installed app opens
   without network; API calls are never cached (live inbox/bookings only).
   Push: shows the notification, sets the app badge, opens the deep link. */
var CACHE = "antcore-shell-v3";
var SHELL = [
  "/offline.html",
  "/manifest.webmanifest",
  "/api/pwa/icon/192.png?v=ant3",
  "/api/pwa/icon/512.png?v=ant3"
];

self.addEventListener("install", function (event) {
  event.waitUntil(
    caches.open(CACHE).then(function (cache) { return cache.addAll(SHELL); })
      .then(function () { return self.skipWaiting(); })
  );
});

self.addEventListener("activate", function (event) {
  event.waitUntil(
    caches.keys().then(function (keys) {
      return Promise.all(keys.map(function (key) {
        return key === CACHE ? null : caches.delete(key);
      }));
    }).then(function () { return self.clients.claim(); })
  );
});

function isApi(url) {
  return url.pathname.indexOf("/api/") === 0 || url.pathname.indexOf("/webhooks/") === 0;
}

self.addEventListener("fetch", function (event) {
  var request = event.request;
  if (request.method !== "GET") return;
  var url = new URL(request.url);
  if (url.origin !== self.location.origin || isApi(url)) return;

  // Navigations: network first, cached shell / offline page as fallback.
  if (request.mode === "navigate") {
    event.respondWith(
      fetch(request).then(function (response) {
        var copy = response.clone();
        caches.open(CACHE).then(function (cache) { cache.put("/app-shell", copy); });
        return response;
      }).catch(function () {
        return caches.match("/app-shell").then(function (cached) {
          return cached || caches.match("/offline.html");
        });
      })
    );
    return;
  }

  // Static assets (hashed JS/CSS, icons, fonts): cache first, refresh behind.
  event.respondWith(
    caches.match(request).then(function (cached) {
      var network = fetch(request).then(function (response) {
        if (response && response.ok) {
          var copy = response.clone();
          caches.open(CACHE).then(function (cache) { cache.put(request, copy); });
        }
        return response;
      }).catch(function () { return cached; });
      return cached || network;
    })
  );
});

self.addEventListener("push", function (event) {
  var data = {};
  try {
    data = event.data ? event.data.json() : {};
  } catch (e) {
    data = { title: "AntcoreAI", body: event.data ? event.data.text() : "" };
  }
  var title = data.title || "AntcoreAI";
  var options = {
    body: data.body || "",
    icon: "/api/pwa/icon/192.png?v=ant3",
    badge: "/api/pwa/icon/192.png?v=ant3",
    tag: data.tag || "antcore",
    renotify: true,
    data: { url: data.url || "/app?page=mobile" }
  };
  event.waitUntil(
    self.registration.showNotification(title, options).then(function () {
      if (typeof data.badge === "number" && self.navigator && self.navigator.setAppBadge) {
        return data.badge > 0
          ? self.navigator.setAppBadge(data.badge)
          : self.navigator.clearAppBadge();
      }
      return null;
    })
  );
});

self.addEventListener("notificationclick", function (event) {
  event.notification.close();
  var target = (event.notification.data && event.notification.data.url) || "/app?page=mobile";
  event.waitUntil(
    self.clients.matchAll({ type: "window", includeUncontrolled: true }).then(function (clients) {
      for (var i = 0; i < clients.length; i++) {
        var client = clients[i];
        if (client.url.indexOf(self.location.origin) === 0 && "focus" in client) {
          if ("navigate" in client) client.navigate(target);
          return client.focus();
        }
      }
      return self.clients.openWindow(target);
    })
  );
});
