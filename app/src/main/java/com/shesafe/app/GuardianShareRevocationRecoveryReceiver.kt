package com.shesafe.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Restores durable guardian-link revocations after reboot or app replacement. */
class GuardianShareRevocationRecoveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        PrivacyControls.removeRetiredFeatureData(context.applicationContext)
        GuardianShareRevocationScheduler.restorePending(context.applicationContext)
    }
}
