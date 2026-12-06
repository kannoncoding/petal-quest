package com.petalquest.core.network

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FamilyRpcPolicyTest {
    @Test fun cyclePublicationAndReadReachTheTransportGate() = runBlocking {
        val sent = mutableListOf<String>()
        for (name in listOf("publish_teen_cycle_estimate", "get_parent_cycle_estimate", "get_parent_cycle_prediction_history")) {
            val response = permittedFamilyRpc(name) { sent += name; "accepted" }
            assertEquals("accepted", response)
        }
        assertEquals(3, sent.size)
    }

    @Test fun arbitraryAndPathInjectedNamesNeverReachTransport() = runBlocking {
        var sent = false
        for (name in listOf("delete_all_health", "../get_parent_cycle_estimate", "get_parent_cycle_estimate/extra", "publish_teen_cycle_estimate?admin=true")) {
            try {
                permittedFamilyRpc(name) { sent = true }
                fail("Unlisted request accepted")
            } catch (_: IllegalArgumentException) { }
        }
        assertFalse(sent)
    }
}
