package com.wojtek.jagiellonskie

import io.github.jan.supabase.auth.AuthConfig

internal actual fun AuthConfig.configurePlatformForTests() {
    // No platform-specific overrides required on WasmJs
}
