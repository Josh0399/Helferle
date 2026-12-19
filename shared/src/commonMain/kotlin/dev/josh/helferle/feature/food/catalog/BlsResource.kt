package dev.josh.helferle.feature.food.catalog

import helferle.shared.generated.resources.Res
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Reads the bundled BLS file once and keeps it, so opening the Add sheet again costs nothing. */
object BlsResource {
    private val lock = Mutex()
    private var loaded: BlsCatalog? = null

    suspend fun catalog(): BlsCatalog =
        lock.withLock {
            loaded ?: BlsCatalog.parse(Res.readBytes("files/bls.csv").decodeToString()).also { loaded = it }
        }
}
