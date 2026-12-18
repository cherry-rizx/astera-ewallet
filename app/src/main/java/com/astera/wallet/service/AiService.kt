package com.astera.wallet.service

import com.astera.wallet.BuildConfig
import com.astera.wallet.model.ServiceResult
import com.astera.wallet.util.AiReply
import com.astera.wallet.util.parseAiReply
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Satu pesan percakapan untuk model ("user" atau "assistant"). */
data class ChatTurn(val role: String, val content: String)

/**
 * Klien 9router (API kompatibel OpenAI: POST {base}/chat/completions).
 *
 * URL, API key, dan model dibaca dari `.env` lewat BuildConfig (plugin secrets). Catatan: karena
 * aplikasi memanggil 9router langsung, API key ikut berada di dalam APK. Ini cukup untuk demo
 * simulasi, bukan untuk aplikasi sungguhan.
 */
class AiService(
  private val baseUrl: String = BuildConfig.NINE_ROUTER_BASE_URL,
  private val apiKey: String = BuildConfig.NINE_ROUTER_API_KEY,
  private val model: String = BuildConfig.NINE_ROUTER_MODEL,
  private val client: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(15, TimeUnit.SECONDS)
      .readTimeout(45, TimeUnit.SECONDS)
      .callTimeout(60, TimeUnit.SECONDS)
      .build(),
) {

  val isConfigured: Boolean get() = baseUrl.isNotBlank() && model.isNotBlank()

  suspend fun chat(systemPrompt: String, history: List<ChatTurn>): ServiceResult<AiReply> {
    if (!isConfigured) {
      return ServiceResult.Error("Asisten belum terhubung. Isi NINE_ROUTER_BASE_URL dan NINE_ROUTER_MODEL di file .env.")
    }
    val messages = JSONArray().put(JSONObject().put("role", "system").put("content", systemPrompt))
    // Cukup 10 pesan terakhir supaya permintaan tetap ringan.
    history.takeLast(MAX_HISTORY).forEach { messages.put(JSONObject().put("role", it.role).put("content", it.content)) }
    val body =
      JSONObject()
        .put("model", model)
        .put("messages", messages)
        .put("temperature", 0.3)
        .put("max_tokens", 400)
        .toString()

    val url = baseUrl.trimEnd('/') + "/chat/completions"
    val request =
      Request.Builder()
        .url(url)
        .post(body.toRequestBody("application/json".toMediaType()))
        .apply { if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey") }
        .build()

    return withContext(Dispatchers.IO) {
      try {
        client.newCall(request).execute().use { response ->
          val text = response.body?.string().orEmpty()
          if (!response.isSuccessful) {
            return@withContext ServiceResult.Error(
              when (response.code) {
                401, 403 -> "Asisten menolak akses. Periksa NINE_ROUTER_API_KEY."
                404 -> "Alamat asisten tidak ditemukan. Periksa NINE_ROUTER_BASE_URL (harus diakhiri /v1)."
                429 -> "Asisten sedang sibuk. Coba lagi sebentar lagi."
                else -> "Asisten belum bisa menjawab (kode ${response.code}). Coba lagi."
              }
            )
          }
          val content =
            runCatching {
                JSONObject(text).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
              }
              .getOrNull()
          if (content.isNullOrBlank()) {
            ServiceResult.Error("Jawaban asisten kosong. Coba lagi.")
          } else {
            ServiceResult.Success(parseAiReply(content))
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: UnknownHostException) {
        ServiceResult.Error(CONNECTION_LOST)
      } catch (e: SocketTimeoutException) {
        ServiceResult.Error("Asisten terlalu lama menjawab. Coba lagi.")
      } catch (e: IOException) {
        ServiceResult.Error(CONNECTION_LOST)
      } catch (e: IllegalArgumentException) {
        ServiceResult.Error("Alamat asisten tidak valid. Periksa NINE_ROUTER_BASE_URL.")
      }
    }
  }

  companion object {
    const val MAX_HISTORY = 10
    const val CONNECTION_LOST = "Koneksi ke asisten terputus. Pastikan 9router dan tunnel menyala, lalu coba lagi."
  }
}
