package com.petalquest.parent

import org.junit.Assert.assertEquals
import org.junit.Test

class ParentSelectedDateTest {
 @Test fun selectedDayUsesEnglishWeekdayAndOrdinal() {
  assertEquals("November, Tuesday 10th 2026",parentSelectedDateLabel("2026-11-10"))
 }
 @Test fun ordinalExceptionsAndMonthEdges() {
  listOf(1 to "1st",2 to "2nd",3 to "3rd",11 to "11th",12 to "12th",13 to "13th",21 to "21st",22 to "22nd",23 to "23rd",31 to "31st").forEach { (day,label) ->
   val date=java.time.LocalDate.of(2026,1,day)
   assertEquals("January, "+date.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL,java.util.Locale.ENGLISH)+" $label 2026",parentSelectedDateLabel(date.toString()))
  }
 }
}
