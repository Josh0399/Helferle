package com.example.helferle

class Greeting {
    private val platform = getPlatform()

    fun greet(): String = sayHello(platform.name)
}
