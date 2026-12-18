package com.astera.wallet.util

import com.astera.wallet.model.SpendingLimitSettings
import com.astera.wallet.model.TransactionRecord
import com.google.firebase.Timestamp
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpendingLimitsTest {
  private val me = "me"

  private fun jakarta(year: Int, month: Int, day: Int, hour: Int = 10): Date =
    Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply {
      clear()
      set(year, month - 1, day, hour, 0)
    }.time

  private fun tx(type: String, sender: String, receiver: String, amount: Long, date: Date) =
    TransactionRecord(
      id = "$type-$amount-${date.time}", senderId = sender, receiverId = receiver, senderName = "S",
      receiverName = "R", type = type, amount = amount, createdAt = Timestamp(date),
    )

  // Kamis 3 Desember 2026.
  private val now = jakarta(2026, 12, 3, 15)

  private val txs = listOf(
    tx("transfer", me, "budi", 20_000, jakarta(2026, 12, 3, 8)),        // hari ini
    tx("external_transfer", me, "external", 15_000, jakarta(2026, 12, 3, 9)), // hari ini
    tx("topup", me, me, 500_000, jakarta(2026, 12, 3, 9)),             // top up: tidak dihitung
    tx("transfer", "budi", me, 70_000, jakarta(2026, 12, 3, 11)),       // masuk: tidak dihitung
    tx("transfer", me, "sari", 40_000, jakarta(2026, 11, 30, 12)),      // Senin minggu ini
    tx("transfer", me, "sari", 99_000, jakarta(2026, 11, 29, 23)),      // Minggu lalu
  )

  @Test
  fun weekStartsOnMondayInJakarta() {
    assertEquals(jakarta(2026, 11, 30, 0), periodStart(LimitPeriod.WEEKLY, now))
    assertEquals(jakarta(2026, 12, 3, 0), periodStart(LimitPeriod.DAILY, now))
  }

  @Test
  fun spentInPeriod_countsOnlyOutgoingWithoutTopUp() {
    assertEquals(35_000L, spentInPeriod(me, txs, LimitPeriod.DAILY, now))
    assertEquals(75_000L, spentInPeriod(me, txs, LimitPeriod.WEEKLY, now))
  }

  @Test
  fun checkSpendingLimits_pausesWhenTotalExceedsDailyLimit() {
    val limits = SpendingLimitSettings(daily = 50_000L)
    val breach = checkSpendingLimits(me, txs, limits, 30_000L, now)!!
    assertEquals(LimitPeriod.DAILY, breach.period)
    assertEquals(35_000L, breach.spent)
    assertEquals(65_000L, breach.total)
    assertEquals(15_000L, breach.overBy)
    assertNull(checkSpendingLimits(me, txs, limits, 15_000L, now))
  }

  @Test
  fun checkSpendingLimits_usesWeeklyWhenDailyIsFine() {
    val limits = SpendingLimitSettings(daily = 1_000_000L, weekly = 100_000L)
    val breach = checkSpendingLimits(me, txs, limits, 30_000L, now)!!
    assertEquals(LimitPeriod.WEEKLY, breach.period)
    assertEquals(5_000L, breach.overBy)
  }

  @Test
  fun noLimits_neverPauses() {
    assertNull(checkSpendingLimits(me, txs, null, 10_000_000L, now))
    assertNull(checkSpendingLimits(me, txs, SpendingLimitSettings(daily = 0L), 10_000_000L, now))
    assertTrue(currentLimitStatus(me, txs, null, now).isEmpty())
  }
}
