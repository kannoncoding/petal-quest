package com.petalquest.parent

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ParentCheckinGateTest {
 private val date=LocalDate.of(2026,10,25)
 private val end=date.plusDays(1).atStartOfDay(ZoneId.of("America/Costa_Rica")).toEpochSecond()
 private fun data()=mutableMapOf("kind" to "parent_checkin","checkin_text" to ParentCheckinGate.TEXT,"local_date" to date.toString(),"expires_at_epoch" to end.toString(),
  "recipient_user_id" to id(1),"event_id" to id(2),"family_id" to id(3),"teen_id" to id(4),"installation_id" to id(5),"binding_id" to id(6))
 private fun id(n:Int)="00000000-0000-0000-0000-"+n.toString().padStart(12,'0')
 @Test fun validTodayAndMatchingParent() { val envelope=ParentCheckinGate.parse(data(),end-1)!!;assertTrue(envelope.matchesParent(id(1),id(3),"parent",true)) }
 @Test fun rejectLegacyMissingBindingMetadata() { for(key in listOf("family_id","teen_id","installation_id","binding_id")) assertNull(ParentCheckinGate.parse(data().apply { remove(key) },end-1)) }
 @Test fun rejectExpiredAndBackdatedDates() { assertNull(ParentCheckinGate.parse(data(),end));assertNull(ParentCheckinGate.parse(data().apply { put("local_date",date.minusDays(1).toString()) },end-1)) }
 @Test fun rejectExtendedTtlAndNonAllowlistedText() { assertNull(ParentCheckinGate.parse(data().apply { put("expires_at_epoch",(end+1).toString()) },end-1));assertNull(ParentCheckinGate.parse(data().apply { put("checkin_text","Other private text") },end-1)) }
 @Test fun rejectAccountFamilyRoleAndRevocationChanges() { val envelope=ParentCheckinGate.parse(data(),end-1)!!;assertFalse(envelope.matchesParent(id(8),id(3),"parent",true));assertFalse(envelope.matchesParent(id(1),id(8),"parent",true));assertFalse(envelope.matchesParent(id(1),id(3),"teen",true));assertFalse(envelope.matchesParent(id(1),id(3),"parent",false)) }
}
