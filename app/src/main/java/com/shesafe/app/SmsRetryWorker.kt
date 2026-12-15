package com.shesafe.app

import android.Manifest
import android.content.pm.PackageManager
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import androidx.work.BackoffPolicy
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import java.util.concurrent.TimeUnit

/** Retries only SMS segments explicitly reported failed by Android's SMS_SENT callback. */
class SmsRetryWorker(appContext: android.content.Context, params: WorkerParameters) : Worker(appContext, params) {
    override fun doWork(): Result {
        val eventId = inputData.getString(KEY_EVENT_ID)
        val phone = inputData.getString(KEY_PHONE)
        if (!SmsRetryPolicy.isValidRetryInput(eventId, phone)) return Result.failure()
        eventId ?: return Result.failure()
        phone ?: return Result.failure()
        if (ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            updateStatus(eventId, phone, "Failed: SMS permission unavailable; open SheSafe to retry")
            return Result.failure()
        }
        val prefs = try {
            SecureStorage.preferences(applicationContext)
        } catch (_: Exception) {
            return storageUnavailableResult()
        }
        // Fail closed: a corrupt history must not silently discard a pending retry.
        val history = synchronized(EmergencyEventHistoryStorage.lock) {
            try {
                JSONArray(prefs.getString("event_history", "[]") ?: "[]")
            } catch (_: Exception) {
                return Result.failure()
            }
        }
        var message = ""
        var retryAttempt = 0
        var failedParts = emptyList<Int>()
        var totalParts = 0
        var found = false
        for (i in 0 until history.length()) {
            val event = history.optJSONObject(i) ?: continue
            if (event.optString("eventId") != eventId) continue
            message = event.optString("message")
            val recipients = event.optJSONArray("recipients") ?: JSONArray()
            for (j in 0 until recipients.length()) {
                val recipient = recipients.optJSONObject(j) ?: continue
                if (recipient.optString("phone") != phone) continue
                found = true
                retryAttempt = recipient.optInt("retryCount", 0)
                val statuses = recipient.optJSONArray("sentParts") ?: JSONArray()
                totalParts = statuses.length()
                val states = (0 until statuses.length()).map { statuses.optString(it, "Pending") }
                // Wait for every original segment callback before retrying, so a fast
                // first failure cannot race later callbacks and omit failed segments.
                val decision = SmsRetryPolicy.failedSegments(states)
                if (decision == null) {
                    // Never resend while the original segment outcome is unknown.
                    // Bound callback waiting so this work cannot retry indefinitely.
                    if (SmsRetryPolicy.callbackWaitExpired(runAttemptCount, MAX_CALLBACK_WAIT_ATTEMPTS)) {
                        updateStatus(eventId, phone, "Status unknown: SMS callback timed out; no duplicate retry sent")
                        return Result.failure()
                    }
                    return Result.retry()
                }
                failedParts = decision
                break
            }
        }
        if (!found || message.isBlank() || failedParts.isEmpty()) return Result.success()
        if (!SmsRetryPolicy.retryAllowed(retryAttempt, MAX_RETRIES)) {
            updateStatus(eventId, phone, "Failed after " + MAX_RETRIES + " retry attempts")
            return Result.failure()
        }
        val manager = try {
            @Suppress("DEPRECATION")
            applicationContext.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
        } catch (_: Exception) {
            updateStatus(eventId, phone, "Failed: SMS service unavailable")
            return Result.failure()
        }
        val parts = try { manager.divideMessage(message) } catch (_: Exception) {
            updateStatus(eventId, phone, "Failed: unable to prepare SMS retry")
            return Result.failure()
        }
        if (totalParts != parts.size) {
            updateStatus(eventId, phone, "Failed: SMS segment data inconsistent; manual review required")
            return Result.failure()
        }
        val nextAttempt = retryAttempt + 1
        when (markRetryingIfUnchanged(eventId, phone, retryAttempt, failedParts, totalParts, nextAttempt)) {
            RetryClaimResult.CLAIMED -> Unit
            RetryClaimResult.STALE -> {
                if (runAttemptCount < MAX_CALLBACK_WAIT_ATTEMPTS) return Result.retry()
                updateStatus(eventId, phone, "Status changed during retry preparation; no retry submitted")
                return Result.failure()
            }
            RetryClaimResult.STORAGE_UNAVAILABLE -> return storageUnavailableResult()
            RetryClaimResult.EVENT_MISSING -> return Result.success()
        }
        var submitted = 0
        var rejected = 0
        for (partIndex in failedParts) {
            try {
                val intent = android.content.Intent(applicationContext, SmsStatusReceiver::class.java).apply {
                    action = ACTION_SMS_SENT
                    data = android.net.Uri.parse("shesafe://sms-callback/${android.net.Uri.encode(eventId)}/${phone.hashCode()}/$partIndex/$nextAttempt/sent")
                    putExtra("event_id", eventId)
                    putExtra("phone", phone)
                    putExtra("part_index", partIndex)
                    putExtra("part_count", parts.size)
                    putExtra("retry_attempt", nextAttempt)
                }
                val requestCode = (eventId + phone).hashCode() * 31 + partIndex * 7 + nextAttempt
                val flags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                val sentPending = android.app.PendingIntent.getBroadcast(
                    applicationContext, requestCode, intent, flags
                )
                val deliveryIntent = android.content.Intent(applicationContext, SmsStatusReceiver::class.java).apply {
                    action = "com.shesafe.app.SMS_DELIVERED"
                    data = android.net.Uri.parse("shesafe://sms-callback/${android.net.Uri.encode(eventId)}/${phone.hashCode()}/$partIndex/$nextAttempt/delivered")
                    putExtra("event_id", eventId)
                    putExtra("phone", phone)
                    putExtra("part_index", partIndex)
                    putExtra("part_count", parts.size)
                    putExtra("retry_attempt", nextAttempt)
                }
                val deliveryPending = android.app.PendingIntent.getBroadcast(
                    applicationContext, requestCode + 1_000_000, deliveryIntent, flags
                )
                manager.sendTextMessage(phone, null, parts[partIndex], sentPending, deliveryPending)
                submitted++
            } catch (_: Exception) {
                rejected++
                markPartFailed(eventId, phone, partIndex, parts.size, nextAttempt)
            }
        }
        if (SmsRetryPolicy.shouldScheduleAfterSubmissionFailure(rejected, nextAttempt, MAX_RETRIES)) {
            try {
                // Wait for any accepted segments to report before retrying rejected ones.
                enqueue(applicationContext, eventId, phone, nextAttempt)
            } catch (_: Exception) {
                updateStatus(eventId, phone, "Failed: retry scheduler unavailable after submission rejection")
                return Result.failure()
            }
        }
        if (submitted == 0 && rejected == 0) {
            updateStatus(eventId, phone, "Failed: no SMS segments were submitted")
            return Result.failure()
        }
        if (rejected > 0 && !SmsRetryPolicy.retryAllowed(nextAttempt, MAX_RETRIES)) {
            updateStatus(eventId, phone, if (submitted == 0) {
                "Failed: retry submission rejected; retry limit reached"
            } else {
                "Retry limit reached; one or more SMS parts were rejected"
            })
            return if (submitted == 0) Result.failure() else Result.success()
        }
        return Result.success()
    }

