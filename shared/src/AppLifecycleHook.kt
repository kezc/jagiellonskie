package com.wojtek.jagiellonskie

import androidx.compose.runtime.Composable

/**
 * Triggers [onResumeOrReconnect] when the app returns to foreground (Android ON_RESUME)
 * or when a browser tab / PWA becomes visible or regains network connectivity.
 */
@Composable
expect fun AppResumeEffect(onResumeOrReconnect: () -> Unit)
