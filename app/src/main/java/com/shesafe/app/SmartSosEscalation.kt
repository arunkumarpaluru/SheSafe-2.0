package com.shesafe.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/**
 * Smart SOS escalation never sends a second SMS automatically. After the opt-in
 * timeout it offers a prefilled SMS composer for the next saved contact.
 */
object SmartSosEscalation {
    const val KEY_ENABLED = "smart_sos_escalation_enabled"
    private const val CHANNEL_ID = "smart_sos_escalation"
    private const val KEY_EVENT_ID = "event_id"
    private const val WORK_PREFIX = "smart-sos-escalation-"
    private const val WORK_TAG = "smart-sos-escalation"
    private const val KEY_PENDING_NOTIFICATIONS = "smart_sos_escalation_notification_event_ids"
    private val UUID_PATTERN = Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[1-8][0-9a-fA-F]{3}-[89abAB][0-9a-fA-F]{3}-[0-9a-fA-F]{12}$")

    internal fun isValidEventId(eventId: String): Boolean = UUID_PATTERN.matches(eventId)

    internal fun shouldEnqueue(eventId: String, enabled: Boolean): Boolean =
        isValidEventId(eventId) && enabled

    fun enqueue(context: Context, eventId: String): Boolean {
        val prefs = SecureStorage.preferences(context)
        if (!shouldEnqueue(eventId, prefs.getBoolean(KEY_ENABLED, false))) return false
        val request = OneTimeWorkRequestBuilder<SmartSosEscalationWorker>()
            .addTag(WORK_TAG)
            .setInputData(workDataOf(KEY_EVENT_ID to eventId))
            .setInitialDelay(5, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.NOT_REQUIRED).build())
            .build()
        // WorkManager is an optional follow-up. Initialization or enqueue
        // failures must never propagate into the primary SOS dispatch path.
        return runCatching {
            WorkManager.getInstance(context).enqueueUniqueWork(
                WORK_PREFIX + eventId,
                ExistingWorkPolicy.KEEP,
                request
            )
            true
        }.getOrDefault(false)
    }

    internal fun shouldOfferEscalation(
        eventExists: Boolean,
        hasAcknowledgement: Boolean,
        contactCount: Int,
        enabled: Boolean
    ): Boolean = eventExists && !hasAcknowledgement && contactCount > 1 && enabled

    /** Returns the first nonblank backup contact, never the primary contact. */
    internal fun nextRecipient(contacts: List<String>): String? =
        contacts.drop(1).firstOrNull { it.isNotBlank() }?.trim()?.takeIf { it.isNotEmpty() }

    /** Do not schedule or display a reminder unless a usable backup recipient exists. */
    internal fun shouldOfferForContacts(
        eventExists: Boolean,
        hasAcknowledgement: Boolean,
        contacts: List<String>,
        enabled: Boolean
    ): Boolean = shouldOfferEscalation(
        eventExists,
        hasAcknowledgement,
        if (nextRecipient(contacts) == null) 1 else 2,
        enabled
    )

    /** Final notification gate shared by posting logic and deterministic policy tests. */
    internal fun shouldKeepNotification(
        enabled: Boolean,
        eventExists: Boolean,
        hasUserReviewedAcknowledgement: Boolean,
        recipientStillValid: Boolean
    ): Boolean = enabled && eventExists && !hasUserReviewedAcknowledgement && recipientStillValid

    /** Worker gate revalidates current event state and the exact backup recipient. */
    internal fun shouldContinueWorker(
        enabled: Boolean,
        eventExists: Boolean,
        hasUserReviewedAcknowledgement: Boolean,
        contacts: List<String>,
        expectedRecipient: String
    ): Boolean = shouldKeepNotification(
        enabled = enabled,
        eventExists = eventExists,
        hasUserReviewedAcknowledgement = hasUserReviewedAcknowledgement,
        recipientStillValid = nextRecipient(contacts) == expectedRecipient
    )

    internal fun workName(eventId: String) = WORK_PREFIX + eventId

    /** Cancel a pending escalation only after an in-app user-reviewed response is recorded. */
    @Synchronized
    fun cancelForAcknowledgement(context: Context, eventId: String) {
        if (!isValidEventId(eventId)) return
        runCatching { WorkManager.getInstance(context).cancelUniqueWork(workName(eventId)) }
        runCatching { NotificationManagerCompat.from(context).cancel(eventId.hashCode()) }
        runCatching { removeTrackedNotification(context, eventId) }
    }

    /** Turning the opt-in off cancels every queued escalation and its visible notification. */
    @Synchronized
    fun cancelAll(context: Context) {
        // Storage may be unavailable during startup or after a device/storage
        // failure. Work cancellation must still be attempted independently.
        val prefs = runCatching { SecureStorage.preferences(context) }.getOrNull()
        val tracked = prefs?.let {
            runCatching {
                it.getStringSet(KEY_PENDING_NOTIFICATIONS, emptySet())?.toSet().orEmpty()
            }.getOrDefault(emptySet())
        }.orEmpty()
        val history = prefs?.let {
            runCatching { JSONArray(it.getString("event_history", "[]") ?: "[]") }
                .getOrDefault(JSONArray())
        } ?: JSONArray()
        val eventIds = tracked + (0 until history.length()).mapNotNull { index ->
            history.optJSONObject(index)?.optString("eventId")?.takeIf { UUID_PATTERN.matches(it) }
        }
        eventIds.forEach { eventId ->
            runCatching { NotificationManagerCompat.from(context).cancel(eventId.hashCode()) }
        }
        runCatching { prefs?.edit()?.remove(KEY_PENDING_NOTIFICATIONS)?.commit() }
        runCatching { WorkManager.getInstance(context).cancelAllWorkByTag(WORK_TAG) }
    }

    private fun removeTrackedNotification(context: Context, eventId: String) {
        val prefs = SecureStorage.preferences(context)
        val updated = prefs.getStringSet(KEY_PENDING_NOTIFICATIONS, emptySet())
            ?.toMutableSet() ?: mutableSetOf()
        updated.remove(eventId)
        prefs.edit().putStringSet(KEY_PENDING_NOTIFICATIONS, updated).commit()
    }

    @Synchronized
    internal fun showEscalationNotification(context: Context, eventId: String, phone: String, message: String) {
        if (!isValidEventId(eventId) || phone.isBlank()) return
        val prefs = SecureStorage.preferences(context)
        if (!prefs.getBoolean(KEY_ENABLED, false)) return
        // Close the gap between the worker's validation and notification posting:
        // acknowledgement and event deletion are checked again at the UI boundary.
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") }
        catch (_: Exception) { return }
        var currentEvent: org.json.JSONObject? = null
        for (index in 0 until history.length()) {
            val candidate = history.optJSONObject(index) ?: continue
            if (candidate.optString("eventId") == eventId) {
                currentEvent = candidate
                break
            }
        }
        val event = currentEvent ?: return
        val acknowledgement = event.optJSONObject("guardianAcknowledgement")?.optString("source")
        val currentContacts = event.optJSONArray("contacts") ?: JSONArray()
        val numbers = (0 until currentContacts.length()).map { currentContacts.optString(it) }
        if (!shouldKeepNotification(
                enabled = prefs.getBoolean(KEY_ENABLED, false),
                eventExists = true,
                hasUserReviewedAcknowledgement = GuardianSmsAcknowledgementPolicy.isUserReviewedAcknowledgement(acknowledgement),
                recipientStillValid = shouldOfferForContacts(true, false, numbers, true) && nextRecipient(numbers) == phone
            )) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID, "Smart SOS escalation", NotificationManager.IMPORTANCE_HIGH
            ))
        }
        val composeIntent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("smsto:" + Uri.encode(phone))
            putExtra("sms_body", message)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val pending = PendingIntent.getActivity(
            context, eventId.hashCode(), composeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("SheSafe: no guardian response recorded")
            .setContentText("Review an escalation message to your next saved contact.")
            .setStyle(NotificationCompat.BigTextStyle().bigText("No user-reviewed acknowledgement is recorded for this SOS event. A matched SMS alone does not verify identity or safety. Review the prepared message before sending. SMS is not sent automatically."))
            .setContentIntent(pending)
            .addAction(android.R.drawable.ic_dialog_email, "Review SMS", pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        val tracked = prefs.getStringSet(KEY_PENDING_NOTIFICATIONS, emptySet())
            ?.toMutableSet() ?: mutableSetOf()
        tracked.add(eventId)
        if (!prefs.edit().putStringSet(KEY_PENDING_NOTIFICATIONS, tracked).commit()) return
        // Recheck opt-out/acknowledgement after tracking so cancellation can find
        // every notification even if the event was removed from history.
        if (!prefs.getBoolean(KEY_ENABLED, false)) {
            NotificationManagerCompat.from(context).cancel(eventId.hashCode())
            removeTrackedNotification(context, eventId)
            return
        }
        val finalHistory = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") }
        catch (_: Exception) { JSONArray() }
        val finalEvent = (0 until finalHistory.length()).firstNotNullOfOrNull { index ->
            finalHistory.optJSONObject(index)?.takeIf { it.optString("eventId") == eventId }
        }
        val finalAcknowledged = GuardianSmsAcknowledgementPolicy.isUserReviewedAcknowledgement(
            finalEvent?.optJSONObject("guardianAcknowledgement")?.optString("source")
        )
        if (!shouldKeepNotification(
                enabled = prefs.getBoolean(KEY_ENABLED, false),
                eventExists = finalEvent != null,
                hasUserReviewedAcknowledgement = finalAcknowledged,
                recipientStillValid = finalEvent?.optJSONArray("contacts")?.let { latest ->
                    nextRecipient((0 until latest.length()).map { latest.optString(it) }) == phone
                } == true
            )
        ) {
            removeTrackedNotification(context, eventId)
            return
        }
        try {
            NotificationManagerCompat.from(context).notify(eventId.hashCode(), notification)
        } catch (_: Exception) {
            removeTrackedNotification(context, eventId)
            /* Notifications are optional; SOS remains unaffected. */
        }
    }
}

class SmartSosEscalationWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    override fun doWork(): Result {
        val eventId = inputData.getString("event_id") ?: return Result.failure()
        if (!SmartSosEscalation.isValidEventId(eventId)) return Result.failure()
        val prefs = SecureStorage.preferences(applicationContext)
        if (!prefs.getBoolean(SmartSosEscalation.KEY_ENABLED, false)) return Result.success()
        val history = try { JSONArray(prefs.getString("event_history", "[]") ?: "[]") } catch (_: Exception) { return Result.success() }
        var event: org.json.JSONObject? = null
        for (i in 0 until history.length()) {
            val candidate = history.optJSONObject(i) ?: continue
            if (candidate.optString("eventId") == eventId) { event = candidate; break }
        }
        val current = event ?: return Result.success()
        val contacts = current.optJSONArray("contacts") ?: JSONArray()
        val acknowledgementSource = current.optJSONObject("guardianAcknowledgement")?.optString("source")
        val hasUserReviewedAcknowledgement =
            GuardianSmsAcknowledgementPolicy.isUserReviewedAcknowledgement(acknowledgementSource)
        val contactNumbers = (0 until contacts.length()).map { contacts.optString(it) }
        // Escalate to the next nonblank backup recipient. A human reviews and sends the SMS.
        val phone = SmartSosEscalation.nextRecipient(contactNumbers) ?: return Result.success()
        if (!SmartSosEscalation.shouldContinueWorker(
                enabled = prefs.getBoolean(SmartSosEscalation.KEY_ENABLED, false),
                eventExists = true,
                hasUserReviewedAcknowledgement = hasUserReviewedAcknowledgement,
                contacts = contactNumbers,
                expectedRecipient = phone
            )
        ) return Result.success()
        val message = "SheSafe SOS follow-up: I have not recorded a user-reviewed guardian response to emergency event $eventId. Please contact me and check whether help is needed."

