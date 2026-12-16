package com.wojtek.jagiellonskie

import io.github.jan.supabase.auth.AuthConfig

internal actual fun AuthConfig.configurePlatformForTests() {
    // Avoid ProcessLifecycleOwner / android.os.Looper.getMainLooper() calls in JVM unit tests
    enableLifecycleCallbacks = false
}
