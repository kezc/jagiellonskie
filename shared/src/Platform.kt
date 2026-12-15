package com.wojtek.jagiellonskie

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
