package com.astera.wallet.service

import com.astera.wallet.model.ServiceResult
import com.astera.wallet.util.AiTopic
import com.astera.wallet.util.LimitPeriod
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** AiService terhadap server lokal tiruan yang meniru endpoint 9router (OpenAI chat/completions). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class AiServiceTest {
  private lateinit var server: HttpServer
  private var status = 200
  private var responseBody = ""
  private var lastAuth: String? = null
  private var lastRequest: JSONObject? = null

  private val baseUrl get() = "http://127.0.0.1:${server.address.port}/v1"

  @Before
  fun start() {
    server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    server.createContext("/v1/chat/completions") { ex ->
      lastAuth = ex.requestHeaders.getFirst("Authorization")
      lastRequest = JSONObject(ex.requestBody.readBytes().toString(Charsets.UTF_8))
      val bytes = responseBody.toByteArray()
      ex.sendResponseHeaders(status, bytes.size.toLong())
      ex.responseBody.use { it.write(bytes) }
    }
    server.start()
  }

  @After
  fun stop() = server.stop(0)

  private fun completion(content: String) =
    JSONObject().put("choices", org.json.JSONArray().put(JSONObject().put("message", JSONObject().put("content", content)))).toString()

  @Test
  fun sendsOpenAiRequestAndParsesStructuredReply() = runBlocking {
    responseBody = completion("""{"reply":"Siap.","topic":"limit","action":{"type":"set_limit","period":"weekly","amount":300000}}""")
    val service = AiService(baseUrl = "$baseUrl/", apiKey = "kunci-tes", model = "model-tes")

    val res = service.chat("SYSTEM", listOf(ChatTurn("user", "Batasi Rp300.000 seminggu")))

    assertEquals("Bearer kunci-tes", lastAuth)
    val req = lastRequest!!
    assertEquals("model-tes", req.getString("model"))
    val messages = req.getJSONArray("messages")
    assertEquals("system", messages.getJSONObject(0).getString("role"))
    assertEquals("user", messages.getJSONObject(1).getString("role"))
    val reply = (res as ServiceResult.Success).data
    assertEquals(AiTopic.LIMIT, reply.topic)
    assertEquals(LimitPeriod.WEEKLY, reply.proposal?.period)
    assertEquals(300_000L, reply.proposal?.amount)
  }

  @Test
  fun keepsOnlyLastTenMessages() = runBlocking {
    responseBody = completion("""{"reply":"ok","topic":"cashflow","action":null}""")
    val service = AiService(baseUrl = baseUrl, apiKey = "", model = "m")
    service.chat("S", (1..15).map { ChatTurn("user", "pesan $it") })
    val messages = lastRequest!!.getJSONArray("messages")
    assertEquals(1 + AiService.MAX_HISTORY, messages.length())
    assertEquals("pesan 15", messages.getJSONObject(messages.length() - 1).getString("content"))
    assertEquals(null, lastAuth)
  }

  @Test
  fun httpErrorsBecomeFriendlyMessages() = runBlocking {
    val service = AiService(baseUrl = baseUrl, apiKey = "x", model = "m")
    status = 401
    assertTrue((service.chat("S", emptyList()) as ServiceResult.Error).message.contains("NINE_ROUTER_API_KEY"))
    status = 404
    assertTrue((service.chat("S", emptyList()) as ServiceResult.Error).message.contains("NINE_ROUTER_BASE_URL"))
  }

  @Test
  fun unreachableServerAndMissingConfig() = runBlocking {
    val down = AiService(baseUrl = "http://127.0.0.1:1/v1", apiKey = "", model = "m")
    assertEquals(AiService.CONNECTION_LOST, (down.chat("S", emptyList()) as ServiceResult.Error).message)
    val unconfigured = AiService(baseUrl = "", apiKey = "", model = "")
    assertTrue(!unconfigured.isConfigured)
    assertTrue((unconfigured.chat("S", emptyList()) as ServiceResult.Error).message.contains(".env"))
  }

  @Test
  fun acceptsJsonFollowedByDoneLine() = runBlocking {
    // Perilaku nyata 9router: JSON lalu "data: [DONE]" pada respons non-stream.
    responseBody = completion("""{"reply":"Siap.","topic":"cashflow","action":null}""") + "\ndata: [DONE]"
    val res = AiService(baseUrl = baseUrl, apiKey = "x", model = "m").chat("S", emptyList())
    assertEquals("Siap.", (res as ServiceResult.Success).data.text)
  }
}