    private fun storageUnavailableResult(): Result =
        if (runAttemptCount < MAX_STORAGE_ATTEMPTS) Result.retry() else Result.failure()

    private fun updateStatus(eventId: String, phone: String, status: String): Boolean =
        mutateRecipient(eventId, phone) { it.put("sentStatus", status) }

    /**
     * Revalidate the callback snapshot and claim the retry in one critical section.
     * A late carrier callback may have changed the failed-segment set after doWork()
     * first read it; never submit from that stale snapshot.
     */
    private enum class RetryClaimResult { CLAIMED, STALE, STORAGE_UNAVAILABLE, EVENT_MISSING }

    private fun markRetryingIfUnchanged(
        eventId: String,
        phone: String,
        expectedRetryCount: Int,
        expectedFailedParts: List<Int>,
        expectedPartCount: Int,
        attempt: Int
    ): RetryClaimResult = synchronized(EmergencyEventHistoryStorage.lock) {
        try {
            val prefs = SecureStorage.preferences(applicationContext)
            val history = JSONArray(prefs.getString("event_history", "[]") ?: "[]")
            for (i in 0 until history.length()) {
                val event = history.optJSONObject(i) ?: continue
                if (event.optString("eventId") != eventId) continue
                val recipients = event.optJSONArray("recipients") ?: return@synchronized RetryClaimResult.STALE
                for (j in 0 until recipients.length()) {
                    val recipient = recipients.optJSONObject(j) ?: continue
                    if (recipient.optString("phone") != phone) continue
                    if (recipient.optInt("retryCount", 0) != expectedRetryCount) return@synchronized RetryClaimResult.STALE
                    val statuses = recipient.optJSONArray("sentParts") ?: return@synchronized RetryClaimResult.STALE
                    if (statuses.length() != expectedPartCount) return@synchronized RetryClaimResult.STALE
                    val currentFailedParts = SmsRetryPolicy.failedSegments(
                        (0 until statuses.length()).map { statuses.optString(it, "Pending") }
                    ) ?: return@synchronized RetryClaimResult.STALE
                    if (currentFailedParts != expectedFailedParts) return@synchronized RetryClaimResult.STALE
                    recipient.put("retryCount", attempt)
                    recipient.put("sentStatus", "Retrying (attempt " + attempt + " of " + MAX_RETRIES + ")")
                    event.put("recipients", recipients)
                    return@synchronized if (prefs.edit().putString("event_history", history.toString()).commit()) {
                        RetryClaimResult.CLAIMED
                    } else RetryClaimResult.STORAGE_UNAVAILABLE
                }
            }
            RetryClaimResult.EVENT_MISSING
        } catch (_: Exception) {
            RetryClaimResult.STORAGE_UNAVAILABLE
        }
    }
    private fun markPartFailed(eventId: String, phone: String, part: Int, count: Int, attempt: Int) = mutateRecipient(eventId, phone) {
        val statuses = it.optJSONArray("sentParts") ?: JSONArray()
        val attempts = it.optJSONArray("sentPartAttempts") ?: JSONArray()
        while (statuses.length() < count) statuses.put("Pending")
        while (attempts.length() < count) attempts.put(-1)
        statuses.put(part, "FAILED")
        attempts.put(part, attempt)
        it.put("sentParts", statuses)
        it.put("sentPartAttempts", attempts)
    }
    private fun mutateRecipient(eventId: String, phone: String, change: (org.json.JSONObject) -> Unit): Boolean =
        synchronized(EmergencyEventHistoryStorage.lock) { runCatching {
            val prefs = SecureStorage.preferences(applicationContext)
            val history = JSONArray(prefs.getString("event_history", "[]") ?: "[]")
            var updated = false
            for (i in 0 until history.length()) {
                val event = history.optJSONObject(i) ?: continue
                if (event.optString("eventId") != eventId) continue
                val recipients = event.optJSONArray("recipients") ?: JSONArray()
                for (j in 0 until recipients.length()) {
                    val recipient = recipients.optJSONObject(j) ?: continue
                    if (recipient.optString("phone") == phone) {
                        change(recipient)
                        updated = true
                        break
                    }
                }
                event.put("recipients", recipients)
                break
            }
            updated && prefs.edit().putString("event_history", history.toString()).commit()
        }.getOrDefault(false) }

    companion object {
        const val KEY_EVENT_ID = "event_id"
        const val KEY_PHONE = "phone"
        const val WORK_TAG = "shesafe-sms-retry"
        const val MAX_RETRIES = 2
        const val MAX_CALLBACK_WAIT_ATTEMPTS = 3
        const val MAX_STORAGE_ATTEMPTS = 3
        fun enqueue(context: android.content.Context, eventId: String, phone: String, attempt: Int) {
            val request = OneTimeWorkRequestBuilder<SmsRetryWorker>()
                .addTag(WORK_TAG)
                .setInputData(Data.Builder().putString(KEY_EVENT_ID, eventId).putString(KEY_PHONE, phone).build())
                .setInitialDelay(30, TimeUnit.SECONDS)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "sms-retry-" + eventId + "-" + phone.hashCode() + "-" + attempt,
                androidx.work.ExistingWorkPolicy.KEEP, request
            )
        }
    }
}
