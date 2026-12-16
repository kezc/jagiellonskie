package com.wojtek.jagiellonskie.data.supabase

import io.github.jan.supabase.auth.AuthConfig

expect val defaultLocalSupabaseUrl: String

expect fun AuthConfig.configurePlatformAuth()

expect fun authRedirectUrl(): String?

const val ANDROID_AUTH_SCHEME = "jagiellonskie"
const val ANDROID_AUTH_HOST = "login-callback"

sealed class SupabaseEnvironment(
    val url: String,
    val publishableKey: String,
) {
    /**
     * Hosted Supabase project ("jagiellonskie prod").
     * Neither the URL nor the publishable key are secrets; Row Level Security protects your data.
     */
    data object Production : SupabaseEnvironment(
        url = "https://xlougrmmqqeiahjqfxop.supabase.co",
        publishableKey = "sb_publishable_hCCS73HMRgqWpU0ExQtqhA_vkcsQF99",
    )

    /**
     * Local Docker Supabase stack (`supabase start`).
     * Pass the Publishable key printed by `supabase status`.
     */
    data class Local(
        val localKey: String,
        val localUrl: String = defaultLocalSupabaseUrl,
    ) : SupabaseEnvironment(
        url = localUrl,
        publishableKey = localKey,
    )
}
