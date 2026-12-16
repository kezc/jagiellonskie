---
name: release-pwa
description: >-
  Build, verify, and prepare a production PWA release of the Jagiellońskie
  Compose WebAssembly app. Use this skill when the user asks to release,
  package, build for production, or deploy the web app / PWA.
---

# Release Jagiellońskie PWA

End-to-end runbook for building, verifying, and deploying the Jagiellońskie
Progressive Web App (`webApp`, Amper + Compose WasmJs + Workbox).

## 1. Pre-flight Checks

1. Check git state:
   ```bash
   git status --short --branch
   ```
   If there are uncommitted changes or you are not on `main`, warn the user and
   confirm before proceeding with a release.
2. Run unit tests (skip only if the user explicitly asks to skip tests):
   ```bash
   ./kotlin test
   ```
3. Check whether `wasm-opt` (Binaryen) is available:
   ```bash
   command -v wasm-opt || echo "wasm-opt not installed (optional: brew install binaryen)"
   ```

## 2. Build the Production PWA Bundle

Run the project's PWA build script from the repository root:

```bash
./build-pwa.sh
```

What `./build-pwa.sh` does:
1. Runs `./kotlin task :webApp:buildWasmJsAppWasmJsRelease`.
2. Copies the release output to a clean `build/pwa/` directory.
3. Prunes unused npm vendor files (`vendors/@js-joda/core` keeps only `dist/js-joda.esm.js`, saving ~3.6 MB).
4. Runs `wasm-opt -Oz` on `build/pwa/webApp.wasm` if Binaryen is installed.
5. Generates `build/pwa/serviceWorker.js` and `build/pwa/workbox-*.js` via `npx --yes workbox-cli generateSW webApp/workbox-config.js`.

## 3. Verify the Output

Confirm all required PWA files exist and are precached:

```bash
ls -lh build/pwa/
grep -o 'url:"[^"]*"' build/pwa/serviceWorker.js
```

Checklist:
- `build/pwa/index.html` links `./manifest.json`, icons, and `registerServiceWorker.js` synchronously in `<head>`.
- `build/pwa/manifest.json` uses relative paths (`"start_url": "./"`, `"scope": "./"`).
- `build/pwa/serviceWorker.js` precaches `webApp.wasm`, `skiko.wasm`, `webApp.mjs`, `index.html`, `manifest.json`, `registerServiceWorker.js`, icons, and `vendors/@js-joda/core/dist/js-joda.esm.js`.
- Report total `build/pwa/` size plus raw and gzipped sizes of `webApp.wasm` and `skiko.wasm`.

Optional local smoke test (service workers work on `localhost`):
```bash
python3 -m http.server 8080 -d build/pwa
```

## 4. Deploy

Because all paths in the PWA are relative, `build/pwa/` can be uploaded as-is to
any HTTPS static host (root domain or subpath).

1. Check if a deployment script or target is already configured in the repo
   (e.g. `deploy-*.sh`, `.github/workflows/`, `wrangler.toml`, `netlify.toml`, `vercel.json`).
2. If no deployment target is configured yet, ask the user where they want to
   host `build/pwa/` (e.g. Cloudflare Pages, GitHub Pages, Netlify, Vercel, or
   custom static server).
3. Hosting checklist:
   - Serve over **HTTPS** with gzip/Brotli compression enabled.
   - For **GitHub Pages**, include an empty `.nojekyll` file in the published root.
   - Avoid aggressive immutable caching on `serviceWorker.js` and `index.html` so
     clients detect new releases promptly.
4. **Never** push branches or publish to a hosting provider without explicit
   user confirmation.
