package com.astera.wallet.util

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Topik jawaban asisten, dipakai untuk menentukan kartu/aksi lanjutan di layar chat. */
enum class AiTopic(val value: String) {
  CASHFLOW("cashflow"),
  CATEGORY("category"),
  SAVINGS("savings"),
  LIMIT("limit"),
  INTEREST("interest"),
  OTHER("other");

  companion object {
    fun from(value: String?): AiTopic = entries.firstOrNull { it.value == value } ?: OTHER
  }
}

/** Usulan tindakan dari asisten. Tidak pernah dijalankan tanpa konfirmasi pengguna. */
data class AiLimitProposal(val period: LimitPeriod, val amount: Long)

data class AiReply(
  val text: String,
  val topic: AiTopic,
  val proposal: AiLimitProposal?,
  /** true jika model mengikuti format JSON; false jika teks mentah ditampilkan apa adanya. */
  val structured: Boolean,
)

/** Nominal batas yang masuk akal untuk simulasi: lebih dari nol, maksimal Rp100 juta. */
const val MAX_LIMIT_AMOUNT = 100_000_000L

fun isValidLimitAmount(amount: Long?): Boolean = amount != null && amount in 1L..MAX_LIMIT_AMOUNT

/**
 * Membaca balasan model. Format yang diminta lewat system prompt:
 * {"reply": "...", "topic": "cashflow|category|savings|limit|interest|other",
 *  "action": null | {"type": "set_limit", "period": "daily|weekly", "amount": 50000}}
 *
 * Model kadang membungkus JSON dengan ```json atau menambah kalimat; JSON pertama yang ditemukan
 * dipakai. Jika gagal, teks mentah ditampilkan sebagai jawaban tanpa aksi.
 */
fun parseAiReply(raw: String): AiReply {
  val trimmed = raw.trim()
  val start = trimmed.indexOf('{')
  val end = trimmed.lastIndexOf('}')
  if (start >= 0 && end > start) {
    val parsed = runCatching { JSONObject(trimmed.substring(start, end + 1)) }.getOrNull()
    val reply = parsed?.optString("reply")?.trim().orEmpty()
    if (parsed != null && reply.isNotEmpty()) {
      val action = parsed.optJSONObject("action")
      val proposal =
        if (action != null && action.optString("type") == "set_limit") {
          val period = LimitPeriod.from(action.optString("period"))
          val amount = if (action.has("amount")) action.optLong("amount", -1L) else -1L
          if (period != null && isValidLimitAmount(amount)) AiLimitProposal(period, amount) else null
        } else {
          null
        }
      return AiReply(reply, AiTopic.from(parsed.optString("topic")), proposal, structured = true)
    }
  }
  val fallback = trimmed.removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
  return AiReply(fallback.ifEmpty { "Maaf, aku belum bisa menjawab itu." }, AiTopic.OTHER, null, structured = false)
}

/**
 * Nominal rupiah dari masukan pengguna: "50000", "Rp50.000", "Rp 50.000", "50rb", "50 ribu",
 * "1,5 juta", "2jt". Mengembalikan null jika tidak valid (layar C20 "Periksa nominal batas").
 */
fun parseRupiahInput(input: String): Long? {
  val text = input.lowercase().replace("rp", "").replace(" ", "").trim()
  if (text.isEmpty()) return null
  val multiplier =
    when {
      text.endsWith("juta") || text.endsWith("jt") -> 1_000_000L
      text.endsWith("ribu") || text.endsWith("rb") || text.endsWith("k") -> 1_000L
      else -> 1L
    }
  val number = text.removeSuffix("juta").removeSuffix("jt").removeSuffix("ribu").removeSuffix("rb").removeSuffix("k")
  if (number.isEmpty() || !number.all { it.isDigit() || it == '.' || it == ',' }) return null
  val value =
    if (multiplier == 1L) {
      // Tanpa satuan: titik dan koma dianggap pemisah ribuan ("50.000").
      number.filter { it.isDigit() }.toLongOrNull()
    } else {
      // Dengan satuan, koma/titik desimal diizinkan ("1,5 juta").
      number.replace(',', '.').toDoubleOrNull()?.let { (it * multiplier).toLong() }
    } ?: return null
  return value.takeIf { isValidLimitAmount(it) }
}

/**
 * Semua nominal rupiah yang disebut di pesan bebas, mis. "nabung Rp3.000.000" atau "target 3 juta".
 * Dipakai supaya estimasi (target tabungan) dihitung aplikasi, bukan oleh model.
 */
