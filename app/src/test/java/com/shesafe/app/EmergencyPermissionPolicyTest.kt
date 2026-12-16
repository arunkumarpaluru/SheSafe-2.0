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

    @Test fun blankPermissionIdentifiersAreNeverRequested() {
        assertEquals(
            emptyList<String>(),
            EmergencyPermissionPolicy.missingCriticalPermissions(false, false, " ", "")
        )
    }

    @Test fun locationPermissionIsNotACoreSosPrerequisite() {
        assertEquals(
            listOf("SEND_SMS"),
            EmergencyPermissionPolicy.missingCriticalPermissions(false, true, "SEND_SMS", "CALL_PHONE")
        )
    }
}

class EmergencyPermissionPolicyAdditionalTests {
    @Test fun blankSmsPermissionDoesNotSuppressValidCallPermission() {
        assertEquals(
            listOf("CALL_PHONE"),
            EmergencyPermissionPolicy.missingCriticalPermissions(false, false, " ", "CALL_PHONE")
        )
    }

    @Test fun duplicatePermissionIdentifiersAreReturnedOnlyOnce() {
        assertEquals(
            listOf("CALL_PHONE"),
            EmergencyPermissionPolicy.missingCriticalPermissions(false, false, "CALL_PHONE", "CALL_PHONE")
        )
    }

}
