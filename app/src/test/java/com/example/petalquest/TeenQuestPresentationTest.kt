package com.example.petalquest

import org.junit.Assert.*
import org.junit.Test

class TeenQuestPresentationTest {
 @Test fun homeOnlyOffersReadyOpenOrReturnedQuests() {
  assertTrue(teenActionable("open",true,false))
  assertTrue(teenActionable("returned",true,false))
  listOf("approved","submitted","pending","pending_review","excused","rejected").forEach { assertFalse(teenActionable(it,true,false)) }
  assertFalse(teenActionable("open",false,false))
  assertFalse(teenActionable("returned",true,true))
 }
 @Test fun correctionOverridesOriginalStatus() {
  assertEquals("returned",teenEffectiveStatus("approved","returned"))
  assertEquals("excused",teenEffectiveStatus("open","excused"))
  assertEquals("approved",teenEffectiveStatus("approved","null"))
 }
 @Test fun protectionAndPendingAreCountedOnceAndCapped() {
  val progress=TodayProgress(approved=40,pendingContribution=30,pendingRawPoints=30,projected=70,virtualProtection=20,localCompletions=0,projectionAvailable=true,finalized=false)
  assertEquals(90,progress.portraitScore)
  assertEquals(60 to 30,teenProgressSegments(progress))
  assertEquals(100,progress.copy(projected=95,portraitScore=100).portraitScore)
  assertEquals(60 to 40,teenProgressSegments(progress.copy(projected=95,portraitScore=100)))
  assertEquals(100 to 0,teenProgressSegments(progress.copy(approved=90,virtualProtection=50,portraitScore=100)))
  assertEquals(90 to 0,teenProgressSegments(progress.copy(finalized=true)))
 }
 @Test fun timestampsUseCostaRicaAndSupportDateOnly() {
  assertEquals("Sunday 8, November 2026 5:35 PM",teenTimestamp("2026-11-08T23:35:00.123Z"))
  assertEquals("Sunday 8, November 2026 5:35 PM",teenTimestamp("2026-11-08T17:35:00-06:00"))
  assertEquals("Sunday 8, November 2026",teenTimestamp("2026-11-08"))
  assertEquals("",teenTimestamp("null"))
  assertEquals("",teenDueSuffix(""))
 }
 @Test fun boilerplateIsHiddenButAuthoredNotesRemain() {
  assertNull(teenAuthoredNote("Parent approved"))
  assertNull(teenAuthoredNote("Parent approved without Teen submission"))
  assertEquals("Please finish the last question",teenAuthoredNote("Please finish the last question"))
 }
}
