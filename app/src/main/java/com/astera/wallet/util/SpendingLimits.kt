package com.astera.wallet.util

import com.astera.wallet.model.SpendingLimitSettings
import com.astera.wallet.model.TransactionRecord
import com.astera.wallet.model.isOutgoingFor
import java.util.Calendar
import java.util.Date
import java.util.TimeZone

/** Periode batas belanja yang bisa diatur lewat Asisten Astera. */
enum class LimitPeriod(val value: String, val label: String, val current: String) {
  DAILY("daily", "harian", "hari ini"),
  WEEKLY("weekly", "mingguan", "minggu ini");

  companion object {
    fun from(value: String?): LimitPeriod? = entries.firstOrNull { it.value == value }
  }
}

/** Hasil pengecekan satu transaksi terhadap batas belanja. */
data class LimitCheck(
  val period: LimitPeriod,
  val limit: Long,
  /** Sudah dibelanjakan pada periode ini, sebelum transaksi baru. */
  val spent: Long,
  val amount: Long,
) {
  val total: Long get() = spent + amount
  val isOver: Boolean get() = total > limit
  val overBy: Long get() = (total - limit).coerceAtLeast(0L)
  val remaining: Long get() = (limit - spent).coerceAtLeast(0L)
}

private val jakarta: TimeZone = TimeZone.getTimeZone("Asia/Jakarta")

/** Awal periode (00.00 WIB hari ini, atau Senin 00.00 WIB minggu ini). */
fun periodStart(period: LimitPeriod, now: Date = Date()): Date {
  val cal = Calendar.getInstance(jakarta).apply {
    time = now
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
  }
  if (period == LimitPeriod.WEEKLY) {
    // Minggu berjalan Senin sampai Minggu.
    val daysSinceMonday = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
    cal.add(Calendar.DAY_OF_MONTH, -daysSinceMonday)
  }
  return cal.time
}

/** Total pengeluaran (tanpa top up) pada periode berjalan. */
fun spentInPeriod(
  currentUserId: String,
  transactions: List<TransactionRecord>,
  period: LimitPeriod,
  now: Date = Date(),
): Long {
  val start = periodStart(period, now)
  return transactions
    .filter { it.isOutgoingFor(currentUserId) }
    .filter { tx -> tx.createdAt?.toDate()?.let { !it.before(start) } == true }
    .sumOf { it.amount }
}

fun SpendingLimitSettings.limitFor(period: LimitPeriod): Long? =
  when (period) {
    LimitPeriod.DAILY -> daily
    LimitPeriod.WEEKLY -> weekly
  }?.takeIf { it > 0L }

/** Status tiap batas yang aktif, tanpa transaksi baru (untuk layar Kelola batas dan chat). */
fun currentLimitStatus(
  currentUserId: String,
  transactions: List<TransactionRecord>,
  limits: SpendingLimitSettings?,
  now: Date = Date(),
): List<LimitCheck> =
  LimitPeriod.entries.mapNotNull { period ->
    val limit = limits?.limitFor(period) ?: return@mapNotNull null
    LimitCheck(period, limit, spentInPeriod(currentUserId, transactions, period, now), 0L)
  }

/**
 * Batas yang terlewati jika transaksi [amount] dilanjutkan, atau null jika aman.
 * Batas harian diperiksa lebih dulu karena paling ketat.
 */
fun checkSpendingLimits(
  currentUserId: String,
  transactions: List<TransactionRecord>,
  limits: SpendingLimitSettings?,
  amount: Long,
  now: Date = Date(),
): LimitCheck? =
  LimitPeriod.entries.firstNotNullOfOrNull { period ->
    val limit = limits?.limitFor(period) ?: return@firstNotNullOfOrNull null
    LimitCheck(period, limit, spentInPeriod(currentUserId, transactions, period, now), amount).takeIf { it.isOver }
  }
