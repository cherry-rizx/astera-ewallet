package com.astera.wallet.util

import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Laporan pengeluaran sebagai PowerPoint (.pptx), dibuat tanpa library tambahan (PresentationML
 * minimal: satu master, satu layout kosong, satu tema). Semua angka dan kalimat dihitung aplikasi
 * dari [CashflowReport]; tidak ada yang dibuat oleh model AI.
 *
 * Slide: sampul, ringkasan, kategori pengeluaran, perbandingan bulan lalu (jika ada), dan
 * pengeluaran terbesar.
 */
fun writeExpensePptx(
  out: OutputStream,
  report: CashflowReport,
  comparison: MonthComparison? = null,
  userName: String = "",
  now: Date = Date(),
) {
  val slides =
    buildList {
      add(coverSlide(report, userName, now))
      add(summarySlide(report))
      add(categorySlide(report))
      if (comparison != null) add(comparisonSlide(comparison))
      add(topExpensesSlide(report))
    }
  // Nomor halaman baru diketahui setelah semua slide tersusun (slide perbandingan bersifat opsional).
  slides.forEachIndexed { i, slide -> if (i > 0) slide.footer(i + 1) }
  writePptx(out, slides)
}

// ---------- Warna (palet aplikasi, lihat ui/theme/Color.kt) ----------

private const val BG = "101E40"
private const val CARD = "1B2F5E"
private const val CARD_BORDER = "3E5B99"
private const val WHITE = "FFFFFF"
private const val MUTED = "94A3B8"
private const val AMBER = "F59E0B"
private const val GREEN = "10B981"
private const val RED = "EF4444"
private const val SKY = "60A5FA"
private const val FONT = "Calibri"

// Kanvas 1280 x 720 "px" dipetakan ke slide 16:9 (12.192.000 x 6.858.000 EMU).
private const val EMU_PER_PX = 9525L
private const val SLIDE_W = 1280
private const val SLIDE_H = 720

private fun px(value: Int): Long = value * EMU_PER_PX

private fun esc(text: String): String =
  text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** Satu slide: kumpulan shape di atas latar navy. */
private class Slide {
  private val shapes = StringBuilder()
  private var nextId = 2

  fun text(
    x: Int, y: Int, w: Int, h: Int,
    text: String,
    sizePt: Int,
    color: String = WHITE,
    bold: Boolean = false,
    align: String = "l",
    anchor: String = "t",
  ) {
    val id = nextId++
    shapes.append(
      """<p:sp><p:nvSpPr><p:cNvPr id="$id" name="Teks $id"/><p:cNvSpPr txBox="1"/><p:nvPr/></p:nvSpPr>""" +
        """<p:spPr><a:xfrm><a:off x="${px(x)}" y="${px(y)}"/><a:ext cx="${px(w)}" cy="${px(h)}"/></a:xfrm>""" +
        """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>""" +
        """<p:txBody><a:bodyPr wrap="square" lIns="0" tIns="0" rIns="0" bIns="0" anchor="$anchor"><a:normAutofit/></a:bodyPr><a:lstStyle/>""" +
        text.split("\n").joinToString("") { line ->
          """<a:p><a:pPr algn="$align"/><a:r><a:rPr lang="id-ID" sz="${sizePt * 100}" b="${if (bold) 1 else 0}" dirty="0">""" +
            """<a:solidFill><a:srgbClr val="$color"/></a:solidFill><a:latin typeface="$FONT"/><a:cs typeface="$FONT"/></a:rPr>""" +
            """<a:t>${esc(line)}</a:t></a:r></a:p>"""
        } +
        "</p:txBody></p:sp>"
    )
  }

