package com.shesafe.app

/** Shared cooldown prevents overlapping hardware gestures from launching duplicate SOS events. */
object EmergencyTriggerPolicy {
    fun shouldTrigger(nowMillis: Long, lastTriggerMillis: Long, cooldownMillis: Long): Boolean =
        cooldownMillis >= 0L && nowMillis >= lastTriggerMillis &&
            (lastTriggerMillis <= 0L || nowMillis - lastTriggerMillis >= cooldownMillis)

    /** Prevents overlapping SOS requests while the runtime-permission dialog is outstanding. */
    fun shouldStartHelpRequest(
        nowMillis: Long,
        lastRequestMillis: Long,
        cooldownMillis: Long,
        permissionRequestPending: Boolean
    ): Boolean = !permissionRequestPending &&
        shouldTrigger(nowMillis, lastRequestMillis, cooldownMillis)

    /** A countdown may dispatch only while it is active and the app is still foregrounded. */
    fun shouldDispatchCountdownSos(countdownActive: Boolean, appStarted: Boolean): Boolean =
        countdownActive && appStarted

    /** Requires a complete, recent gesture and an expired cooldown before an SOS can fire. */
    fun shouldTriggerGesture(
        eventCount: Int,
        firstEventMillis: Long,
        nowMillis: Long,
        requiredEventCount: Int,
        windowMillis: Long,
        lastTriggerMillis: Long,
        cooldownMillis: Long
    ): Boolean =
        requiredEventCount > 0 &&
            eventCount >= requiredEventCount &&
            firstEventMillis >= 0L &&
            windowMillis >= 0L &&
            nowMillis >= firstEventMillis &&
            nowMillis - firstEventMillis <= windowMillis &&
            shouldTrigger(nowMillis, lastTriggerMillis, cooldownMillis)
}
