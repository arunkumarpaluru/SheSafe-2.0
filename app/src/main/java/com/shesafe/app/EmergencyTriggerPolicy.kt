package com.shesafe.app

/** Shared cooldown prevents overlapping hardware gestures from launching duplicate SOS events. */
object EmergencyTriggerPolicy {
    fun shouldTrigger(nowMillis: Long, lastTriggerMillis: Long, cooldownMillis: Long): Boolean =
        cooldownMillis >= 0L && nowMillis >= 0L && nowMillis >= lastTriggerMillis &&
            (lastTriggerMillis <= 0L || nowMillis - lastTriggerMillis >= cooldownMillis)
}
