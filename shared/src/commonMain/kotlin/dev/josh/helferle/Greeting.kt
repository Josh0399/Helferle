package dev.josh.helferle

class Greeting {
    private val platform = getPlatform()

    fun greet(): String = sayHello(platform.name)
}
