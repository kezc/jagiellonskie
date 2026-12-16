package com.wojtek.jagiellonskie

import android.content.Context
import android.content.Intent
import com.wojtek.jagiellonskie.data.cache.AndroidCacheStorage
import com.wojtek.jagiellonskie.data.supabase.SupabaseClientProvider
import io.github.jan.supabase.auth.handleDeeplinks

fun initAndroidApp(context: Context) {
    AndroidCacheStorage.init(context)
}

fun handleAuthDeepLink(intent: Intent?) {
    if (intent == null) return
    SupabaseClientProvider.client.handleDeeplinks(intent)
}
