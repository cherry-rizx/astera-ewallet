package com.astera.wallet.util

import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.astera.wallet.model.TransactionRecord
import com.astera.wallet.model.isExternalTransfer
import com.astera.wallet.model.isIncomingFor
import com.astera.wallet.model.isOutgoingFor
import com.astera.wallet.model.isSubscription
import com.astera.wallet.model.isTopUp
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Satu baris laporan arus kas (K05). */
data class ReportRow(
  val date: String,
  val description: String,
  val category: String,
  val incoming: Long,
  val outgoing: Long,
)

data class CashflowReport(
  val monthKey: String,
  val summary: MonthlySpending,
  val categories: List<CategoryTotal>,
  val rows: List<ReportRow>,
)

fun TransactionRecord.reportDescription(currentUserId: String): String =
  when {
    isTopUp() -> "Top Up Simulasi"
    isSubscription() -> "Astera Plus (30 hari)"
    isExternalTransfer() -> "Transfer ke $destinationProvider • $receiverName"
    isIncomingFor(currentUserId) -> "Transfer dari $senderName"
    else -> "Transfer ke $receiverName"
  }

/** Laporan arus kas satu bulan, memakai perhitungan yang sama dengan layar ringkasan. */
fun buildCashflowReport(
  currentUserId: String,
  transactions: List<TransactionRecord>,
  monthKey: String,
): CashflowReport {
  val dateFmt = SimpleDateFormat("dd/MM/yyyy HH.mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Jakarta") }
  val monthTxs =
    transactions
      .filter { tx -> tx.createdAt?.toDate()?.let { currentMonthKey(it) } == monthKey }
      .sortedBy { it.createdAt }
  val rows =
    monthTxs.mapNotNull { tx ->
      val incoming = tx.isIncomingFor(currentUserId)
      val outgoing = tx.isOutgoingFor(currentUserId)
      if (!incoming && !outgoing) return@mapNotNull null
      ReportRow(
        date = tx.createdAt?.toDate()?.let(dateFmt::format).orEmpty(),
        description = tx.reportDescription(currentUserId),
        category = if (incoming) (if (tx.isTopUp()) "Top up" else "Pemasukan") else tx.spendingCategory().label,
        incoming = if (incoming) tx.amount else 0L,
        outgoing = if (outgoing) tx.amount else 0L,
      )
    }
  val summary =
    MonthlySpending(
      monthKey = monthKey,
      outgoing = monthTxs.filter { it.isOutgoingFor(currentUserId) }.sumOf { it.amount },
      incoming = monthTxs.filter { it.isIncomingFor(currentUserId) && !it.isTopUp() }.sumOf { it.amount },
      topUp = monthTxs.filter { it.isTopUp() && it.senderId == currentUserId }.sumOf { it.amount },
    )
  return CashflowReport(monthKey, summary, categoryTotals(currentUserId, transactions, monthKey), rows)
}

// ---------- Excel (.xlsx) ----------

private fun xmlEscape(text: String): String =
  text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun columnName(index: Int): String {
  var n = index + 1
  val sb = StringBuilder()
  while (n > 0) {
    val rem = (n - 1) % 26
    sb.insert(0, ('A' + rem))
    n = (n - 1) / 26
  }
  return sb.toString()
}

