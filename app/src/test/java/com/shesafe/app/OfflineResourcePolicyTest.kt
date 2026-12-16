package com.shesafe.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineResourcePolicyTest {
    @Test fun optionalPhoneAcceptsBlankOrSevenToFifteenDigits() {
        assertTrue(OfflineResourcePolicy.isValidPhone(""))
        assertTrue(OfflineResourcePolicy.isValidPhone("+91 98765-43210"))
        assertTrue(OfflineResourcePolicy.isValidPhone("1234567"))
        assertFalse(OfflineResourcePolicy.isValidPhone("123456"))
        assertFalse(OfflineResourcePolicy.isValidPhone("1234567890123456"))
        assertFalse(OfflineResourcePolicy.isValidPhone("call me"))
    }
}
