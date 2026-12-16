package com.shesafe.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GuardianRevocationQueuePolicyTest {
    private fun id(number: Int) =
        "550e8400-e29b-41d4-a716-" + number.toString().padStart(12, '0')

    @Test fun normalizesQueueByRemovingInvalidAndDuplicateIdentifiers() {
        assertEquals(
            listOf(id(1), id(2)),
            GuardianRevocationQueuePolicy.normalize(listOf(id(1), "invalid", id(1), id(2)))
        )
    }

    @Test fun addIsIdempotentForAlreadyQueuedSession() {
        assertEquals(
            listOf(id(1)),
            GuardianRevocationQueuePolicy.add(listOf(id(1)), id(1))
        )
    }

    @Test fun addRejectsInvalidSessionIdentifiers() {
        assertNull(GuardianRevocationQueuePolicy.add(emptyList(), "not-a-session"))
    }

    @Test fun persistedQueueSizeMustRemainWithinCapacity() {
        assertEquals(true, GuardianRevocationQueuePolicy.isValidQueueSize(0))
        assertEquals(true, GuardianRevocationQueuePolicy.isValidQueueSize(100))
        assertEquals(false, GuardianRevocationQueuePolicy.isValidQueueSize(-1))
        assertEquals(false, GuardianRevocationQueuePolicy.isValidQueueSize(101))
    }

    @Test fun queueIsBoundedToOneHundredSessions() {
        val full = (1..100).map(::id)
        assertEquals(100, GuardianRevocationQueuePolicy.normalize(full).size)
        assertNull(GuardianRevocationQueuePolicy.add(full, id(101)))
    }

    @Test fun normalizationKeepsFirstOccurrencesAndCapsCorruptOversizedQueue() {
        val oversized = (1..120).map(::id) + listOf(id(1), "invalid")
        val normalized = GuardianRevocationQueuePolicy.normalize(oversized)
        assertEquals(100, normalized.size)
        assertEquals(id(1), normalized.first())
        assertEquals(id(100), normalized.last())
    }

    @Test fun removeOnlyRemovesTheRequestedSession() {
        assertEquals(
            listOf(id(1), id(3)),
            GuardianRevocationQueuePolicy.remove(listOf(id(1), id(2), id(3)), id(2))
        )
    }
}

class GuardianRevocationQueuePolicyAdditionalTests {
    private fun id(number: Int) =
        "550e8400-e29b-41d4-a716-" + number.toString().padStart(12, '0')


    @Test fun normalizesUuidCaseBeforeDeduplicatingQueueEntries() {
        assertEquals(
            listOf(id(1)),
            GuardianRevocationQueuePolicy.normalize(listOf(id(1).uppercase(), id(1)))
        )
        assertEquals(
            listOf(id(1)),
            GuardianRevocationQueuePolicy.add(listOf(id(1)), id(1).uppercase())
        )
    }

    @Test fun removesQueuedSessionRegardlessOfUuidLetterCase() {
        assertEquals(
            listOf(id(2)),
            GuardianRevocationQueuePolicy.remove(listOf(id(1).uppercase(), id(2)), id(1))
        )
    }
    @Test fun caseVariantsDoNotConsumeAdditionalQueueCapacity() {
        val firstHundred = (1..100).map(::id)
        val withCaseDuplicate = firstHundred + id(1).uppercase()
        assertEquals(100, GuardianRevocationQueuePolicy.normalize(withCaseDuplicate).size)
        assertNull(GuardianRevocationQueuePolicy.add(withCaseDuplicate, id(101)))
    }

    @Test fun rejectsNonVersionFourAndWrongVariantSessionIdentifiers() {
        assertNull(GuardianRevocationQueuePolicy.add(emptyList(), "550e8400-e29b-11d4-a716-446655440000"))
        assertNull(GuardianRevocationQueuePolicy.add(emptyList(), "550e8400-e29b-41d4-7116-446655440000"))
    }

}
