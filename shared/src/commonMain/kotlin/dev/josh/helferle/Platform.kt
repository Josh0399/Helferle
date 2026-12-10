package dev.josh.helferle

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
