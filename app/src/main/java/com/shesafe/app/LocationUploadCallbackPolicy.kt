package com.shesafe.app

/** Prevents late callbacks from a revoked or replaced location-share session. */
internal object LocationUploadCallbackPolicy {
    fun isCurrentSession(currentSessionId: String?, callbackSessionId: String): Boolean =
        currentSessionId != null &&
            GuardianRevocationQueuePolicy.isValidSessionId(currentSessionId) &&
            GuardianRevocationQueuePolicy.isValidSessionId(callbackSessionId) &&
            currentSessionId.equals(callbackSessionId, ignoreCase = true)
}