  fun rect(x: Int, y: Int, w: Int, h: Int, fill: String, border: String? = null, rounded: Boolean = true) {
    val id = nextId++
    val line = if (border != null) """<a:ln w="12700"><a:solidFill><a:srgbClr val="$border"/></a:solidFill></a:ln>""" else "<a:ln><a:noFill/></a:ln>"
    shapes.append(
      """<p:sp><p:nvSpPr><p:cNvPr id="$id" name="Bentuk $id"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr>""" +
        """<p:spPr><a:xfrm><a:off x="${px(x)}" y="${px(y)}"/><a:ext cx="${px(w.coerceAtLeast(1))}" cy="${px(h)}"/></a:xfrm>""" +
        """<a:prstGeom prst="${if (rounded) "roundRect" else "rect"}"><a:avLst>${if (rounded) """<a:gd name="adj" fmla="val 12000"/>""" else ""}</a:avLst></a:prstGeom>""" +
        """<a:solidFill><a:srgbClr val="$fill"/></a:solidFill>$line</p:spPr>""" +
        """<p:txBody><a:bodyPr/><a:lstStyle/><a:p><a:endParaRPr lang="id-ID"/></a:p></p:txBody></p:sp>"""
    )
  }

  /** Judul halaman dengan garis aksen amber, sama di setiap slide isi. */
  fun header(title: String, subtitle: String) {
    rect(60, 56, 8, 64, AMBER, rounded = false)
    text(84, 50, 1100, 44, title, 30, bold = true)
    text(84, 96, 1100, 28, subtitle, 14, MUTED)
  }

  fun footer(page: Int) {
    text(60, 676, 900, 20, "Dompet ASTERA · laporan simulasi, bukan uang sungguhan", 10, MUTED)
    text(1120, 676, 100, 20, page.toString(), 10, MUTED, align = "r")
  }

  fun xml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<p:sld xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P">""" +
      """<p:cSld><p:bg><p:bgPr><a:solidFill><a:srgbClr val="$BG"/></a:solidFill><a:effectLst/></p:bgPr></p:bg>""" +
      """<p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""" +
      """<p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr>""" +
      shapes +
      """</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sld>"""
}

// ---------- Isi slide ----------

private fun coverSlide(report: CashflowReport, userName: String, now: Date): Slide =
  Slide().apply {
    val made = SimpleDateFormat("d MMMM yyyy", Locale.forLanguageTag("id-ID")).apply {
      timeZone = TimeZone.getTimeZone("Asia/Jakarta")
    }.format(now)
    rect(0, 0, SLIDE_W, 8, AMBER, rounded = false)
    text(100, 210, 1080, 40, "DOMPET ASTERA", 18, AMBER, bold = true)
    text(100, 256, 1080, 90, "Laporan Pengeluaran", 54, bold = true)
    text(100, 352, 1080, 50, longMonthLabel(report.monthKey), 28, SKY)
    val owner = if (userName.isNotBlank()) "Disusun untuk $userName · " else ""
    text(100, 430, 1080, 30, "${owner}dibuat $made", 16, MUTED)
    text(100, 640, 1080, 30, "Seluruh transaksi adalah simulasi dan tidak memakai uang sungguhan.", 12, MUTED)
  }

private fun summarySlide(report: CashflowReport): Slide =
  Slide().apply {
    val s = report.summary
    val net = s.incoming + s.topUp - s.outgoing
    header("Ringkasan arus kas", longMonthLabel(report.monthKey))
    val cards =
      listOf(
        Triple("Pemasukan", formatRupiah(s.incoming), GREEN),
        Triple("Top up", formatRupiah(s.topUp), SKY),
        Triple("Pengeluaran", formatRupiah(s.outgoing), RED),
        Triple("Selisih", formatSignedRupiah(net), if (net >= 0) GREEN else RED),
      )
    val cardW = 270
    val gap = 23
    cards.forEachIndexed { i, (label, value, color) ->
      val x = 60 + i * (cardW + gap)
      rect(x, 170, cardW, 170, CARD, CARD_BORDER)
      rect(x, 170, cardW, 6, color, rounded = false)
      text(x + 24, 200, cardW - 48, 30, label, 16, MUTED)
      text(x + 24, 240, cardW - 48, 60, value, 26, color, bold = true)
    }
    rect(60, 380, 1160, 200, CARD, CARD_BORDER)
    text(90, 404, 1100, 30, "Catatan", 16, AMBER, bold = true)
    text(90, 444, 1100, 120, summaryInsights(report).joinToString("\n") { "•  $it" }, 18)
  }

