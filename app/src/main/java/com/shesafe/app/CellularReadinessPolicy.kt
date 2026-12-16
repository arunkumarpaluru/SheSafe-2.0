package com.shesafe.app

/** Honest device-level warning for cellular emergency actions. */
object CellularReadinessPolicy {
    enum class Status(val label: String, val detail: String) {
        AIRPLANE_MODE("Airplane mode active", "Cellular service is likely unavailable; turn off airplane mode before relying on carrier SMS or calls"),
        AIRPLANE_MODE_UNKNOWN("Airplane mode status unknown", "Android did not allow the app to read airplane-mode status; verify cellular service before relying on carrier SMS or calls"),
        NO_TELEPHONY("No telephony hardware", "This device does not advertise SMS or calling hardware; carrier alerts and calls may not work"),
        SMS_ONLY("SMS-capable device", "SMS hardware is detected but calling hardware is not; carrier SMS still depends on an active SIM and network service"),
        CALL_ONLY("Calling-capable device", "Calling hardware is detected but SMS hardware is not; carrier SMS may not work"),
        AVAILABLE("Telephony hardware detected", "SMS and calling hardware are detected; an active SIM, carrier service, permissions and network coverage are still required")
    }

    /**
     * A null airplane-mode value means the system setting could not be read.
     * Unknown is deliberately distinct from disabled so readiness never fails open.
     */
    fun assess(airplaneMode: Boolean?, smsHardware: Boolean, callingHardware: Boolean): Status = when {
        airplaneMode == null -> Status.AIRPLANE_MODE_UNKNOWN
        airplaneMode -> Status.AIRPLANE_MODE
        !smsHardware && !callingHardware -> Status.NO_TELEPHONY
        smsHardware && !callingHardware -> Status.SMS_ONLY
        !smsHardware && callingHardware -> Status.CALL_ONLY
        else -> Status.AVAILABLE
    }
}
