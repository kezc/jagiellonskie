@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.wojtek.jagiellonskie

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

@JsFun("() => typeof window !== 'undefined' && window.pwaUpdateAvailable === true")
private external fun isPwaUpdateAvailableJs(): Boolean

@JsFun("""(callback) => {
    if (typeof window === 'undefined') return () => {};
    const onUpdate = () => callback();
    window.addEventListener('pwa-update-available', onUpdate);
    return () => window.removeEventListener('pwa-update-available', onUpdate);
}""")
private external fun listenPwaUpdateAvailableJs(callback: () -> Unit): () -> Unit

@JsFun("() => { if (typeof window !== 'undefined' && window.pwaApplyUpdate) window.pwaApplyUpdate(); }")
private external fun applyPwaUpdateJs()

@Composable
actual fun rememberPwaUpdateAvailable(): Boolean {
    var available by remember { mutableStateOf(isPwaUpdateAvailableJs()) }

    DisposableEffect(Unit) {
        if (isPwaUpdateAvailableJs()) {
            available = true
        }
        val cleanup = listenPwaUpdateAvailableJs {
            available = true
        }
        onDispose {
            cleanup()
        }
    }

    return available
}

actual fun applyPwaUpdate() {
    applyPwaUpdateJs()
}
