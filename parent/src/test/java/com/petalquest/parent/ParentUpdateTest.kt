package com.petalquest.parent

import org.junit.Test
import org.junit.Assert.*

class ParentUpdateTest {
 @Test fun localizedTime() {
  val line=DeductionLine("Test",5,false,java.time.Instant.parse("2026-12-25T23:42:00Z"))
  assertEquals("5:42 PM",line.time)
  assertEquals("12:00 AM",line.copy(at=java.time.Instant.parse("2026-12-26T06:00:00Z")).time)
 }
 @Test fun repeatedAndReversedDeductions() {
  val day="2026-12-25"
  fun entry(id:Int,hour:Int,date:String=day)=org.json.JSONObject().put("id",id.toString()).put("local_date",date)
   .put("deduction_key","dirty-lunchbag").put("points",5).put("created_at","2026-12-25T${hour}:42:00Z")
  val data=org.json.JSONObject().put("deductions",org.json.JSONArray().put(entry(1,21)).put(entry(2,23)).put(entry(3,22,"2026-12-24")))
   .put("deduction_reversals",org.json.JSONArray().put(org.json.JSONObject().put("entry_id","1")))
  val rows=deductionLines(data,day)
  assertEquals(2,rows.size)
  assertEquals("Dirty lunchbag",rows.first().name)
  assertEquals("5:42 PM",rows.first().time)
  assertTrue(rows.last().reversed)
  assertEquals(5,rows.filterNot { it.reversed }.sumOf { it.points })
  assertTrue(deductionLines(data,"2026-12-23").isEmpty())
 }
 @Test fun remainingDays() {
  assertTrue(earlyUnlockMessage(1).startsWith("1 more day of good attitude is"))
  for(n in 2..7) assertTrue(earlyUnlockMessage(n).startsWith("$n more days of good attitude are"))
 }
}
