package com.petalquest.core.ui

import org.junit.Test
import org.junit.Assert.assertEquals

class CycleHistoryTest {
 @Test fun titlesUseActualWeekdayAndStartDate() {
  assertEquals("Lunes 17 de Agosto, 2026",cycleTitle("2026-08-17"))
  assertEquals("Sábado 15 de Agosto, 2026",cycleTitle("2026-08-15"))
  assertEquals("Miércoles 1 de Enero, 2025",cycleTitle("2025-01-01"))
 }
}
