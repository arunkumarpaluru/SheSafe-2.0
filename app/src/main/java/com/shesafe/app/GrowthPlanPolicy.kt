package com.shesafe.app

internal enum class GrowthFocus(val label: String) {
    CONFIDENCE("Confidence"),
    HABITS("Healthy habits"),
    BOUNDARIES("Personal boundaries"),
    CAREER("Learning & career"),
    CALM("Stress & calm")
}

/** Pure, offline coaching-plan generation. No network or Android dependencies. */
internal object GrowthPlanPolicy {
    fun createPlan(selected: GrowthFocus, note: String): String {
        val personalStep = note.trim().take(180).takeIf { it.isNotBlank() }
        val action = when (selected) {
            GrowthFocus.CONFIDENCE -> "Write down one thing you handled well. Then take one small action you have been postponing."
            GrowthFocus.HABITS -> "Choose a habit that takes five minutes or less. Attach it to an existing daily routine and track just one completion today."
            GrowthFocus.BOUNDARIES -> "Identify one situation where you need a boundary. Practise a short, respectful sentence you can use to communicate it."
            GrowthFocus.CAREER -> "Choose one skill to strengthen. Spend 20 focused minutes learning or practising it, then note what you learned."
            GrowthFocus.CALM -> "Pause for two minutes, breathe slowly and name what is within your control. Pick one manageable next step."
        }
        return buildString {
            append("Today's focus: ").append(selected.label).append("\n\n")
            append("Small action: ").append(action)
            if (personalStep != null) {
                append("\n\nYour reflection: ").append(personalStep)
                append("\n\nTry this: break that reflection into one action you can complete today. Keep the step small and realistic.")
            }
            append("\n\nCheck-in: At the end of the day, note what helped, what got in the way and one adjustment for tomorrow.")
        }
    }
}
