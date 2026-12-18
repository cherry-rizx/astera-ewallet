package com.astera.wallet.util

import com.astera.wallet.model.DestinationType
import com.astera.wallet.model.TransactionRecord
import com.astera.wallet.model.isExternalTransfer
import com.astera.wallet.model.isOutgoingFor
import com.astera.wallet.model.isSubscription
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import kotlin.math.ceil

/**
 * Angka untuk Asisten Astera. Semua dihitung di aplikasi dari transaksi Firestore; model AI hanya
 * merangkai kalimat dari angka ini, supaya jawabannya tidak mengarang.
 */

/** Kategori pengeluaran, diturunkan dari jenis transaksi (transaksi tidak punya field kategori). */
enum class SpendingCategory(val label: String) {
  ASTERA("Transfer sesama ASTERA"),
  BANK("Transfer ke bank"),
  EWALLET("Transfer ke e-wallet"),
  PLUS("Astera Plus"),
}

data class CategoryTotal(val category: SpendingCategory, val amount: Long, val count: Int)

fun TransactionRecord.spendingCategory(): SpendingCategory =
  when {
    isSubscription() -> SpendingCategory.PLUS
    isExternalTransfer() ->
      if (DestinationType.from(destinationType) == DestinationType.EWALLET) SpendingCategory.EWALLET
      else SpendingCategory.BANK
    else -> SpendingCategory.ASTERA
  }

private fun TransactionRecord.monthKey(): String? = createdAt?.toDate()?.let { currentMonthKey(it) }

/** Pengeluaran per kategori pada [monthKey], terbesar dulu. */
fun categoryTotals(
  currentUserId: String,
  transactions: List<TransactionRecord>,
  monthKey: String,
): List<CategoryTotal> =
  transactions
    .filter { it.isOutgoingFor(currentUserId) && it.monthKey() == monthKey }
    .groupBy { it.spendingCategory() }
    .map { (category, txs) -> CategoryTotal(category, txs.sumOf { it.amount }, txs.size) }
    .sortedByDescending { it.amount }

/** Ringkasan arus kas bulan berjalan. */
fun currentCashflow(currentUserId: String, transactions: List<TransactionRecord>, now: Date = Date()): MonthlySpending =
  buildMonthlySpending(currentUserId, transactions, months = 1, now = now).last()

data class MonthComparison(
  val current: MonthlySpending,
  val previous: MonthlySpending,
  /** Kategori yang naik paling banyak dibanding bulan lalu, jika ada yang naik. */
  val biggestRise: CategoryTotal?,
  val biggestRiseAmount: Long,
) {
  val outgoingDiff: Long get() = current.outgoing - previous.outgoing
}

/** Perbandingan pengeluaran bulan berjalan dengan bulan sebelumnya (K06). */
fun compareWithPreviousMonth(
  currentUserId: String,
  transactions: List<TransactionRecord>,
  now: Date = Date(),
): MonthComparison {
  val (previous, current) = buildMonthlySpending(currentUserId, transactions, months = 2, now = now)
  val currentCats = categoryTotals(currentUserId, transactions, current.monthKey).associateBy { it.category }
  val previousCats = categoryTotals(currentUserId, transactions, previous.monthKey).associateBy { it.category }
  val rise =
    currentCats.values
      .map { it to (it.amount - (previousCats[it.category]?.amount ?: 0L)) }
      .filter { it.second > 0L }
      .maxByOrNull { it.second }
  return MonthComparison(current, previous, rise?.first, rise?.second ?: 0L)
}

/** Rata-rata uang bersih per bulan (masuk + top up - keluar) selama [months] bulan terakhir. */
fun averageMonthlyNet(
  currentUserId: String,
  transactions: List<TransactionRecord>,
  months: Int = 3,
  now: Date = Date(),
): Long {
  val data = buildMonthlySpending(currentUserId, transactions, months, now)
  return data.sumOf { it.incoming + it.topUp - it.outgoing } / months
}

data class SavingsEstimate(
  val target: Long,
  val balance: Long,
  val monthlyNet: Long,
  /** Bulan yang dibutuhkan, 0 jika saldo sudah cukup, null jika tidak akan tercapai dengan pola sekarang. */
  val monthsNeeded: Int?,
)

/** Estimasi waktu mencapai target tabungan (C11), dari saldo sekarang dan rata-rata uang bersih bulanan. */
fun estimateSavingsTarget(target: Long, balance: Long, monthlyNet: Long): SavingsEstimate {
  val months =
    when {
      balance >= target -> 0
      monthlyNet <= 0L -> null
      else -> ceil((target - balance).toDouble() / monthlyNet).toInt()
    }
  return SavingsEstimate(target, balance, monthlyNet, months)
}

