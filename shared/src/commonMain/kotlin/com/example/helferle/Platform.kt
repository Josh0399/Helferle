package com.example.helferle

interface Platform {
    val name: String
}

expect fun getPlatform(): Platform
