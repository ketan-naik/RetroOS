package com.retroos.launcher

/** No Android dependencies. All durations are in milliseconds. */
internal object StrictPolicy {
    const val MINUTE = 60_000L
    const val DAY = 86_400_000L
    const val BUDGET = 30 * MINUTE
    const val COOLDOWN = 15 * MINUTE
    val defaults = setOf("com.instagram.android", "com.instagram.lite", "com.facebook.katana", "com.facebook.lite", "com.snapchat.android")
    val exempt = setOf("com.whatsapp", "com.whatsapp.w4b", "com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer", "com.android.phone", "com.android.emergency", "com.samsung.android.emergency", "com.samsung.android.messaging", "com.google.android.apps.messaging", "com.android.mms")
    fun restricted(pkg: String, extra: Set<String>): Boolean = pkg !in exempt && (pkg in defaults || pkg in extra)
    fun delay(count: Int): Long = listOf(15L, 30L, 60L, 120L, 300L)[count.coerceIn(0,4)] * 1000
    fun advance(logical: Long, oldElapsed: Long, elapsed: Long, sameBoot: Boolean): Long =
        logical + if (sameBoot && elapsed >= oldElapsed) elapsed - oldElapsed else 0L
    fun remaining(budget: Long, spent: Long) = (budget - spent).coerceAtLeast(0L)
    fun permitted(spent: Long, count: Int, cooldownUntil: Long, now: Long, duration: Long): Boolean =
        count < 5 && now >= cooldownUntil && duration in MINUTE..15*MINUTE && duration <= remaining(BUDGET, spent)
    fun nextBoundary(boundary: Long, now: Long): Long =
        if (now < boundary) boundary else boundary + ((now - boundary)/DAY + 1)*DAY
}