private fun sheetXml(rows: List<List<Any>>): String = buildString {
  append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
  append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>""")
  rows.forEachIndexed { r, cells ->
    append("""<row r="${r + 1}">""")
    cells.forEachIndexed { c, value ->
      val ref = "${columnName(c)}${r + 1}"
      when (value) {
        is Number -> append("""<c r="$ref"><v>$value</v></c>""")
        else -> append("""<c r="$ref" t="inlineStr"><is><t xml:space="preserve">${xmlEscape(value.toString())}</t></is></c>""")
      }
    }
    append("</row>")
  }
  append("</sheetData></worksheet>")
}

/**
 * Menulis file .xlsx minimal (SpreadsheetML) tanpa library tambahan. Tiap sheet berisi baris sel
 * teks atau angka; bisa dibuka Excel, Google Sheets, dan LibreOffice.
 */
fun writeXlsx(out: OutputStream, sheets: List<Pair<String, List<List<Any>>>>) {
  ZipOutputStream(out).use { zip ->
    fun put(name: String, content: String) {
      zip.putNextEntry(ZipEntry(name))
      zip.write(content.toByteArray(Charsets.UTF_8))
      zip.closeEntry()
    }
    put(
      "[Content_Types].xml",
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
        """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
        """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
        """<Default Extension="xml" ContentType="application/xml"/>""" +
        """<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""" +
        sheets.indices.joinToString("") {
          """<Override PartName="/xl/worksheets/sheet${it + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>"""
        } +
        "</Types>",
    )
    put(
      "_rels/.rels",
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
        """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
        "</Relationships>",
    )
    put(
      "xl/workbook.xml",
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
        """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets>""" +
        sheets.mapIndexed { i, (name, _) ->
          """<sheet name="${xmlEscape(name.take(31))}" sheetId="${i + 1}" r:id="rId${i + 1}"/>"""
        }.joinToString("") +
        "</sheets></workbook>",
    )
    put(
      "xl/_rels/workbook.xml.rels",
      """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
        """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
        sheets.indices.joinToString("") {
          """<Relationship Id="rId${it + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${it + 1}.xml"/>"""
        } +
        "</Relationships>",
    )
    sheets.forEachIndexed { i, (_, rows) -> put("xl/worksheets/sheet${i + 1}.xml", sheetXml(rows)) }
  }
}

fun writeCashflowXlsx(out: OutputStream, report: CashflowReport) {
  val s = report.summary
  val summarySheet =
    listOf<List<Any>>(
      listOf("Laporan arus kas Dompet ASTERA (simulasi)"),
      listOf("Periode", longMonthLabel(report.monthKey)),
      listOf("Pemasukan", s.incoming),
      listOf("Top up", s.topUp),
      listOf("Pengeluaran", s.outgoing),
      listOf("Selisih", s.incoming + s.topUp - s.outgoing),
      emptyList(),
      listOf("Kategori pengeluaran", "Jumlah", "Transaksi"),
    ) + report.categories.map { listOf(it.category.label, it.amount, it.count) }
  val txSheet =
    listOf<List<Any>>(listOf("Tanggal", "Keterangan", "Kategori", "Masuk", "Keluar")) +
      report.rows.map { listOf(it.date, it.description, it.category, it.incoming, it.outgoing) }
  writeXlsx(out, listOf("Ringkasan" to summarySheet, "Transaksi" to txSheet))
}

// ---------- PDF ----------

/** PDF A4 siap baca/cetak: ringkasan, kategori, lalu daftar transaksi (berlanjut ke halaman baru). */
fun writeCashflowPdf(out: OutputStream, report: CashflowReport) {
  val pageWidth = 595
  val pageHeight = 842
  val margin = 40f
  val doc = PdfDocument()
  val title = Paint().apply { textSize = 18f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
  val heading = Paint().apply { textSize = 12f; typeface = Typeface.DEFAULT_BOLD; isAntiAlias = true }
  val body = Paint().apply { textSize = 10f; isAntiAlias = true }
  val right = Paint(body).apply { textAlign = Paint.Align.RIGHT }

  var pageNumber = 0
  var page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create())
  var y = margin + 10f

  fun ensureSpace(lineHeight: Float) {
    if (y + lineHeight > pageHeight - margin) {
      doc.finishPage(page)
      page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, ++pageNumber).create())
      y = margin + 10f
    }
  }

  fun line(text: String, paint: Paint = body, lineHeight: Float = 16f) {
    ensureSpace(lineHeight)
    page.canvas.drawText(text, margin, y, paint)
    y += lineHeight
  }

  val s = report.summary
  line("Laporan Arus Kas Dompet ASTERA", title, 26f)
  line("Periode ${longMonthLabel(report.monthKey)} • transaksi simulasi", body, 24f)
  line("Ringkasan", heading, 18f)
  line("Pemasukan: ${formatRupiah(s.incoming)}")
  line("Top up: ${formatRupiah(s.topUp)}")
  line("Pengeluaran: ${formatRupiah(s.outgoing)}")
  line("Selisih: ${formatRupiah(s.incoming + s.topUp - s.outgoing)}", body, 24f)

  line("Kategori pengeluaran", heading, 18f)
  if (report.categories.isEmpty()) line("Belum ada pengeluaran.")
  report.categories.forEach { line("${it.category.label}: ${formatRupiah(it.amount)} (${it.count} transaksi)") }
  y += 8f

  line("Transaksi", heading, 18f)
  if (report.rows.isEmpty()) line("Belum ada transaksi pada periode ini.")
  report.rows.forEach { row ->
    ensureSpace(16f)
    val canvas = page.canvas
    canvas.drawText(row.date, margin, y, body)
    canvas.drawText(row.description.take(42), margin + 100f, y, body)
    val amount = if (row.incoming > 0) "+${formatRupiah(row.incoming)}" else "-${formatRupiah(row.outgoing)}"
    canvas.drawText(amount, pageWidth - margin, y, right)
    y += 16f
  }

  doc.finishPage(page)
  doc.writeTo(out)
  doc.close()
}
