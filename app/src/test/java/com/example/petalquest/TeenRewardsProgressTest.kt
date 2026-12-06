package com.example.petalquest

import org.junit.Assert.*
import org.junit.Test

class TeenRewardsProgressTest {
 private val today="2026-11-11"
 private fun quest(id:String,weight:Double?=5.0,status:String="open",date:String=today)=RemainingQuest(id,date,weight,status)
 @Test fun countsMainTasksOnlyAndDeduplicatesToday() {
  assertEquals(2,remainingMainQuests(listOf(quest("a"),quest("a"),quest("b",status="returned"),quest("optional",4.0),quest("yesterday",date="2026-11-10")),today,emptySet()))
 }
 @Test fun excludesCompletedAndQueuedSubmissions() {
  val tasks=listOf("pending","submitted","pending_review","approved","excused").map { quest(it,status=it) } + quest("queued") + quest("open")
  assertEquals(1,remainingMainQuests(tasks,today,setOf("queued")))
 }
 @Test fun missingOrInvalidWeightsDoNotImplyOptional() {
  assertEquals(3,remainingMainQuests(listOf(quest("missing",null),quest("invalid",Double.NaN),quest("negative",-1.0),quest("optional",0.0)),today,emptySet()))
 }
 @Test fun absentTodayNeverPromisesCompletion() {
  assertNull(remainingMainQuests(emptyList(),today,emptySet()))
  assertNull(remainingMainQuests(listOf(quest("old",date="2026-11-10")),today,emptySet()))
 }
 @Test fun finishedDayHasZeroRemaining() {
  assertEquals(0,remainingMainQuests(listOf(quest("done",status="approved")),today,emptySet()))
 }
}
