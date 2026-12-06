package com.petalquest.core.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException

class NotificationRefreshTest {
    @Test fun familyNoticeOutageStillRecoversParentCheckins() = runBlocking {
        var recovered=false
        assertTrue(refreshNotificationsAndReminders({}, {}, { false }, { throw IOException() }, { recovered=true }))
        assertTrue(recovered)
    }
    @Test fun parentCheckinOutageStillRefreshesRemindersAndFamilyNotices() = runBlocking {
        var reminders=false;var family=false
        assertTrue(refreshNotificationsAndReminders({}, { reminders=true }, { false }, { family=true }, { throw IOException() }))
        assertTrue(reminders);assertTrue(family)
    }
    @Test fun temporarySnapshotFailureStillRecoversNoticesAndPropagates() = runBlocking {
        val failure=IOException()
        var recovered=false
        try {
            refreshNotificationsAndReminders({}, { throw failure }, { false }, { recovered=true })
            fail("Snapshot failure must propagate")
        } catch(actual:IOException) { assertSame(failure,actual) }
        assertTrue(recovered)
    }
    @Test fun registrationOutageDoesNotStarveNoticeRecovery() = runBlocking {
        var recovered=false
        assertTrue(refreshNotificationsAndReminders({ throw IOException() },{}, { false }, { recovered=true }))
        assertTrue(recovered)
    }
    @Test fun noticeOutageRequestsRetryAfterRemindersRefresh() = runBlocking {
        var refreshed=false
        assertTrue(refreshNotificationsAndReminders({}, { refreshed=true }, { false }, { throw IOException() }))
        assertTrue(refreshed)
    }
    @Test fun registrationOutageStillRefreshesReminderSnapshotAndRequestsRetry() = runBlocking {
        val calls=mutableListOf<String>()
        val retry=refreshNotificationsAndReminders(
            { calls.add("register");throw IOException("offline registration") },
            { calls.add("authorized snapshot") },{ false })
        assertEquals(listOf("register","authorized snapshot"),calls)
        assertTrue(retry)
    }
    @Test fun successfulRegistrationAndSnapshotNeedNoRetry() = runBlocking {
        var refreshed=false
        assertFalse(refreshNotificationsAndReminders({}, { refreshed=true },{ false }))
        assertTrue(refreshed)
    }
    @Test fun cancellationStopsBeforeSnapshotAndPropagatesSameFailure() = runBlocking {
        val failure=CancellationException("cancelled")
        var refreshed=false
        try {
            refreshNotificationsAndReminders({ throw failure },{ refreshed=true },{ false })
            fail("Cancellation must propagate")
        } catch(actual:CancellationException) { assertSame(failure,actual) }
        assertFalse(refreshed)
    }
    @Test fun authorizationDenialKeepsFailClosedPath() = runBlocking {
        val denial=IllegalStateException("membership revoked")
        var refreshed=false
        try {
            refreshNotificationsAndReminders({ throw denial },{ refreshed=true },{ it===denial })
            fail("Access denial must propagate")
        } catch(actual:IllegalStateException) { assertSame(denial,actual) }
        assertFalse(refreshed)
    }
    @Test fun snapshotFailureIsNeverHiddenByRegistrationOutage() = runBlocking {
        val deniedSnapshot=IllegalStateException("snapshot unauthorized")
        try {
            refreshNotificationsAndReminders({ throw IOException() },{ throw deniedSnapshot },{ false })
            fail("Snapshot failure must propagate")
        } catch(actual:IllegalStateException) { assertSame(deniedSnapshot,actual) }
    }
}