/** Kalimat ringkasan dari angka laporan (dihitung aplikasi, bukan model AI). */
internal fun summaryInsights(report: CashflowReport): List<String> {
  val s = report.summary
  val masuk = s.incoming + s.topUp
  val notes = mutableListOf<String>()
  when {
    s.outgoing == 0L -> notes += "Belum ada pengeluaran pada periode ini."
    s.outgoing > masuk -> notes += "Pengeluaran lebih besar ${formatRupiah(s.outgoing - masuk)} dari uang masuk (pemasukan dan top up)."
    else -> notes += "Uang masuk masih lebih besar ${formatRupiah(masuk - s.outgoing)} dari pengeluaran."
  }
  report.categories.firstOrNull()?.let { top ->
    val share = if (s.outgoing > 0) top.amount * 100 / s.outgoing else 0
    notes += "Pos terbesar: ${top.category.label}, ${formatRupiah(top.amount)} ($share% dari pengeluaran)."
  }
  val outgoingCount = report.rows.count { it.outgoing > 0 }
  if (outgoingCount > 0) {
    notes += "$outgoingCount transaksi keluar, rata-rata ${formatRupiah(s.outgoing / outgoingCount)} per transaksi."
  }
  return notes
}

private fun categorySlide(report: CashflowReport): Slide =
  Slide().apply {
    header("Kategori pengeluaran", "Pos belanja terbesar ${longMonthLabel(report.monthKey)}")
    val cats = report.categories.take(6)
    if (cats.isEmpty()) {
      text(60, 320, 1160, 60, "Belum ada pengeluaran pada periode ini.", 22, MUTED, align = "ctr")
    } else {
      val total = report.summary.outgoing.coerceAtLeast(1L)
      val max = cats.maxOf { it.amount }.coerceAtLeast(1L)
      val barMax = 640
      val colors = listOf(AMBER, SKY, GREEN, "A78BFA", RED, MUTED)
      cats.forEachIndexed { i, c ->
        val y = 170 + i * 78
        text(60, y + 8, 300, 30, c.category.label, 16, bold = true)
        text(60, y + 36, 300, 24, "${c.count} transaksi", 12, MUTED)
        rect(380, y + 10, barMax, 40, CARD, rounded = true)
        rect(380, y + 10, (barMax * c.amount / max).toInt().coerceAtLeast(8), 40, colors[i % colors.size])
        text(1040, y + 10, 180, 24, formatRupiah(c.amount), 16, bold = true, align = "r")
        text(1040, y + 34, 180, 20, "${c.amount * 100 / total}%", 12, MUTED, align = "r")
      }
    }
  }

