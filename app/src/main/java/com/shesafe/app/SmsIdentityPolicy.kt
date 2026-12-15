package com.shesafe.app

import java.security.MessageDigest

/** Stable, non-reversible recipient identity for callback and WorkManager keys. */
internal object SmsIdentityPolicy {
    fun recipientToken(phone: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(phone.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }

    fun callbackData(eventId: String, phone: String, part: Int, attempt: Int, kind: String): String =
        "shesafe://sms-callback/$eventId/${recipientToken(phone)}/$part/$attempt/$kind"

    fun uniqueRetryWorkName(eventId: String, phone: String, attempt: Int): String =
        "sms-retry-$eventId-${recipientToken(phone)}-$attempt"
}
