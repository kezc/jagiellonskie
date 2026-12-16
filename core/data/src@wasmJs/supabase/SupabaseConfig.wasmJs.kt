@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.wojtek.jagiellonskie.data.supabase

import io.github.jan.supabase.auth.AuthConfig

@JsFun("() => { try { const loc = globalThis.location; return (loc && loc.origin && loc.origin !== 'null') ? (loc.origin + loc.pathname) : null; } catch (e) { return null; } }")
private external fun jsCurrentRedirectUrl(): String?

actual val defaultLocalSupabaseUrl: String = "http://127.0.0.1:54321"

actual fun AuthConfig.configurePlatformAuth() {
    // On WasmJs, supabase-kt automatically reads callback tokens from window.location.
}

actual fun authRedirectUrl(): String? = jsCurrentRedirectUrl()
