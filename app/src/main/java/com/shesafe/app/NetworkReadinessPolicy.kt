package com.shesafe.app

/** Separates an available network from Android's validated internet connectivity signal. */
object NetworkReadinessPolicy {
    enum class Status(val label: String, val detail: String) {
        CONNECTED("Connected", "Android reports validated internet access; carrier SMS does not require internet"),
        LIMITED("Limited", "A network advertises internet capability, but Android has not validated internet access; carrier SMS may still work"),
        SIGN_IN_REQUIRED("Sign-in required", "The active network reports a captive portal; complete its sign-in if internet access is needed; carrier SMS may still work"),
        UNAVAILABLE("Unavailable", "No validated internet connection is available; carrier SMS may still work")
    }

    fun assess(hasInternetCapability: Boolean, isValidated: Boolean, isCaptivePortal: Boolean): Status = when {
        isValidated && hasInternetCapability -> Status.CONNECTED
        isCaptivePortal -> Status.SIGN_IN_REQUIRED
        hasInternetCapability -> Status.LIMITED
        else -> Status.UNAVAILABLE
    }
}
