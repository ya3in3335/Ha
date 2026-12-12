// Minimal service worker: makes the panel installable. No caching — the panel
// always talks to Firestore live, and stale owner tools would be dangerous.
self.addEventListener("install", () => self.skipWaiting());
self.addEventListener("activate", (e) => e.waitUntil(self.clients.claim()));
self.addEventListener("fetch", () => {});
