package com.shesafe.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private enum class GrowthFocus(val label: String) {
    CONFIDENCE("Confidence"),
    HABITS("Healthy habits"),
    BOUNDARIES("Personal boundaries"),
    CAREER("Learning & career"),
    CALM("Stress & calm")
}

/**
 * Private, offline-first self-development coach.
 * Guidance is generated locally from transparent prompts; no external AI service is called.
 */
@Composable
fun SelfDevelopmentCoachCard() {
    val context = LocalContext.current
    val preferences = remember(context) { SecureStorage.preferences(context) }
    var focus by remember { mutableStateOf(GrowthFocus.CONFIDENCE) }
    var reflection by remember {
        mutableStateOf(preferences.getString("growth_reflection", "").orEmpty())
    }
    var plan by remember {
        mutableStateOf(preferences.getString("growth_plan", "").orEmpty())
    }
    var savedMessage by remember { mutableStateOf<String?>(null) }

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

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Your growth, at your pace", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Choose an area to work on. The current coach creates practical prompts on this device and works without internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text("Choose a focus", fontWeight = FontWeight.SemiBold)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    listOf(GrowthFocus.CONFIDENCE, GrowthFocus.HABITS),
                    listOf(GrowthFocus.BOUNDARIES, GrowthFocus.CAREER),
                    listOf(GrowthFocus.CALM)
                ).forEach { rowOptions ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowOptions.forEach { option ->
                            FilterChip(
                                selected = focus == option,
                                onClick = { focus = option },
                                label = { Text(option.label) }
                            )
                        }
                    }
                }
            }
            OutlinedTextField(
                value = reflection,
                onValueChange = { reflection = it.take(1000); savedMessage = null },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("What would you like to improve? (optional)") },
                supportingText = { Text("Keep sensitive details out of your note. It stays in this app's local storage.") },
                minLines = 3
            )
            Button(
                onClick = {
                    plan = createPlan(focus, reflection)
                    val saved = runCatching {
                        preferences.edit()
                            .putString("growth_reflection", reflection)
                            .putString("growth_plan", plan)
                            .commit()
                    }.getOrDefault(false)
                    savedMessage = if (saved) "Your plan is saved on this device." else "The plan was created but could not be saved."
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Create my growth plan") }

            if (plan.isNotBlank()) {
                Text("Your action plan", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(plan, style = MaterialTheme.typography.bodyMedium)
            }
            savedMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                "AI status: This version uses on-device coaching rules, not a connected generative-AI model. It does not diagnose mental-health conditions or replace professional support. Emergency SOS remains separate.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
