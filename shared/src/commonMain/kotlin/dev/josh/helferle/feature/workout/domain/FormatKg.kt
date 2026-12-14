package dev.josh.helferle.feature.workout.domain

import kotlin.math.roundToLong

/** One decimal at most: 100, 47.5. */
fun formatKg(value: Double): String {
    val tenths = (value * 10).roundToLong()
    return if (tenths % 10 == 0L) "${tenths / 10}" else "${tenths / 10}.${tenths % 10}"
}