fun extractRupiahAmounts(text: String): List<Long> {
  val pattern = Regex("""(?i)(?:rp\.?\s*)?(\d[\d.,]*)\s*(juta|jt|ribu|rb|k)?\b""")
  return pattern.findAll(text)
    .mapNotNull { m ->
      val number = m.groupValues[1].trimEnd('.', ',')
      val unit = m.groupValues[2]
      val hasRp = m.value.trimStart().lowercase().startsWith("rp")
      // Angka polos tanpa "Rp" atau satuan (mis. "3 bulan") bukan nominal, kecuali cukup besar.
      if (!hasRp && unit.isEmpty() && (number.filter(Char::isDigit).toLongOrNull() ?: 0L) < 10_000L) return@mapNotNull null
      parseRupiahInput(number + unit)
    }
    .distinct()
    .toList()
}

/**
 * Isi jawaban dari respons 9router. Menerima JSON biasa (kadang diikuti baris "data: [DONE]"), atau
 * stream SSE ("data: {...}" per baris) yang potongan `delta.content`-nya digabung.
 */
fun extractCompletionContent(body: String): String? {
  val text = body.trim()
  if (text.startsWith("{")) {
    val obj = runCatching { JSONTokener(text).nextValue() as? JSONObject }.getOrNull() ?: return null
    return obj.optJSONArray("choices")?.contentAt(0, stream = false)
  }
  val parts =
    text.lineSequence()
      .map { it.trim() }
      .filter { it.startsWith("data:") }
      .map { it.removePrefix("data:").trim() }
      .filter { it.isNotEmpty() && it != "[DONE]" }
      .mapNotNull { chunk -> runCatching { JSONObject(chunk) }.getOrNull()?.optJSONArray("choices")?.contentAt(0, stream = true) }
      .toList()
  return parts.joinToString("").takeIf { it.isNotBlank() }
}

private fun JSONArray.contentAt(index: Int, stream: Boolean): String? {
  val choice = optJSONObject(index) ?: return null
  val node = if (stream) choice.optJSONObject("delta") ?: choice.optJSONObject("message") else choice.optJSONObject("message")
  return node?.optString("content")?.takeIf { it.isNotEmpty() }
}

/** System prompt Asisten Astera. Angka hanya boleh diambil dari konteks yang dikirim aplikasi. */
fun assistantSystemPrompt(context: String, isPlus: Boolean): String =
  """
  Kamu adalah Asisten Astera, asisten keuangan pribadi di aplikasi dompet digital ASTERA (simulasi, uang tidak sungguhan).
  Gaya bahasa: Bahasa Indonesia santai dan ramah, panggil pengguna "kamu", jawaban singkat (maksimal 3 kalimat).

  Aturan:
  - Pakai HANYA angka dari DATA PENGGUNA di bawah. Jangan menghitung ulang atau mengarang angka lain.
  - Untuk target tabungan, pakai baris "Estimasi target tabungan" apa adanya. Jika barisnya tidak ada, minta pengguna menyebut nominal targetnya; jangan menghitung sendiri.
  - Topik yang kamu layani: arus kas, kategori pengeluaran, target tabungan, batas belanja harian/mingguan, dan bunga tabungan simulasi (3,65% per tahun, dihitung dari saldo akhir harian).
  - Di luar topik itu, jawab sopan bahwa kamu hanya bisa membantu topik tersebut dan isi topic dengan "other".
  - Jika pengguna minta membatasi pengeluaran dengan nominal jelas, isi action set_limit. Periode "daily" untuk hari ini/harian, "weekly" untuk seminggu/mingguan. Jangan menyatakan batas sudah aktif: pengguna akan mengonfirmasi sendiri.
  - ${if (isPlus) "Pengguna memakai Astera Plus." else "Pengguna memakai paket Gratis: batas belanja hanya untuk Astera Plus, jadi jangan isi action dan sarankan Astera Plus."}

  Balas HANYA dengan JSON tanpa teks lain:
  {"reply": "jawabanmu", "topic": "cashflow|category|savings|limit|interest|other", "action": null}
  atau, untuk usulan batas:
  {"reply": "jawabanmu", "topic": "limit", "action": {"type": "set_limit", "period": "daily", "amount": 50000}}

  DATA PENGGUNA:
  """.trimIndent() + "\n" + context
