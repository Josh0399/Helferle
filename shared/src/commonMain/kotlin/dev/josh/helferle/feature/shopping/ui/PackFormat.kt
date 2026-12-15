package dev.josh.helferle.feature.shopping.ui

/** "450" or "0,5", without a pointless ".0". */
internal fun formatAmount(amount: Double): String =
    if (amount == kotlin.math.floor(amount)) amount.toLong().toString() else amount.toString().replace('.', ',')
