package com.wojtek.jagiellonskie

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState

@JsFun("""(callback) => {
    const onVis = () => { if (typeof document !== 'undefined' && document.visibilityState === 'visible') callback(); };
    const onOnline = () => callback();
    if (typeof document !== 'undefined') document.addEventListener('visibilitychange', onVis);
    if (typeof window !== 'undefined') window.addEventListener('online', onOnline);
    return () => {
        if (typeof document !== 'undefined') document.removeEventListener('visibilitychange', onVis);
        if (typeof window !== 'undefined') window.removeEventListener('online', onOnline);
    };
}""")
private external fun registerWebResumeListeners(callback: () -> Unit): () -> Unit

@Composable
actual fun AppResumeEffect(onResumeOrReconnect: () -> Unit) {
    val currentCallback by rememberUpdatedState(onResumeOrReconnect)

    DisposableEffect(Unit) {
        val cleanup = registerWebResumeListeners {
            currentCallback()
        }
        onDispose {
            cleanup()
        }
    }
}
