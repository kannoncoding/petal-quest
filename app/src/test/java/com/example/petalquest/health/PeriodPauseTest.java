package com.example.petalquest.health;

import com.petalquest.core.health.CycleVault.Period;
import org.junit.Test;
import static org.junit.Assert.*;

public class PeriodPauseTest {
    private final Period open = new Period("id", "2026-10-01", null);

    @Test public void multipleMissedLocksUseFirstEligibleVersionAndDate() {
        java.util.TreeMap<Long,String> locks = new java.util.TreeMap<>();
        locks.put(5L, "2026-10-12");
        locks.put(1L, "2026-09-24");
        locks.put(3L, "2026-10-01");
        assertEquals(0L, open.reviewedVersion);
        Period paused = open.afterPhoneLocks(locks, false);
        assertEquals("2026-10-01", paused.pausedThrough);
        assertSame(paused, paused.afterPhoneLocks(locks, true));
        assertEquals("2026-10-12", open.reviewed(4).afterPhoneLocks(locks, false).pausedThrough);
        Period reviewed = paused.reviewed(6);
        assertSame(reviewed, reviewed.afterPhoneLocks(locks, false));
        assertEquals(6L, reviewed.reviewedVersion);
    }

    @Test public void offlineStartDuringCurrentLockKeepsOnlyRecordedStart() {
        java.util.TreeMap<Long,String> locks = new java.util.TreeMap<>();
        locks.put(1L, "2026-09-24");
        assertEquals(open.startDate, open.afterPhoneLocks(locks, true).pausedThrough);
        assertSame(open, open.afterPhoneLocks(locks, false));
    }

    @Test public void lockDoesNotEndPeriodOrAdvanceOnRetryOrCancel() {
        Period paused = open.onPhoneAccess("2026-10-03", 1);
        assertNull(paused.endDate);
        assertEquals("2026-10-03", paused.visibleThrough("2026-10-11"));
        assertSame(paused, paused.onPhoneAccess("2026-10-03", 2));
        assertSame(paused, paused.onPhoneAccess("2026-10-15", 3));
    }

    @Test public void missedLockStillRequiresReviewOnce() {
        Period paused = open.onPhoneAccess("2026-10-03", 2);
        assertEquals("2026-10-03", paused.pausedThrough);
        Period resumed = paused.reviewed(2);
        assertEquals(open.id, resumed.id);
        assertSame(resumed, resumed.onPhoneAccess("2026-10-03", 2));
        assertEquals("2026-10-11", resumed.visibleThrough("2026-10-11"));
        assertEquals("2026-10-11", resumed.onPhoneAccess("2026-10-11", 3).pausedThrough);
    }

    @Test public void noPauseForUnrelatedOrFinishedPeriods() {
        assertSame(open, open.onPhoneAccess(null, 0));
        assertSame(open, open.onPhoneAccess("2026-09-30", 2));
        Period ended = new Period(open.id, open.startDate, "2026-10-02").reviewed(2);
        assertSame(ended, ended.onPhoneAccess("2026-10-03", 3));
        assertEquals("2026-10-02", ended.visibleThrough("2026-10-12"));
    }
}
