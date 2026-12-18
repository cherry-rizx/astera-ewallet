package com.astera.wallet.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Robolectric: org.json di android.jar hanya stub, versi aslinya ada di runtime Robolectric.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class AiReplyTest {

  @Test
  fun validJson_withLimitProposal() {
    val r = parseAiReply(
      """{"reply":"Siap, aku ingatkan.","topic":"limit","action":{"type":"set_limit","period":"daily","amount":50000}}"""
    )
    assertTrue(r.structured)
    assertEquals("Siap, aku ingatkan.", r.text)
    assertEquals(AiTopic.LIMIT, r.topic)
    assertEquals(AiLimitProposal(LimitPeriod.DAILY, 50_000L), r.proposal)
  }

  @Test
  fun jsonWrappedInCodeFence_isStillParsed() {
    val r = parseAiReply("```json\n{\"reply\":\"Halo\",\"topic\":\"cashflow\",\"action\":null}\n```")
    assertEquals("Halo", r.text)
    assertEquals(AiTopic.CASHFLOW, r.topic)
    assertNull(r.proposal)
  }

  @Test
  fun invalidAmountOrPeriod_dropsProposal() {
    assertNull(parseAiReply("""{"reply":"x","topic":"limit","action":{"type":"set_limit","period":"daily","amount":0}}""").proposal)
    assertNull(parseAiReply("""{"reply":"x","topic":"limit","action":{"type":"set_limit","period":"yearly","amount":5000}}""").proposal)
    assertNull(parseAiReply("""{"reply":"x","topic":"limit","action":{"type":"set_limit","period":"weekly","amount":999999999}}""").proposal)
  }

  @Test
  fun brokenJson_fallsBackToRawText() {
    val r = parseAiReply("Maaf, aku tidak paham {pertanyaanmu")
    assertFalse(r.structured)
    assertEquals(AiTopic.OTHER, r.topic)
    assertEquals("Maaf, aku tidak paham {pertanyaanmu", r.text)
    assertEquals("Maaf, aku belum bisa menjawab itu.", parseAiReply("   ").text)
  }

  @Test
  fun parseRupiahInput_acceptsCommonFormats() {
    assertEquals(50_000L, parseRupiahInput("50000"))
    assertEquals(50_000L, parseRupiahInput("Rp50.000"))
    assertEquals(50_000L, parseRupiahInput("Rp 50.000"))
    assertEquals(50_000L, parseRupiahInput("50rb"))
    assertEquals(50_000L, parseRupiahInput("50 ribu"))
    assertEquals(1_500_000L, parseRupiahInput("1,5 juta"))
    assertEquals(2_000_000L, parseRupiahInput("2jt"))
  }

  @Test
  fun parseRupiahInput_rejectsInvalid() {
    assertNull(parseRupiahInput(""))
    assertNull(parseRupiahInput("0"))
    assertNull(parseRupiahInput("-5000"))
    assertNull(parseRupiahInput("lima puluh"))
    assertNull(parseRupiahInput("200 juta"))
  }

  @Test
  fun extractRupiahAmounts_findsTargetsInFreeText() {
    assertEquals(listOf(3_000_000L), extractRupiahAmounts("Kalau mau nabung Rp3.000.000, berapa lama?"))
    assertEquals(listOf(3_000_000L), extractRupiahAmounts("target 3 juta dalam 6 bulan"))
    assertEquals(listOf(50_000L, 300_000L), extractRupiahAmounts("50rb sehari atau 300 ribu seminggu"))
    assertEquals(emptyList<Long>(), extractRupiahAmounts("berapa lama 3 bulan lagi?"))
  }

  @Test
  fun extractCompletionContent_handlesTrailingDoneAndStreams() {
    val plain = """{"choices":[{"message":{"role":"assistant","content":"halo"}}]}"""
    assertEquals("halo", extractCompletionContent(plain))
    // 9router kadang menambahkan "data: [DONE]" setelah JSON biasa.
    assertEquals("halo", extractCompletionContent(plain + "\ndata: [DONE]"))
    val sse = """
      data: {"choices":[{"delta":{"content":"ha"}}]}

      data: {"choices":[{"delta":{"content":"lo"}}]}

      data: [DONE]
    """.trimIndent()
    assertEquals("halo", extractCompletionContent(sse))
    assertNull(extractCompletionContent("<html>error</html>"))
  }
}
