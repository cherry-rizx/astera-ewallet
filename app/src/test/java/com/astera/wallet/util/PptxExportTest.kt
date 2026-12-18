package com.astera.wallet.util

import com.astera.wallet.model.TransactionRecord
import com.google.firebase.Timestamp
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar
import java.util.Date
import java.util.TimeZone
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PptxExportTest {
  private val me = "me"

  private fun date(month: Int, day: Int): Date =
    Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply { clear(); set(2026, month - 1, day, 10, 0) }.time

  private fun out(id: String, type: String, amount: Long, month: Int, day: Int, name: String, provider: String = "", destType: String = "") =
    TransactionRecord(
      id = id, senderId = me, receiverId = if (type == "transfer") "u$id" else "external", senderName = "Jaji",
      receiverName = name, type = type, amount = amount, destinationProvider = provider, destinationType = destType,
      destinationAccount = "081234567890", createdAt = Timestamp(date(month, day)),
    )

  private val txs = listOf(
    out("1", "external_transfer", 250_000, 12, 2, "Kantin Ceria", "GoPay", "ewallet"),
    out("2", "external_transfer", 400_000, 12, 5, "Toko Buku <Pena & Kertas>", "OVO", "ewallet"),
    out("3", "transfer", 150_000, 12, 6, "Ghani"),
    out("4", "transfer", 500_000, 12, 9, "Sari Wulandari"),
    out("5", "external_transfer", 300_000, 12, 12, "Kos Melati", "BCA", "bank"),
    out("6", "external_transfer", 250_000, 12, 14, "Bensin", "DANA", "ewallet"),
    TransactionRecord(id = "7", senderId = me, receiverId = "astera_plus", senderName = "Jaji", receiverName = "Astera Plus",
      type = "subscription", amount = 19_000, createdAt = Timestamp(date(12, 1))),
    TransactionRecord(id = "8", senderId = "budi", receiverId = me, senderName = "Budi", receiverName = "Jaji",
      type = "transfer", amount = 1_200_000, createdAt = Timestamp(date(12, 1))),
    TransactionRecord(id = "9", senderId = me, receiverId = me, senderName = "Jaji", receiverName = "Dompet",
      type = "topup", amount = 500_000, createdAt = Timestamp(date(12, 3))),
    out("10", "external_transfer", 200_000, 11, 4, "Kantin Ceria", "GoPay", "ewallet"),
    out("11", "transfer", 650_000, 11, 10, "Sari Wulandari"),
  )

  private fun entries(bytes: ByteArray): Map<String, String> {
    val map = mutableMapOf<String, String>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
      generateSequence { zip.nextEntry }.forEach { map[it.name] = zip.readBytes().toString(Charsets.UTF_8) }
    }
    return map
  }

  private fun build(withComparison: Boolean): ByteArray {
    val report = buildCashflowReport(me, txs, "2026-12")
    val comparison = if (withComparison) compareWithPreviousMonth(me, txs, date(12, 15)) else null
    return ByteArrayOutputStream().also { writeExpensePptx(it, report, comparison, "Jaji", date(12, 15)) }.toByteArray()
  }

  @Test
  fun pptx_hasAllRequiredPartsAndFiveSlides() {
    val e = entries(build(withComparison = true))
    assertTrue(e.keys.containsAll(listOf(
      "[Content_Types].xml", "_rels/.rels", "ppt/presentation.xml", "ppt/_rels/presentation.xml.rels",
      "ppt/slideMasters/slideMaster1.xml", "ppt/slideLayouts/slideLayout1.xml", "ppt/theme/theme1.xml",
    )))
    assertEquals(5, e.keys.count { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) })
    assertEquals(5, Regex("<p:sldId ").findAll(e.getValue("ppt/presentation.xml")).count())
    // Setiap slide terdaftar di [Content_Types].xml dan punya relasi ke layout.
    (1..5).forEach {
      assertTrue(e.getValue("[Content_Types].xml").contains("/ppt/slides/slide$it.xml"))
      assertTrue(e.containsKey("ppt/slides/_rels/slide$it.xml.rels"))
    }
  }

  @Test
  fun pptx_withoutComparisonHasFourSlides_andPageNumbersFollow() {
    val e = entries(build(withComparison = false))
    assertEquals(4, e.keys.count { it.matches(Regex("ppt/slides/slide\\d+\\.xml")) })
    assertTrue(e.getValue("ppt/slides/slide4.xml").contains("<a:t>4</a:t>"))
  }

  @Test
  fun pptx_containsAppComputedNumbersAndEscapedText() {
    val e = entries(build(withComparison = true))
    val all = e.filterKeys { it.startsWith("ppt/slides/slide") }.values.joinToString()
    assertTrue(all.contains("Laporan Pengeluaran"))
    // Desember keluar: 250+400+150+500+300+250 rb + Plus 19 rb = 1.869.000; November 850.000.
    assertTrue(all.contains("Rp 1.869.000"))
    assertTrue(all.contains("Transfer ke e-wallet")) // kategori terbesar
    assertTrue(all.contains("Toko Buku &lt;Pena &amp; Kertas&gt;"))
    assertTrue(all.contains("+Rp 1.019.000")) // selisih vs November
    assertTrue(all.contains("-Rp 169.000")) // selisih bulan ini (masuk 1.700.000 - keluar 1.869.000)
    assertTrue(!all.contains("Rp -"))
  }

  @Test
  fun summaryInsights_describeSpendingVsIncome() {
    val notes = summaryInsights(buildCashflowReport(me, txs, "2026-12"))
    assertTrue(notes[0], notes[0].contains("Pengeluaran lebih besar Rp 169.000"))
    assertTrue(notes[1], notes[1].startsWith("Pos terbesar: Transfer ke e-wallet, Rp 900.000"))
  }

  /** Menulis contoh .pptx untuk diperiksa manual (LibreOffice / python-pptx) jika ASTERA_SAMPLE_DIR diisi. */
  @Test
  fun writeSampleWhenRequested() {
    val dir = System.getenv("ASTERA_SAMPLE_DIR") ?: return
    File(dir).mkdirs()
    File(dir, "laporan-pengeluaran-contoh.pptx").writeBytes(build(withComparison = true))
  }
}