data class PaydayAllowance(val daysLeft: Int, val perDay: Long, val nextPayday: Date)

/**
 * Jatah belanja per hari sampai gajian berikutnya (K07). Hari ini ikut dihitung; jika hari ini
 * tanggal gajian, yang dipakai gajian bulan depan.
 */
fun allowanceUntilPayday(balance: Long, paydayDayOfMonth: Int, now: Date = Date()): PaydayAllowance {
  val tz = TimeZone.getTimeZone("Asia/Jakarta")
  val today = Calendar.getInstance(tz).apply {
    time = now
    set(Calendar.HOUR_OF_DAY, 0)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
  }
  val payday = today.clone() as Calendar
  fun clampDay(cal: Calendar) {
    cal.set(Calendar.DAY_OF_MONTH, paydayDayOfMonth.coerceIn(1, cal.getActualMaximum(Calendar.DAY_OF_MONTH)))
  }
  clampDay(payday)
  if (!payday.after(today)) {
    payday.set(Calendar.DAY_OF_MONTH, 1)
    payday.add(Calendar.MONTH, 1)
    clampDay(payday)
  }
  val days = ((payday.timeInMillis - today.timeInMillis) / 86_400_000L).toInt().coerceAtLeast(1)
  return PaydayAllowance(days, balance.coerceAtLeast(0L) / days, payday.time)
}

/** Konteks angka untuk model AI. Ringkas, bahasa Indonesia, semua nominal sudah dihitung. */
fun buildAssistantContext(
  userName: String,
  balance: Long,
  currentUserId: String,
  transactions: List<TransactionRecord>,
  limitStatus: List<LimitCheck>,
  isPlus: Boolean,
  now: Date = Date(),
  /** Nominal target tabungan yang disebut pengguna di pesan terakhir; estimasinya dihitung di sini. */
  savingsTargets: List<Long> = emptyList(),
): String {
  val cash = currentCashflow(currentUserId, transactions, now)
  val cats = categoryTotals(currentUserId, transactions, cash.monthKey)
  val compare = compareWithPreviousMonth(currentUserId, transactions, now)
  val net = averageMonthlyNet(currentUserId, transactions, now = now)
  return buildString {
    appendLine("Nama pengguna: $userName")
    appendLine("Paket: ${if (isPlus) "Astera Plus" else "Gratis"}")
    appendLine("Saldo dompet: ${formatRupiah(balance)}")
    appendLine("Bulan ${longMonthLabel(cash.monthKey)}: pemasukan ${formatRupiah(cash.incoming)}, " +
      "top up ${formatRupiah(cash.topUp)}, pengeluaran ${formatRupiah(cash.outgoing)}")
    if (cats.isEmpty()) {
      appendLine("Kategori pengeluaran bulan ini: belum ada pengeluaran")
    } else {
      appendLine("Kategori pengeluaran bulan ini: " +
        cats.joinToString("; ") { "${it.category.label} ${formatRupiah(it.amount)} (${it.count} transaksi)" })
    }
    appendLine("Pengeluaran bulan lalu (${longMonthLabel(compare.previous.monthKey)}): " +
      formatRupiah(compare.previous.outgoing))
    appendLine("Rata-rata uang bersih per bulan (3 bulan): ${formatRupiah(net)}")
    savingsTargets.take(3).forEach { target ->
      val est = estimateSavingsTarget(target, balance, net)
      val shortfall = (target - balance).coerceAtLeast(0L)
      appendLine(
        "Estimasi target tabungan ${formatRupiah(target)}: " +
          when (val m = est.monthsNeeded) {
            0 -> "saldo sekarang sudah mencukupi"
            null -> "belum tercapai dengan pola sekarang karena uang bersih per bulan tidak positif (kurang ${formatRupiah(shortfall)})"
            else -> "sekitar $m bulan lagi (kurang ${formatRupiah(shortfall)} dari saldo sekarang)"
          }
      )
    }
    if (limitStatus.isEmpty()) {
      appendLine("Batas belanja: belum ada")
    } else {
      limitStatus.forEach {
        appendLine("Batas ${it.period.label}: ${formatRupiah(it.limit)}, terpakai ${formatRupiah(it.spent)} " +
          "${it.period.current}, sisa ${formatRupiah(it.remaining)}")
      }
    }
  }.trim()
}
