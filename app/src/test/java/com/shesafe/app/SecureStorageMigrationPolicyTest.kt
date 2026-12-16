package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Test

class SecureStorageMigrationPolicyTest {
    @Test fun supportsSharedPreferencesPrimitiveValues() {
        listOf("value", true, 7, 9L, 1.5f).forEach { value ->
            assertEquals(true, SecureStorageMigrationPolicy.isSupportedValue(value))
        }
    }

    @Test fun supportsStringSetsIncludingEmptySets() {
        assertEquals(true, SecureStorageMigrationPolicy.isSupportedValue(setOf("one", "two")))
        assertEquals(true, SecureStorageMigrationPolicy.isSupportedValue(emptySet<String>()))
    }

    @Test fun rejectsSetsContainingNonStringValues() {
        assertEquals(false, SecureStorageMigrationPolicy.isSupportedValue(setOf("valid", 42)))
    }

    @Test fun rejectsUnsupportedAndNullValues() {
        assertEquals(false, SecureStorageMigrationPolicy.isSupportedValue(null))
        assertEquals(false, SecureStorageMigrationPolicy.isSupportedValue(byteArrayOf(1, 2)))
    }
}
