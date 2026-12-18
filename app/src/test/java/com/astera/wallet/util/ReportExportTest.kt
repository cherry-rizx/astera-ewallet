package com.astera.wallet.util

import com.astera.wallet.model.TransactionRecord
import com.google.firebase.Timestamp
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportExportTest {
  private val me = "me"

  private fun date(day: Int) =
    Calendar.getInstance(TimeZone.getTimeZone("Asia/Jakarta")).apply { clear(); set(2026, 11, day, 10, 0) }.time

  private val txs = listOf(
    TransactionRecord(id = "a", senderId = me, receiverId = "budi", senderName = "Me", receiverName = "Budi & <Co>",
      type = "transfer", amount = 50_000, createdAt = Timestamp(date(2))),
    TransactionRecord(id = "b", senderId = "sari", receiverId = me, senderName = "Sari", receiverName = "Me",
      type = "transfer", amount = 200_000, createdAt = Timestamp(date(3))),
    TransactionRecord(id = "c", senderId = me, receiverId = me, senderName = "Me", receiverName = "Dompet",
      type = "topup", amount = 100_000, createdAt = Timestamp(date(4))),
  )

  @Test
  fun buildCashflowReport_matchesSummaryNumbers() {
    val report = buildCashflowReport(me, txs, "2026-12")
    assertEquals(3, report.rows.size)
    assertEquals(50_000L, report.summary.outgoing)
    assertEquals(200_000L, report.summary.incoming)
    assertEquals(100_000L, report.summary.topUp)
  }

  @Test
  fun writeCashflowXlsx_producesValidZipWithEscapedText() {
    val out = ByteArrayOutputStream()
    writeCashflowXlsx(out, buildCashflowReport(me, txs, "2026-12"))
    val entries = mutableMapOf<String, String>()
    ZipInputStream(ByteArrayInputStream(out.toByteArray())).use { zip ->
      generateSequence { zip.nextEntry }.forEach { entries[it.name] = zip.readBytes().toString(Charsets.UTF_8) }
    }
    assertTrue(entries.keys.containsAll(listOf(
      "[Content_Types].xml", "_rels/.rels", "xl/workbook.xml", "xl/_rels/workbook.xml.rels",
      "xl/worksheets/sheet1.xml", "xl/worksheets/sheet2.xml",
    )))
    val sheet2 = entries.getValue("xl/worksheets/sheet2.xml")
    assertTrue(sheet2.contains("Transfer ke Budi &amp; &lt;Co&gt;"))
    assertTrue(sheet2.contains("<v>200000</v>"))
    assertTrue(entries.getValue("xl/workbook.xml").contains("name=\"Ringkasan\""))
  }
}
