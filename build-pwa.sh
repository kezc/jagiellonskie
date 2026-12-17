#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

RELEASE_DIR="build/tasks/_webApp_buildWasmJsAppWasmJsRelease"
PWA_DIR="build/pwa"

echo "1/4 Building WasmJs release bundle..."
./kotlin task :webApp:buildWasmJsAppWasmJsRelease

if [ ! -d "$RELEASE_DIR" ]; then
  echo "Error: release output directory not found at $RELEASE_DIR" >&2
  exit 1
fi

echo "2/4 Preparing $PWA_DIR and pruning unused vendor files..."
rm -rf "$PWA_DIR"
mkdir -p "$PWA_DIR"
cp -R "$RELEASE_DIR"/. "$PWA_DIR"/

# Amper copies full npm packages into vendors/, but import-map-loader.js only loads
# @js-joda/core/dist/js-joda.esm.js. Prune unused sources, maps, and docs (~3.6 MB saved).
if [ -f "$PWA_DIR/vendors/@js-joda/core/dist/js-joda.esm.js" ]; then
  TMP_JODA="$(mktemp)"
  cp "$PWA_DIR/vendors/@js-joda/core/dist/js-joda.esm.js" "$TMP_JODA"
  rm -rf "$PWA_DIR/vendors/@js-joda/core"
  mkdir -p "$PWA_DIR/vendors/@js-joda/core/dist"
  mv "$TMP_JODA" "$PWA_DIR/vendors/@js-joda/core/dist/js-joda.esm.js"
fi

# Remove any leftover source maps or markdown docs from vendors/
find "$PWA_DIR/vendors" -type f \( -name "*.map" -o -name "*.md" -o -name "*.d.ts" -o -name "*.flow.js" \) -delete 2>/dev/null || true

# Workaround for Safari/WebKit Proper Tail Call JIT bug (WebKit #329421 / CMP-10986 / SKIKO-1230):
# skiko.mjs exports lazy wrappers like `export let X = (...a) => (X = loadedWasm._["X"])(...a)`.
# Safari optimizes these strict-mode arrow functions as proper tail calls into Wasm, which corrupts
# f32/f64 arguments into NaN/0 and causes a silent blank screen on iOS Safari.
# Wrapping the return in try/finally disables tail-call optimization per ECMAScript spec.
if [ -f "$PWA_DIR/skiko.mjs" ]; then
  node -e '
    const fs = require("fs");
    const file = process.argv[1];
    const src = fs.readFileSync(file, "utf8");
    let count = 0;
    const out = src.replace(
      /^export let (\w+) = \(\.\.\.a\) => \(\1 = loadedWasm\._\["\1"\]\)\(\.\.\.a\)$/gm,
      (_, name) => {
        count++;
        return `export let ${name} = (...a) => { try { return (${name} = loadedWasm._["${name}"])(...a); } finally {} }`;
      }
    );
    if (count > 0) {
      fs.writeFileSync(file, out, "utf8");
      console.log(`   Patched ${count} skiko.mjs tail-call wrappers for iOS Safari (CMP-10986)`);
    } else {
      console.log("   Note: no skiko.mjs tail-call wrappers found (likely already fixed upstream)");
    }
  ' "$PWA_DIR/skiko.mjs"
fi

echo "3/4 Optimizing WebAssembly..."
if command -v wasm-opt >/dev/null 2>&1; then
  BEFORE_BYTES=$(wc -c < "$PWA_DIR/webApp.wasm" | tr -d ' ')
  TMP_WASM="$PWA_DIR/webApp.opt.wasm"
  if wasm-opt -Oz \
      --enable-gc \
      --enable-reference-types \
      --enable-exception-handling \
      --enable-bulk-memory \
      --enable-nontrapping-float-to-int \
      --enable-sign-ext \
      --enable-simd \
      --enable-mutable-globals \
      --enable-multivalue \
      "$PWA_DIR/webApp.wasm" -o "$TMP_WASM"; then
    mv "$TMP_WASM" "$PWA_DIR/webApp.wasm"
    AFTER_BYTES=$(wc -c < "$PWA_DIR/webApp.wasm" | tr -d ' ')
    echo "   wasm-opt: ${BEFORE_BYTES} B -> ${AFTER_BYTES} B"
  else
    rm -f "$TMP_WASM"
    echo "   Warning: wasm-opt failed; keeping unoptimized webApp.wasm"
  fi
else
  echo "   wasm-opt not found (optional: install with 'brew install binaryen' for smaller .wasm)"
fi

echo "4/4 Generating service worker with Workbox..."
npx --yes workbox-cli generateSW webApp/workbox-config.js

echo ""
echo "PWA bundle ready in: $PWA_DIR"
du -sh "$PWA_DIR"
WASM_GZ=$(gzip -c "$PWA_DIR/webApp.wasm" | wc -c | tr -d ' ')
SKIKO_GZ=$(gzip -c "$PWA_DIR/skiko.wasm" | wc -c | tr -d ' ')
echo "Gzipped transfer estimate: webApp.wasm=$((WASM_GZ / 1024)) KB, skiko.wasm=$((SKIKO_GZ / 1024)) KB"
echo "Test locally: python3 -m http.server 8080 -d $PWA_DIR"
