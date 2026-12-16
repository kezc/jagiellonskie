module.exports = {
  globDirectory: "build/pwa/",

  // Precache all static app assets including ES modules (.mjs) produced by Amper.
  // Workbox embeds per-file revision hashes in serviceWorker.js so every deploy
  // produces a byte-different service worker and triggers updates cleanly.
  globPatterns: [
    "**/*.{js,mjs,wasm,html,json,ico,png,svg,webp,css,woff,woff2,ttf}",
  ],

  globIgnores: [
    "serviceWorker.js",
    "workbox-*.js",
  ],

  // Wasm bundles are large; raise the limit so webApp.wasm and skiko.wasm are precached.
  maximumFileSizeToCacheInBytes: 30 * 1024 * 1024,

  // No runtimeCaching on purpose: the service worker caches only static app code.
  // Supabase API & Realtime traffic always hits the network; offline data is managed
  // by Store5 + localStorage.
  swDest: "build/pwa/serviceWorker.js",

  skipWaiting: true,
  clientsClaim: true,
  cleanupOutdatedCaches: true,
};