        // Re-read the opt-in and event immediately before posting. The user may
        // have disabled escalation, acknowledged the event, or deleted its
        // history while this worker was preparing the notification.
        if (!prefs.getBoolean(SmartSosEscalation.KEY_ENABLED, false)) return Result.success()
        val latestHistory = try {
            JSONArray(prefs.getString("event_history", "[]") ?: "[]")
        } catch (_: Exception) {
            return Result.success()
        }
        var latestEvent: org.json.JSONObject? = null
        for (i in 0 until latestHistory.length()) {
            val candidate = latestHistory.optJSONObject(i) ?: continue
            if (candidate.optString("eventId") == eventId) {
                latestEvent = candidate
                break
            }
        }
        val latest = latestEvent ?: return Result.success()
        val latestContacts = latest.optJSONArray("contacts") ?: JSONArray()
        val latestAcknowledgement = latest.optJSONObject("guardianAcknowledgement")?.optString("source")
        val latestContactNumbers = (0 until latestContacts.length()).map { latestContacts.optString(it) }
        val latestPhone = SmartSosEscalation.nextRecipient(latestContactNumbers) ?: return Result.success()
        if (!SmartSosEscalation.shouldContinueWorker(
                enabled = prefs.getBoolean(SmartSosEscalation.KEY_ENABLED, false),
                eventExists = true,
                hasUserReviewedAcknowledgement = GuardianSmsAcknowledgementPolicy.isUserReviewedAcknowledgement(latestAcknowledgement),
                contacts = latestContactNumbers,
                expectedRecipient = latestPhone
            )
        ) return Result.success()

