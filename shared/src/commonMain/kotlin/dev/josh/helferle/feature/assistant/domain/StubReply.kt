package dev.josh.helferle.feature.assistant.domain

/**
 * Placeholder for the assistant until the real, optional AI arrives (roadmap phase 5, ADR 0006).
 * Pure function: no network, no provider, nothing leaves the device.
 */
fun stubReply(input: String): String = if (input.trim().equals("hi", ignoreCase = true)) "hi" else FALLBACK_REPLY

const val FALLBACK_REPLY = "I can only say hi for now."
