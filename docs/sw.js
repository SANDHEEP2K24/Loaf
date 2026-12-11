/* Loaf service worker: network first, so updates arrive straight away, with an offline fallback. */
var CACHE = "loaf-v3";
var SHELL = ["./", "index.html", "recipes/bundle.js", "manifest.webmanifest", "icons/icon-192.png", "icons/icon-512.png", "icons/apple-touch-icon.png"];

self.addEventListener("install", function(e){
  e.waitUntil(caches.open(CACHE).then(function(c){ return c.addAll(SHELL); }));
  self.skipWaiting();
});
self.addEventListener("activate", function(e){
  e.waitUntil(caches.keys().then(function(keys){
    return Promise.all(keys.filter(function(k){ return k !== CACHE; }).map(function(k){ return caches.delete(k); }));
  }).then(function(){ return self.clients.claim(); }));
});
self.addEventListener("fetch", function(e){
  var req = e.request, url = new URL(req.url);
  if(req.method !== "GET" || url.origin !== location.origin || url.pathname.endsWith(".apk")) return;
  e.respondWith(fetch(req).then(function(res){
    if(res && res.ok && !url.searchParams.has("t")){ var copy = res.clone(); caches.open(CACHE).then(function(c){ c.put(req, copy); }); }
    return res;
  }).catch(function(){
    return caches.match(req, {ignoreSearch: true}).then(function(hit){ return hit || caches.match("index.html"); });
  }));
});