private fun comparisonSlide(c: MonthComparison): Slide =
  Slide().apply {
    header("Perbandingan dengan bulan lalu", "${longMonthLabel(c.current.monthKey)} dibandingkan ${longMonthLabel(c.previous.monthKey)}")
    val max = maxOf(c.current.outgoing, c.previous.outgoing).coerceAtLeast(1L)
    val barMaxH = 330
    listOf(
      Triple(longMonthLabel(c.previous.monthKey), c.previous.outgoing, MUTED),
      Triple(longMonthLabel(c.current.monthKey), c.current.outgoing, AMBER),
    ).forEachIndexed { i, (label, amount, color) ->
      val x = 120 + i * 230
      val h = (barMaxH * amount / max).toInt().coerceAtLeast(6)
      text(x - 20, 560 - h - 40, 200, 30, formatRupiah(amount), 16, bold = true, align = "ctr")
      rect(x, 560 - h, 160, h, color, rounded = false)
      text(x - 20, 572, 200, 26, label, 14, MUTED, align = "ctr")
    }
    val diff = c.outgoingDiff
    rect(660, 170, 560, 180, CARD, CARD_BORDER)
    text(690, 196, 500, 26, "Selisih pengeluaran", 16, MUTED)
    text(690, 230, 500, 60, formatSignedRupiah(diff), 36, if (diff > 0) RED else GREEN, bold = true)
    text(690, 296, 500, 40, if (diff > 0) "Naik dibanding bulan lalu." else if (diff < 0) "Turun dibanding bulan lalu." else "Sama dengan bulan lalu.", 14, MUTED)
    rect(660, 380, 560, 180, CARD, CARD_BORDER)
    text(690, 406, 500, 26, "Kategori yang naik paling banyak", 16, MUTED)
    val rise = c.biggestRise
    if (rise == null) {
      text(690, 444, 500, 60, "Tidak ada kategori yang naik.", 20)
    } else {
      text(690, 440, 500, 40, rise.category.label, 24, bold = true)
      text(690, 486, 500, 40, "+${formatRupiah(c.biggestRiseAmount)} · total ${formatRupiah(rise.amount)}", 16, RED)
    }
  }

private fun topExpensesSlide(report: CashflowReport): Slide =
  Slide().apply {
    header("Pengeluaran terbesar", "Transaksi keluar dengan nominal terbesar (maksimal 8)")
    val top = report.rows.filter { it.outgoing > 0 }.sortedByDescending { it.outgoing }.take(8)
    if (top.isEmpty()) {
      text(60, 320, 1160, 60, "Belum ada pengeluaran pada periode ini.", 22, MUTED, align = "ctr")
    } else {
      rect(60, 160, 1160, 44, CARD, rounded = false)
      text(84, 172, 220, 24, "Tanggal", 14, MUTED, bold = true)
      text(300, 172, 560, 24, "Keterangan", 14, MUTED, bold = true)
      text(860, 172, 180, 24, "Kategori", 14, MUTED, bold = true)
      text(1040, 172, 156, 24, "Nominal", 14, MUTED, bold = true, align = "r")
      top.forEachIndexed { i, row ->
        val y = 214 + i * 54
        if (i % 2 == 1) rect(60, y - 6, 1160, 50, "16284F", rounded = false)
        text(84, y + 6, 210, 26, row.date.substringBefore(' '), 14)
        text(300, y + 6, 550, 26, row.description.let { if (it.length > 48) it.take(47) + "…" else it }, 14)
        text(860, y + 6, 180, 26, row.category, 12, MUTED)
        text(1040, y + 6, 156, 26, formatRupiah(row.outgoing), 14, bold = true, align = "r")
      }
    }
    // Nomor halaman mengikuti ada/tidaknya slide perbandingan; cukup tandai sebagai halaman terakhir.
  }

// ---------- Paket PresentationML ----------

private const val NS_A = "http://schemas.openxmlformats.org/drawingml/2006/main"
private const val NS_R = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val NS_P = "http://schemas.openxmlformats.org/presentationml/2006/main"
private const val REL = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
private const val CT = "application/vnd.openxmlformats-officedocument.presentationml"

