package com.shesafe.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restores the saved Safe Journey ETA reminder; never starts tracking or contacts anyone. */
class SafeJourneyRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        GuardianShareRevocationScheduler.restorePending(context.applicationContext)
        SafeJourneyStore.restorePendingReminder(context.applicationContext)
    }
}
