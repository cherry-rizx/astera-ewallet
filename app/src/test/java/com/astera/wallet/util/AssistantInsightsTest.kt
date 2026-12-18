package com.astera.wallet.util

import com.astera.wallet.model.TransactionRecord
import com.google.firebase.Timestamp
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantInsightsTest {
  private val me = "me"

  private fun jakarta(year: Int, month: Int, day: Int): Date =
    Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply {
      clear()
      set(year, month - 1, day, 10, 0)
    }.time

  private fun tx(type: String, receiver: String, amount: Long, date: Date, destinationType: String = "") =
    TransactionRecord(
      id = "$type-$receiver-$amount-${date.time}", senderId = if (receiver == me) "budi" else me, receiverId = receiver,
      senderName = "S", receiverName = "R", type = type, amount = amount, destinationType = destinationType,
      createdAt = Timestamp(date),
    )

  private val now = jakarta(2026, 12, 15)
  private val txs = listOf(
    tx("transfer", "sari", 100_000, jakarta(2026, 12, 2)),
    tx("external_transfer", "external", 300_000, jakarta(2026, 12, 3), "ewallet"),
    tx("external_transfer", "external", 50_000, jakarta(2026, 12, 4), "bank"),
    tx("subscription", "astera_plus", 19_000, jakarta(2026, 12, 5)),
    tx("transfer", me, 1_000_000, jakarta(2026, 12, 6)),
    tx("external_transfer", "external", 100_000, jakarta(2026, 11, 3), "ewallet"),
  )

  @Test
  fun categoryTotals_derivedFromTransactionType() {
    val cats = categoryTotals(me, txs, "2026-12")
    assertEquals(
      listOf(SpendingCategory.EWALLET, SpendingCategory.ASTERA, SpendingCategory.BANK, SpendingCategory.PLUS),
      cats.map { it.category },
    )
    assertEquals(300_000L, cats.first().amount)
  }

  @Test
  fun compareWithPreviousMonth_findsBiggestRise() {
    val c = compareWithPreviousMonth(me, txs, now)
    assertEquals(469_000L, c.current.outgoing)
    assertEquals(100_000L, c.previous.outgoing)
    assertEquals(SpendingCategory.EWALLET, c.biggestRise?.category)
    assertEquals(200_000L, c.biggestRiseAmount)
  }

  @Test
  fun estimateSavingsTarget_handlesReachedAndImpossible() {
    assertEquals(0, estimateSavingsTarget(1_000L, 5_000L, 0L).monthsNeeded)
    assertNull(estimateSavingsTarget(10_000_000L, 0L, -5L).monthsNeeded)
    assertEquals(3, estimateSavingsTarget(1_000_000L, 100_000L, 300_000L).monthsNeeded)
  }

  @Test
  fun allowanceUntilPayday_countsTodayAndRollsToNextMonth() {
    val a = allowanceUntilPayday(1_000_000L, 25, now)
    assertEquals(10, a.daysLeft)
    assertEquals(100_000L, a.perDay)
    // Hari gajian itu sendiri: pakai gajian bulan depan (15 Des -> 15 Jan = 31 hari).
    assertEquals(31, allowanceUntilPayday(310_000L, 15, now).daysLeft)
    // Tanggal 31 di bulan pendek dipotong ke hari terakhir bulan itu.
    assertEquals(jakarta(2027, 2, 28).let { currentDayKey(it) },
      currentDayKey(allowanceUntilPayday(0L, 31, jakarta(2027, 2, 1)).nextPayday))
  }

  @Test
  fun buildAssistantContext_containsComputedNumbers() {
    val ctx = buildAssistantContext("Jaji", 2_500_000L, me, txs, emptyList(), isPlus = false, now = now)
    assertTrue(ctx.contains("Saldo dompet: Rp 2.500.000"))
    assertTrue(ctx.contains("pengeluaran Rp 469.000"))
    assertTrue(ctx.contains("Batas belanja: belum ada"))
  }

  @Test
  fun buildAssistantContext_includesAppComputedSavingsEstimate() {
    // Saldo 2.450.000, target 3.000.000, uang bersih 120.000/bulan -> kurang 550.000 -> 5 bulan.
    val ctx = buildAssistantContext("Jaji", 2_450_000L, me, emptyList(), emptyList(), isPlus = false, now = now,
      savingsTargets = listOf(3_000_000L, 1_000_000L))
    assertTrue(ctx, ctx.contains("Estimasi target tabungan Rp 3.000.000"))
    assertTrue(ctx, ctx.contains("Estimasi target tabungan Rp 1.000.000: saldo sekarang sudah mencukupi"))
  }
}
