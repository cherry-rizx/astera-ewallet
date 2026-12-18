package com.astera.wallet.ui.screens.assistant

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.InsertChart
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.astera.wallet.model.TransactionRecord
import com.astera.wallet.ui.components.AsteraCard
import com.astera.wallet.ui.components.AsteraOutlinedButton
import com.astera.wallet.ui.components.AsteraPrimaryButton
import com.astera.wallet.ui.components.AsteraTextField
import com.astera.wallet.ui.theme.AsteraAmber
import com.astera.wallet.ui.theme.AsteraDivider
import com.astera.wallet.ui.theme.AsteraGreen
import com.astera.wallet.ui.theme.AsteraRed
import com.astera.wallet.ui.theme.AsteraSkyBlue
import com.astera.wallet.ui.theme.AsteraTextSecondary
import com.astera.wallet.util.allowanceUntilPayday
import com.astera.wallet.util.averageMonthlyNet
import com.astera.wallet.util.buildCashflowReport
import com.astera.wallet.util.categoryTotals
import com.astera.wallet.util.compareWithPreviousMonth
import com.astera.wallet.util.currentCashflow
import com.astera.wallet.util.currentMonthKey
import com.astera.wallet.util.estimateSavingsTarget
import com.astera.wallet.util.formatRupiah
import com.astera.wallet.util.formatSignedRupiah
import com.astera.wallet.util.longMonthLabel
import com.astera.wallet.util.parseRupiahInput
import com.astera.wallet.util.sanitizeAmountInput
import com.astera.wallet.util.topRecipients
import com.astera.wallet.util.writeCashflowPdf
import com.astera.wallet.util.writeCashflowXlsx
import com.astera.wallet.util.writeExpensePptx
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/** Fitur asisten (K01): paket Gratis dan fitur Astera Plus. */
@Composable
fun AssistantFeaturesScreen(
  isPlus: Boolean,
  onCashflow: () -> Unit,
  onCategories: () -> Unit,
  onSavings: () -> Unit,
  onExport: () -> Unit,
  onCompare: () -> Unit,
  onPayday: () -> Unit,
  onLimits: () -> Unit,
  onOpenPlus: () -> Unit,
  onBack: () -> Unit,
) {
  // Fitur Plus saat paket Gratis membuka halaman Astera Plus, tanpa memotong token.
  fun plus(action: () -> Unit): () -> Unit = if (isPlus) action else onOpenPlus
  AssistantPage(
    title = "Fitur asisten",
    subtitle = "Pilih bantuan yang kamu butuhkan.",
    onBack = onBack,
    bottomBar = { if (!isPlus) AsteraOutlinedButton(text = "Lihat Astera Plus", onClick = onOpenPlus, borderColor = AsteraAmber) },
  ) {
    SectionTitle("Termasuk paket gratis")
    FeatureRow(Icons.Rounded.InsertChart, "Arus kas bulan ini", "Ringkasan pemasukan dan pengeluaran", onCashflow)
    FeatureRow(Icons.Rounded.PieChart, "Kategori pengeluaran", "Cari pos dengan pengeluaran terbesar", onCategories)
    FeatureRow(Icons.Rounded.TrackChanges, "Target tabungan", "Lihat estimasi waktumu menabung", onSavings)
    SectionTitle("Dengan Astera Plus")
    FeatureRow(Icons.Rounded.Description, "Ekspor laporan", "Excel, PDF, atau PowerPoint siap presentasi", plus(onExport), locked = !isPlus, iconTint = AsteraAmber)
    FeatureRow(Icons.AutoMirrored.Rounded.CompareArrows, "Bandingkan dua bulan", "Lacak perubahan belanja per kategori", plus(onCompare), locked = !isPlus, iconTint = AsteraAmber)
    FeatureRow(Icons.Rounded.Receipt, "Jatah sampai gajian", "Simulasikan jatah belanja per hari", plus(onPayday), locked = !isPlus, iconTint = AsteraAmber)
    FeatureRow(Icons.Rounded.Shield, "Batas pengeluaran", "Atur batas harian atau mingguan", plus(onLimits), locked = !isPlus, iconTint = AsteraAmber)
  }
}

