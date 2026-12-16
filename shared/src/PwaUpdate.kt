package com.wojtek.jagiellonskie

import androidx.compose.runtime.Composable

@Composable
expect fun rememberPwaUpdateAvailable(): Boolean

expect fun applyPwaUpdate()
