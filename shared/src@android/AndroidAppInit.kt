package com.wojtek.jagiellonskie

import android.content.Context
import com.wojtek.jagiellonskie.data.cache.AndroidCacheStorage

fun initAndroidApp(context: Context) {
    AndroidCacheStorage.init(context)
}