/** Arus kas bulanan (K02). */
@Composable
fun CashflowScreen(
  currentUserId: String,
  transactions: List<TransactionRecord>,
  onOpenSummary: () -> Unit,
  onBack: () -> Unit,
) {
  val cash = remember(transactions) { currentCashflow(currentUserId, transactions) }
  val recipients = remember(transactions) { topRecipients(currentUserId, transactions, cash.monthKey) }
  val net = cash.incoming + cash.topUp - cash.outgoing
  AssistantPage(
    title = "Arus kas bulanan",
    subtitle = longMonthLabel(cash.monthKey),
    onBack = onBack,
    bottomBar = { AsteraOutlinedButton(text = "Lihat ringkasan 6 bulan", onClick = onOpenSummary, borderColor = AsteraSkyBlue) },
  ) {
    AsteraCard {
      ValueRow("Pemasukan", formatRupiah(cash.incoming), AsteraGreen)
      ValueRow("Top up", formatRupiah(cash.topUp), AsteraSkyBlue)
      ValueRow("Pengeluaran", formatRupiah(cash.outgoing), AsteraRed)
      HorizontalDivider(color = AsteraDivider, modifier = Modifier.padding(vertical = 6.dp))
      ValueRow("Selisih", formatSignedRupiah(net), if (net >= 0) AsteraGreen else AsteraRed, bold = true)
    }
    SectionTitle("Tujuan transfer terbesar")
    if (recipients.isEmpty()) {
      Text("Belum ada pengeluaran bulan ini.", color = AsteraTextSecondary, style = MaterialTheme.typography.bodyMedium)
    }
    recipients.forEach { r -> AsteraCard { ValueRow("${r.name} · ${r.count} transaksi", formatRupiah(r.amount)) } }
  }
}

/** Kategori pengeluaran (K03). */
@Composable
fun CategoryScreen(currentUserId: String, transactions: List<TransactionRecord>, onBack: () -> Unit) {
  val monthKey = currentMonthKey()
  val cats = remember(transactions) { categoryTotals(currentUserId, transactions, monthKey) }
  val total = cats.sumOf { it.amount }.coerceAtLeast(1L)
  AssistantPage(title = "Kategori pengeluaran", subtitle = longMonthLabel(monthKey), onBack = onBack) {
    if (cats.isEmpty()) {
      Text("Belum ada pengeluaran bulan ini.", color = AsteraTextSecondary, style = MaterialTheme.typography.bodyMedium)
    }
    cats.forEach { c ->
      AsteraCard {
        ValueRow("${c.category.label} · ${c.count} transaksi", formatRupiah(c.amount))
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
          progress = { c.amount.toFloat() / total },
          color = AsteraSkyBlue,
          trackColor = AsteraDivider,
          modifier = Modifier.fillMaxWidth(),
        )
        Text(
          "${(c.amount * 100 / total)}% dari pengeluaran",
          color = AsteraTextSecondary,
          style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.padding(top = 4.dp),
        )
      }
    }
  }
}

