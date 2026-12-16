package com.wojtek.jagiellonskie.data.supabase

import io.github.jan.supabase.auth.AuthConfig

// Android Emulator maps host localhost (127.0.0.1) to 10.0.2.2
actual val defaultLocalSupabaseUrl: String = "http://10.0.2.2:54321"

actual fun AuthConfig.configurePlatformAuth() {
    scheme = ANDROID_AUTH_SCHEME
    host = ANDROID_AUTH_HOST
}

actual fun authRedirectUrl(): String? = "$ANDROID_AUTH_SCHEME://$ANDROID_AUTH_HOST"
