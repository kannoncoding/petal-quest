package com.petalquest.core.ui

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PhoneAccessTest {
    private fun payload(days: Int) = JSONObject().put("locked",true).put("version",3).put("days_remaining",days)
    @Test fun missingOrInvalidCannotChange() {
        assertNull(phoneState(null))
        assertNull(phoneState(JSONObject()))
        assertNull(phoneState(payload(-1)))
        assertNull(phoneState(payload(8)))
        assertNull(phoneState(payload(0).put("version",-1)))
        assertNull(phoneState(payload(0).put("locked","false")))
        assertNull(phoneState(payload(0).apply { remove("days_remaining") }))
    }
    @Test fun sevenDaysRequireManualConfirmation() {
        for (i in 1..7) assertFalse(phoneState(payload(i))!!.canChange)
        val ready = phoneState(payload(0))!!
        assertTrue(ready.locked)
        assertTrue(ready.canChange)
    }
    @Test fun initialManualLock() {
        val fresh = phoneState(payload(0).put("version",0).put("locked",false))!!
        assertTrue(fresh.canChange)
        assertFalse(fresh.locked)
    }
}
