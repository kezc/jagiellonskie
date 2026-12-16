package com.wojtek.jagiellonskie.data.supabase

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime

object SupabaseClientProvider {
    /**
     * Switch to [SupabaseEnvironment.Local] with the publishable key from `supabase status`
     * when developing against a local Docker Supabase instance.
     */
    var environment: SupabaseEnvironment = SupabaseEnvironment.Production

    val client: SupabaseClient by lazy {
        createClient(environment)
    }

    fun createClient(env: SupabaseEnvironment = environment): SupabaseClient =
        createSupabaseClient(
            supabaseUrl = env.url,
            supabaseKey = env.publishableKey,
        ) {
            install(Auth) {
                configurePlatformAuth()
            }
            install(Postgrest)
            install(Realtime)
        }
}
