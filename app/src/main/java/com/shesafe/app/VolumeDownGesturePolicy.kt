package com.shesafe.app

/** False-positive-resistant state transition for the five-press Volume Down SOS gesture. */
internal object VolumeDownGesturePolicy {
    const val WINDOW_MS = 4_000L
    const val REQUIRED_PRESSES = 5

    data class State(val firstPressAt: Long, val pressCount: Int, val shouldTrigger: Boolean)

    fun recordPress(
        nowMillis: Long,
        firstPressAt: Long,
        pressCount: Int,
        volumeUpHeld: Boolean
    ): State {
        if (volumeUpHeld || nowMillis <= 0L || firstPressAt < 0L) {
            return State(0L, 0, false)
        }
        val corruptCounter = (firstPressAt == 0L && pressCount != 0) ||
            (firstPressAt > 0L && pressCount !in 1 until REQUIRED_PRESSES)
        val reset = corruptCounter || firstPressAt == 0L || nowMillis < firstPressAt ||
            nowMillis - firstPressAt > WINDOW_MS
        val start = if (reset) nowMillis else firstPressAt
        val count = if (reset) 1 else pressCount + 1
        return if (count >= REQUIRED_PRESSES) State(0L, 0, true)
        else State(start, count, false)
    }
}
