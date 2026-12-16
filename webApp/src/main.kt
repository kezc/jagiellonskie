@file:OptIn(ExperimentalComposeUiApi::class, ExperimentalWasmJsInterop::class)

package com.wojtek.jagiellonskie

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.Promise

// Await window.pwaStartupGate from registerServiceWorker.js before mounting Compose
// so an outdated cached version doesn't flash briefly before an update reload.
fun main() {
    val gate = pwaStartupGate()
    if (gate == null) {
        startApp()
    } else {
        gate.then {
            startApp()
            null
        }
    }
}

private fun startApp() {
    removeSplash()
    ComposeViewport {
        App()
    }
}

private fun pwaStartupGate(): Promise<JsAny?>? = js("(window.pwaStartupGate || null)")

private fun removeSplash(): Unit =
    js("(function(){var e=document.getElementById('pwa-splash'); if(e){e.remove();}})()")
