package dev.josh.helferle.core.background

/**
 * Tells the system that the app is busy for the user and must not be put to sleep, for example while the AI
 * answers. Android cuts the network of an app that is in the background, unless it shows that it is working.
 */
interface BackgroundWork {
    fun begin()

    fun end()

    companion object {
        /** Where nothing has to be done (tests, iOS). */
        val None: BackgroundWork =
            object : BackgroundWork {
                override fun begin() = Unit

                override fun end() = Unit
            }
    }
}

/** Runs [block] and keeps the app awake as long as it takes, also if it fails or is cancelled. */
suspend fun <T> BackgroundWork.during(block: suspend () -> T): T {
    begin()
    try {
        return block()
    } finally {
        end()
    }
}