/** Target tabungan (C11): estimasi dari saldo dan rata-rata uang bersih 3 bulan. */
@Composable
fun SavingsTargetScreen(
  currentUserId: String,
  balance: Long,
  transactions: List<TransactionRecord>,
  onAskAssistant: (String) -> Unit,
  onBack: () -> Unit,
) {
  var text by rememberSaveable { mutableStateOf("") }
  var error by remember { mutableStateOf<String?>(null) }
  var target by rememberSaveable { mutableStateOf<Long?>(null) }
  val net = remember(transactions) { averageMonthlyNet(currentUserId, transactions) }
  AssistantPage(
    title = "Target tabungan",
    subtitle = "Perkirakan waktu mencapai target",
    onBack = onBack,
    bottomBar = {
      AsteraPrimaryButton(text = "Hitung estimasi", onClick = {
        val parsed = parseRupiahInput(text)
        if (parsed == null) error = "Masukkan nominal target lebih dari Rp0." else target = parsed
      })
      target?.let { t -> AsteraOutlinedButton(text = "Tanya asisten soal target ini", onClick = {
        onAskAssistant("Bagaimana caranya aku bisa mencapai target tabungan ${formatRupiah(t)} lebih cepat?")
      }, borderColor = AsteraSkyBlue) }
    },
  ) {
    AsteraTextField(
      value = text,
      onValueChange = { text = sanitizeAmountInput(it, 12); error = null },
      label = "Target tabungan (Rp)",
      placeholder = "5000000",
      errorText = error,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    AsteraCard {
      ValueRow("Saldo sekarang", formatRupiah(balance))
      ValueRow("Rata-rata uang bersih per bulan", formatRupiah(net))
    }
    target?.let { t ->
      val est = estimateSavingsTarget(t, balance, net)
      AsteraCard {
        Text("Estimasi", color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
        Text(
          when (val m = est.monthsNeeded) {
            0 -> "Saldomu sudah mencapai target."
            null -> "Belum tercapai dengan pola sekarang: pengeluaranmu masih lebih besar dari pemasukan."
            else -> "Sekitar $m bulan lagi"
          },
          color = Color.White,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
        Text(
          "Dihitung dari saldo dan rata-rata 3 bulan terakhir. Simulasi, bukan saran keuangan.",
          color = AsteraTextSecondary,
          style = MaterialTheme.typography.bodySmall,
        )
      }
    }
  }
}

/** Perbandingan bulanan (K06). */
@Composable
fun CompareMonthsScreen(currentUserId: String, transactions: List<TransactionRecord>, onBack: () -> Unit) {
  val c = remember(transactions) { compareWithPreviousMonth(currentUserId, transactions) }
  val diff = c.outgoingDiff
  AssistantPage(
    title = "Perbandingan bulanan",
    subtitle = "Perubahan pengeluaran dari bulan sebelumnya.",
    onBack = onBack,
  ) {
    AsteraCard {
      Text("Selisih pengeluaran", color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
      Text(
        formatSignedRupiah(diff),
        color = if (diff > 0) AsteraRed else AsteraGreen,
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
      )
      Text(
        "${longMonthLabel(c.current.monthKey)} dibandingkan ${longMonthLabel(c.previous.monthKey)}",
        color = AsteraTextSecondary,
        style = MaterialTheme.typography.bodySmall,
      )
      HorizontalDivider(color = AsteraDivider, modifier = Modifier.padding(vertical = 8.dp))
      ValueRow("Bulan terpilih", formatRupiah(c.current.outgoing))
      ValueRow("Bulan lalu", formatRupiah(c.previous.outgoing))
    }
    SectionTitle("Kategori yang naik paling banyak")
    val rise = c.biggestRise
    if (rise == null) {
      Text("Tidak ada kategori yang naik dibanding bulan lalu.", color = AsteraTextSecondary, style = MaterialTheme.typography.bodyMedium)
    } else {
      AsteraCard {
        ValueRow(rise.category.label, "+" + formatRupiah(c.biggestRiseAmount), AsteraRed, bold = true)
        ValueRow("Total bulan ini", formatRupiah(rise.amount))
      }
    }
  }
}

/** Jatah sampai gajian (K07). */
@Composable
fun PaydayAllowanceScreen(balance: Long, onBack: () -> Unit) {
  var dayText by rememberSaveable { mutableStateOf("25") }
  val day = dayText.toIntOrNull()?.takeIf { it in 1..31 }
  val dateFmt = remember { SimpleDateFormat("d MMMM yyyy", Locale.forLanguageTag("id-ID")) }
  AssistantPage(title = "Jatah sampai gajian", subtitle = "Simulasikan jatah belanja per hari", onBack = onBack) {
    AsteraTextField(
      value = dayText,
      onValueChange = { dayText = it.filter(Char::isDigit).take(2) },
      label = "Tanggal gajian",
      placeholder = "25",
      errorText = if (day == null && dayText.isNotEmpty()) "Isi tanggal 1 sampai 31." else null,
      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
    if (day != null) {
      val a = allowanceUntilPayday(balance, day)
      AsteraCard {
        Text("Jatah per hari", color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
        Text(formatRupiah(a.perDay), color = AsteraAmber, style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold))
        HorizontalDivider(color = AsteraDivider, modifier = Modifier.padding(vertical = 8.dp))
        ValueRow("Saldo dompet", formatRupiah(balance))
        ValueRow("Gajian berikutnya", dateFmt.format(a.nextPayday))
        ValueRow("Sisa hari (termasuk hari ini)", "${a.daysLeft} hari")
      }
    }
  }
}

/** Kuota chat (K08). */
@Composable
fun ChatQuotaScreen(isPlus: Boolean, remaining: Long, limit: Long, onOpenPlus: () -> Unit, onBackToChat: () -> Unit) {
  AssistantPage(
    title = "Kuota chat",
    subtitle = if (isPlus) "Astera Plus: chat tanpa batas." else "Jatah pesan untuk paket Gratis.",
    onBack = onBackToChat,
    bottomBar = {
      if (!isPlus) AsteraPrimaryButton(text = "Lihat manfaat Plus", onClick = onOpenPlus)
      AsteraOutlinedButton(text = "Kembali ke chat", onClick = onBackToChat, borderColor = AsteraSkyBlue)
    },
  ) {
    AsteraCard {
      Text("Token tersisa", color = AsteraTextSecondary, style = MaterialTheme.typography.bodyMedium)
      Text(
        if (isPlus) "Tanpa batas" else "$remaining / $limit",
        color = Color.White,
        style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold),
      )
      HorizontalDivider(color = AsteraDivider, modifier = Modifier.padding(vertical = 10.dp))
      ValueRow("Isi ulang berikutnya", "Tanggal 1, 00.00 WIB")
    }
    SectionTitle("Cara token dipakai")
    Column {
      QuotaRule("Satu jawaban memakai satu token", "Untuk ringkasan bulanan, kategori belanja, atau estimasi tabungan.")
      QuotaRule("Permintaan yang belum terjawab", "Pertanyaan yang perlu diperjelas dan fitur terkunci tidak memotong token.")
      QuotaRule("Isi ulang otomatis", "Kuota Gratis kembali menjadi $limit pada awal bulan, pukul 00.00 WIB.")
    }
  }
}

@Composable
private fun QuotaRule(title: String, body: String) {
  Column(Modifier.padding(vertical = 8.dp)) {
    Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall)
    Text(body, color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
  }
}

/** Ekspor laporan (K05): Excel atau PDF, dibagikan lewat share sheet Android. */
@Composable
fun ExportReportScreen(
  currentUserId: String,
  transactions: List<TransactionRecord>,
  userName: String,
  onError: (String) -> Unit,
  onBack: () -> Unit,
) {
  val context = LocalContext.current
  val monthKey = currentMonthKey()
  val report = remember(transactions) { buildCashflowReport(currentUserId, transactions, monthKey) }
  val comparison = remember(transactions) { compareWithPreviousMonth(currentUserId, transactions) }
  AssistantPage(
    title = "Ekspor laporan",
    subtitle = "Unduh laporan arus kas Dompet Astera.",
    onBack = onBack,
    bottomBar = { AsteraOutlinedButton(text = "Kembali ke ringkasan", onClick = onBack, borderColor = AsteraSkyBlue) },
  ) {
    AsteraCard {
      Text("Laporan arus kas", color = Color.White, style = MaterialTheme.typography.titleSmall)
      ValueRow("Periode", longMonthLabel(monthKey))
      ValueRow("Jumlah transaksi", "${report.rows.size} baris")
      ValueRow("Data", "Simulasi")
    }
    SectionTitle("Pilih format")
    FeatureRow(Icons.Rounded.TableChart, "Unduh Excel (.xlsx)", "Ringkasan, transaksi, dan kategori", onClick = {
      shareReport(context, "laporan-astera-$monthKey.xlsx", XLSX_MIME, onError) { writeCashflowXlsx(it, report) }
    })
    FeatureRow(Icons.Rounded.Description, "Unduh PDF (.pdf)", "Dokumen rapi untuk dibaca atau dicetak", onClick = {
      shareReport(context, "laporan-astera-$monthKey.pdf", "application/pdf", onError) { writeCashflowPdf(it, report) }
    })
    FeatureRow(Icons.Rounded.Slideshow, "Unduh PowerPoint (.pptx)", "Slide ringkasan, kategori, dan perbandingan siap presentasi", onClick = {
      shareReport(context, "laporan-pengeluaran-astera-$monthKey.pptx", PPTX_MIME, onError) {
        writeExpensePptx(it, report, comparison, userName)
      }
    })
    Text(
      "Semua format memakai transaksi dan periode yang sama dengan ringkasan di aplikasi.",
      color = AsteraTextSecondary,
      style = MaterialTheme.typography.bodySmall,
    )
  }
}

private const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
private const val PPTX_MIME = "application/vnd.openxmlformats-officedocument.presentationml.presentation"

private fun shareReport(
  context: Context,
  fileName: String,
  mime: String,
  onError: (String) -> Unit,
  write: (java.io.OutputStream) -> Unit,
) {
  runCatching {
      val dir = File(context.cacheDir, "reports").apply { mkdirs() }
      val file = File(dir, fileName)
      file.outputStream().use(write)
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
      val send =
        Intent(Intent.ACTION_SEND)
          .setType(mime)
          .putExtra(Intent.EXTRA_STREAM, uri)
          .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      context.startActivity(Intent.createChooser(send, "Simpan atau bagikan laporan"))
    }
    .onFailure { onError("Laporan gagal dibuat. Coba lagi.") }
}
