package com.petalquest.core.sync

import kotlinx.coroutines.CancellationException

/** Registration outages may request a retry, but must not starve authorized local schedules. */
internal suspend fun refreshNotificationsAndReminders(
    reconcileRegistration: suspend () -> Unit,
    refreshReminders: suspend () -> Unit,
    accessDenied: (Exception) -> Boolean,
    recoverNotices: suspend () -> Unit = {},
    recoverAdditionalNotices: suspend () -> Unit = {}
): Boolean {
    var retry=false
    try { reconcileRegistration() }
    catch(e:CancellationException) { throw e }
    catch(e:Exception) { if(accessDenied(e)) throw e;retry=true }
    try { recoverAdditionalNotices() }
    catch(e:CancellationException) { throw e }
    catch(e:Exception) { if(accessDenied(e)) throw e;retry=true }
    // This operation performs its own current-session and membership authorization.
    var reminderFailure:Exception?=null
    try { refreshReminders() }
    catch(e:CancellationException) { throw e }
    catch(e:Exception) { if(accessDenied(e)) throw e;reminderFailure=e }
    try { recoverNotices() }
    catch(e:CancellationException) { throw e }
    catch(e:Exception) { if(accessDenied(e)) throw e;retry=true }
    reminderFailure?.let { throw it }
    return retry
}
