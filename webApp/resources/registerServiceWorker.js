(() => {
  // Globals consumed by the Compose Wasm app (webApp/src/main.kt and PwaUpdate.wasmJs.kt).
  // Always defined — even without service-worker support — so the app can call them safely.
  //   window.pwaUpdateAvailable : true once a new version was found while the app was running.
  //   window.pwaApplyUpdate()   : reload into the newly activated service worker.
  //   window.pwaStartupGate     : Promise that resolves only when it is safe to mount the app
  //                               (no initial-load update reload pending).
  window.pwaUpdateAvailable = false;
  window.pwaApplyUpdate = () => window.location.reload();

  let resolveStartupGate;
  window.pwaStartupGate = new Promise((resolve) => {
    resolveStartupGate = resolve;
  });
  let started = false;
  const allowStart = () => {
    if (started) return;
    started = true;
    resolveStartupGate();
  };

  // No service worker support (or non-secure context) -> start immediately.
  if (!("serviceWorker" in navigator)) {
    allowStart();
    return;
  }

  window.addEventListener("load", () => {
    let refreshing = false;
    let initialLoad = true;
    let deferActivation = false;
    let willReload = false;

    // Safety net: never leave the splash up forever if SW checks stall.
    setTimeout(allowStart, 15 * 1000);

    navigator.serviceWorker.addEventListener("controllerchange", () => {
      if (refreshing) return;

      if (deferActivation) {
        // A new worker took control while the app was running.
        // Don't interrupt the user — surface the in-app update button instead.
        window.pwaUpdateAvailable = true;
        window.dispatchEvent(new Event("pwa-update-available"));
        return;
      }

      // Initial load, manual reload, or first install -> adopt the new version before mounting.
      refreshing = true;
      window.location.reload();
    });

    navigator.serviceWorker
      .register("serviceWorker.js")
      .then((registration) => {
        window.pwaApplyUpdate = () => {
          window.pwaUpdateAvailable = false;
          window.location.reload();
        };

        registration.addEventListener("updatefound", () => {
          const installing = registration.installing;
          if (!installing) return;
          if (!initialLoad && navigator.serviceWorker.controller) {
            deferActivation = true;
          } else if (navigator.serviceWorker.controller) {
            // An update is replacing an existing controller during initial load -> reload into it.
            willReload = true;
          }
        });

        // Check for updates immediately on load and gate startup on the result.
        registration
          .update()
          .then(() => {
            if (willReload || (navigator.serviceWorker.controller && (registration.installing || registration.waiting))) {
              return;
            }
            allowStart();
          })
          .catch(() => allowStart());

        const INITIAL_LOAD_WINDOW_MS = 3 * 1000;
        setTimeout(() => {
          initialLoad = false;
        }, INITIAL_LOAD_WINDOW_MS);

        // Periodically check for updates while the app stays open (15 minutes)
        // and whenever the tab/PWA regains visibility.
        const UPDATE_INTERVAL_MS = 15 * 60 * 1000;
        const checkForUpdate = () => registration.update().catch(() => {});

        setInterval(checkForUpdate, UPDATE_INTERVAL_MS);

        document.addEventListener("visibilitychange", () => {
          if (document.visibilityState === "visible") {
            checkForUpdate();
          }
        });
      })
      .catch((error) => {
        // In dev mode (`./kotlin run -m webApp`), serviceWorker.js does not exist — start normally.
        console.info("Service Worker not registered:", error);
        allowStart();
      });
  });
})();