private const val XML_HEAD = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>"""

private fun writePptx(out: OutputStream, slides: List<Slide>) {
  val xmls = slides.map { it.xml() }
  ZipOutputStream(out).use { zip ->
    fun put(name: String, content: String) {
      zip.putNextEntry(ZipEntry(name))
      zip.write(content.toByteArray(Charsets.UTF_8))
      zip.closeEntry()
    }
    put(
      "[Content_Types].xml",
      XML_HEAD + """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""" +
        """<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""" +
        """<Default Extension="xml" ContentType="application/xml"/>""" +
        """<Override PartName="/ppt/presentation.xml" ContentType="$CT.presentation.main+xml"/>""" +
        """<Override PartName="/ppt/slideMasters/slideMaster1.xml" ContentType="$CT.slideMaster+xml"/>""" +
        """<Override PartName="/ppt/slideLayouts/slideLayout1.xml" ContentType="$CT.slideLayout+xml"/>""" +
        """<Override PartName="/ppt/theme/theme1.xml" ContentType="application/vnd.openxmlformats-officedocument.theme+xml"/>""" +
        """<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""" +
        """<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""" +
        xmls.indices.joinToString("") { """<Override PartName="/ppt/slides/slide${it + 1}.xml" ContentType="$CT.slide+xml"/>""" } +
        "</Types>",
    )
    put(
      "_rels/.rels",
      XML_HEAD + """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
        """<Relationship Id="rId1" Type="$REL/officeDocument" Target="ppt/presentation.xml"/>""" +
        """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
        """<Relationship Id="rId3" Type="$REL/extended-properties" Target="docProps/app.xml"/>""" +
        "</Relationships>",
    )
    put(
      "docProps/core.xml",
      XML_HEAD + """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" """ +
        """xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>Laporan Pengeluaran Dompet ASTERA</dc:title>""" +
        "<dc:creator>ASTERA</dc:creator></cp:coreProperties>",
    )
    put(
      "docProps/app.xml",
      XML_HEAD + """<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties">""" +
        "<Application>ASTERA</Application><Slides>${xmls.size}</Slides></Properties>",
    )
    put(
      "ppt/presentation.xml",
      XML_HEAD + """<p:presentation xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P" saveSubsetFonts="1">""" +
        """<p:sldMasterIdLst><p:sldMasterId id="2147483648" r:id="rId1"/></p:sldMasterIdLst>""" +
        "<p:sldIdLst>" + xmls.indices.joinToString("") { """<p:sldId id="${256 + it}" r:id="rId${it + 3}"/>""" } + "</p:sldIdLst>" +
        """<p:sldSz cx="${px(SLIDE_W)}" cy="${px(SLIDE_H)}"/><p:notesSz cx="6858000" cy="9144000"/>""" +
        "</p:presentation>",
    )
    put(
      "ppt/_rels/presentation.xml.rels",
      XML_HEAD + """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
        """<Relationship Id="rId1" Type="$REL/slideMaster" Target="slideMasters/slideMaster1.xml"/>""" +
        """<Relationship Id="rId2" Type="$REL/theme" Target="theme/theme1.xml"/>""" +
        xmls.indices.joinToString("") { """<Relationship Id="rId${it + 3}" Type="$REL/slide" Target="slides/slide${it + 1}.xml"/>""" } +
        "</Relationships>",
    )
    put("ppt/slideMasters/slideMaster1.xml", SLIDE_MASTER)
    put(
      "ppt/slideMasters/_rels/slideMaster1.xml.rels",
      XML_HEAD + """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
        """<Relationship Id="rId1" Type="$REL/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""" +
        """<Relationship Id="rId2" Type="$REL/theme" Target="../theme/theme1.xml"/>""" +
        "</Relationships>",
    )
    put("ppt/slideLayouts/slideLayout1.xml", SLIDE_LAYOUT)
    put(
      "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
      XML_HEAD + """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
        """<Relationship Id="rId1" Type="$REL/slideMaster" Target="../slideMasters/slideMaster1.xml"/>""" +
        "</Relationships>",
    )
    put("ppt/theme/theme1.xml", THEME)
    xmls.forEachIndexed { i, xml ->
      put("ppt/slides/slide${i + 1}.xml", xml)
      put(
        "ppt/slides/_rels/slide${i + 1}.xml.rels",
        XML_HEAD + """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
          """<Relationship Id="rId1" Type="$REL/slideLayout" Target="../slideLayouts/slideLayout1.xml"/>""" +
          "</Relationships>",
      )
    }
  }
}

private const val EMPTY_TREE =
  """<p:spTree><p:nvGrpSpPr><p:cNvPr id="1" name=""/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>""" +
    """<p:grpSpPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="0" cy="0"/><a:chOff x="0" y="0"/><a:chExt cx="0" cy="0"/></a:xfrm></p:grpSpPr></p:spTree>"""

