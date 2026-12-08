package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class EmergencyPermissionPolicyTest {
    @Test fun requestsSmsAndCallPermissionsWhenBothAreMissing() {
        assertEquals(
            listOf("SEND_SMS", "CALL_PHONE"),
            EmergencyPermissionPolicy.missingCriticalPermissions(false, false, "SEND_SMS", "CALL_PHONE")
        )
    }

    @Test fun requestsOnlyTheMissingCorePermission() {
        assertEquals(
            listOf("CALL_PHONE"),
            EmergencyPermissionPolicy.missingCriticalPermissions(true, false, "SEND_SMS", "CALL_PHONE")
        )
        assertEquals(
            listOf("SEND_SMS"),
            EmergencyPermissionPolicy.missingCriticalPermissions(false, true, "SEND_SMS", "CALL_PHONE")
        )
    }

    @Test fun requestsNoPermissionsWhenCoreSosActionsAreAlreadyAllowed() {
        assertEquals(
            emptyList<String>(),
            EmergencyPermissionPolicy.missingCriticalPermissions(true, true, "SEND_SMS", "CALL_PHONE")
        )
    }

    @Test fun locationPermissionIsNotACoreSosPrerequisite() {
        assertEquals(
            listOf("SEND_SMS"),
            EmergencyPermissionPolicy.missingCriticalPermissions(false, true, "SEND_SMS", "CALL_PHONE")
        )
    }

    @Test fun unrelatedPermissionRequestDoesNotReportSmsOrCallDenials() {
        assertEquals(
            emptyList<String>(),
            EmergencyPermissionPolicy.deniedCriticalPermissions(
                requestedPermissions = listOf("CAMERA"),
                smsGranted = false,
                callGranted = false,
                smsPermission = "SEND_SMS",
                callPermission = "CALL_PHONE"
            )
        )
    }

    @Test fun reportsOnlyTheDeniedCriticalPermissionThatWasRequested() {
        assertEquals(
            listOf("CALL_PHONE"),
            EmergencyPermissionPolicy.deniedCriticalPermissions(
                requestedPermissions = listOf("CALL_PHONE"),
                smsGranted = false,
                callGranted = false,
                smsPermission = "SEND_SMS",
                callPermission = "CALL_PHONE"
            )
        )
    }

    @Test fun reportsBothDeniedCriticalPermissionsWhenBothWereRequested() {
        assertEquals(
            listOf("SEND_SMS", "CALL_PHONE"),
            EmergencyPermissionPolicy.deniedCriticalPermissions(
                requestedPermissions = listOf("SEND_SMS", "CALL_PHONE"),
                smsGranted = false,
                callGranted = false,
                smsPermission = "SEND_SMS",
                callPermission = "CALL_PHONE"
            )
        )
    }
    
    @Test fun permissionDenialExplainsHowToRecoverInSettings() {
        assertEquals(
            "SMS permission was denied. SOS will continue only with actions currently allowed. To enable it later, open Profile & settings > Permission center.",
            EmergencyPermissionPolicy.permissionRecoveryMessage("SMS")
        )
    }
}