        // Notification delivery is optional and must not crash or retry the SOS worker.
        try {
            SmartSosEscalation.showEscalationNotification(applicationContext, eventId, latestPhone, message)
        } catch (_: Exception) {
            // Keep the primary SOS flow independent of notification infrastructure.
        }
        return Result.success()
    }
}

@Composable
fun SmartSosEscalationSettingsCard() {
    val context = LocalContext.current
    val prefs = remember { SecureStorage.preferences(context) }
    var enabled by remember { mutableStateOf(prefs.getBoolean(SmartSosEscalation.KEY_ENABLED, false)) }
    var status by remember { mutableStateOf<String?>(null) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Smart SOS escalation", style = MaterialTheme.typography.titleMedium)
            Text("When enabled, SheSafe waits five minutes after an SOS. If no guardian response is recorded and at least two contacts were saved for that event, it offers a prepared SMS to the next available backup contact. You must review and tap Send. It does not automatically send messages.", style = MaterialTheme.typography.bodySmall)
            Text("A recorded SMS reply is not authenticated proof of identity or safety. Escalation requires background work and notifications to be allowed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(if (enabled) "Enabled" else "Off")
                Switch(
                    checked = enabled,
                    onCheckedChange = { next ->
                        val saved = prefs.edit().putBoolean(SmartSosEscalation.KEY_ENABLED, next).commit()
                        enabled = saved && next
                        if (saved && !next) SmartSosEscalation.cancelAll(context)
                        status = if (saved) {
                            if (next) "Smart SOS escalation enabled for future SOS events." else "Smart SOS escalation disabled and queued prompts cancelled."
                        } else "Could not save this setting."
                    },
                    modifier = Modifier.semantics {
                        contentDescription = "Smart SOS escalation"
                        stateDescription = if (enabled) "On" else "Off"
                    }
                )
            }
            status?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}