private const val SLIDE_MASTER =
  XML_HEAD + """<p:sldMaster xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P">""" +
    """<p:cSld><p:bg><p:bgRef idx="1001"><a:schemeClr val="bg1"/></p:bgRef></p:bg>$EMPTY_TREE</p:cSld>""" +
    """<p:clrMap bg1="lt1" tx1="dk1" bg2="lt2" tx2="dk2" accent1="accent1" accent2="accent2" accent3="accent3" """ +
    """accent4="accent4" accent5="accent5" accent6="accent6" hlink="hlink" folHlink="folHlink"/>""" +
    """<p:sldLayoutIdLst><p:sldLayoutId id="2147483649" r:id="rId1"/></p:sldLayoutIdLst>""" +
    "<p:txStyles><p:titleStyle><a:lvl1pPr><a:defRPr sz=\"4400\"/></a:lvl1pPr></p:titleStyle>" +
    "<p:bodyStyle><a:lvl1pPr><a:defRPr sz=\"1800\"/></a:lvl1pPr></p:bodyStyle>" +
    "<p:otherStyle><a:lvl1pPr><a:defRPr sz=\"1800\"/></a:lvl1pPr></p:otherStyle></p:txStyles>" +
    "</p:sldMaster>"

private const val SLIDE_LAYOUT =
  XML_HEAD + """<p:sldLayout xmlns:a="$NS_A" xmlns:r="$NS_R" xmlns:p="$NS_P" type="blank" preserve="1">""" +
    """<p:cSld name="Kosong">$EMPTY_TREE</p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>"""

private const val THEME =
  XML_HEAD + """<a:theme xmlns:a="$NS_A" name="ASTERA"><a:themeElements>""" +
    """<a:clrScheme name="ASTERA">""" +
    """<a:dk1><a:srgbClr val="000000"/></a:dk1><a:lt1><a:srgbClr val="FFFFFF"/></a:lt1>""" +
    """<a:dk2><a:srgbClr val="101E40"/></a:dk2><a:lt2><a:srgbClr val="E2E8F0"/></a:lt2>""" +
    """<a:accent1><a:srgbClr val="F59E0B"/></a:accent1><a:accent2><a:srgbClr val="60A5FA"/></a:accent2>""" +
    """<a:accent3><a:srgbClr val="10B981"/></a:accent3><a:accent4><a:srgbClr val="EF4444"/></a:accent4>""" +
    """<a:accent5><a:srgbClr val="A78BFA"/></a:accent5><a:accent6><a:srgbClr val="94A3B8"/></a:accent6>""" +
    """<a:hlink><a:srgbClr val="60A5FA"/></a:hlink><a:folHlink><a:srgbClr val="A78BFA"/></a:folHlink></a:clrScheme>""" +
    """<a:fontScheme name="ASTERA"><a:majorFont><a:latin typeface="$FONT"/><a:ea typeface=""/><a:cs typeface=""/></a:majorFont>""" +
    """<a:minorFont><a:latin typeface="$FONT"/><a:ea typeface=""/><a:cs typeface=""/></a:minorFont></a:fontScheme>""" +
    """<a:fmtScheme name="ASTERA"><a:fillStyleLst>""" +
    """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
    """</a:fillStyleLst><a:lnStyleLst>""" +
    """<a:ln w="6350"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>""" +
    """<a:ln w="12700"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>""" +
    """<a:ln w="19050"><a:solidFill><a:schemeClr val="phClr"/></a:solidFill></a:ln>""" +
    """</a:lnStyleLst><a:effectStyleLst>""" +
    """<a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle>""" +
    """</a:effectStyleLst><a:bgFillStyleLst>""" +
    """<a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill><a:solidFill><a:schemeClr val="phClr"/></a:solidFill>""" +
    """</a:bgFillStyleLst></a:fmtScheme></a:themeElements><a:objectDefaults/><a:extraClrSchemeLst/></a:theme>"""
