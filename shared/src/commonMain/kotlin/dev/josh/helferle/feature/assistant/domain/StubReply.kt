package dev.josh.helferle.feature.assistant.domain

/**
 * The reply while AI is switched off (ADR 0006).
 * Pure function: no network, no provider, nothing leaves the device.
 */
fun stubReply(input: String): String = if (input.trim().equals("hi", ignoreCase = true)) "hi" else FALLBACK_REPLY

const val FALLBACK_REPLY = "I can only say hi while AI is off. You can turn it on in settings."
