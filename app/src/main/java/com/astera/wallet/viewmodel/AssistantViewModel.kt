package com.astera.wallet.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.astera.wallet.model.AiUsage
import com.astera.wallet.model.Membership
import com.astera.wallet.model.ServiceResult
import com.astera.wallet.model.SpendingLimitSettings
import com.astera.wallet.model.TransactionRecord
import com.astera.wallet.model.UserProfile
import com.astera.wallet.service.AiService
import com.astera.wallet.service.AssistantService
import com.astera.wallet.service.ChatTurn
import com.astera.wallet.service.FREE_MONTHLY_TOKENS
import com.astera.wallet.service.isActive
import com.astera.wallet.service.usedThisMonth
import com.astera.wallet.util.AiLimitProposal
import com.astera.wallet.util.AiTopic
import com.astera.wallet.util.assistantSystemPrompt
import com.astera.wallet.util.buildAssistantContext
import com.astera.wallet.util.currentLimitStatus
import com.astera.wallet.util.extractRupiahAmounts
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class ProposalState { PENDING, ACTIVATED, CANCELLED }

/** Satu gelembung chat di layar Asisten Astera. */
data class ChatMessage(
  val id: Long,
  val fromUser: Boolean,
  val text: String,
  /** Usulan batas belanja dari asisten (kartu "Batas yang akan diaktifkan", C02/C04). */
  val proposal: AiLimitProposal? = null,
  val proposalState: ProposalState = ProposalState.PENDING,
  /** Pertanyaan di luar topik: tampilkan pilihan topik (C21). */
  val showTopics: Boolean = false,
  /** Fitur terkunci / token habis: tampilkan ajakan Astera Plus. */
  val showPlusCta: Boolean = false,
  val isError: Boolean = false,
)

data class AssistantQuota(val isPlus: Boolean, val used: Long, val limit: Long) {
  val remaining: Long get() = if (isPlus) Long.MAX_VALUE else (limit - used).coerceAtLeast(0L)
  val exhausted: Boolean get() = !isPlus && remaining <= 0L
}

/**
 * Chat Asisten Astera. Riwayat chat hanya disimpan selama sesi (desain tidak menunjukkan riwayat
 * tersimpan). Token dipotong hanya jika asisten berhasil menjawab (aturan K08).
 */
class AssistantViewModel(
  private val currentUserId: String,
  private val aiService: AiService,
  private val assistantService: AssistantService,
  private val profileState: StateFlow<UiState<UserProfile?>>,
  private val transactionsState: StateFlow<UiState<List<TransactionRecord>>>,
  private val membershipState: StateFlow<Membership?>,
  private val limitsState: StateFlow<SpendingLimitSettings?>,
) : ViewModel() {

  private val usage: StateFlow<AiUsage?> =
    assistantService
      .observeUsage(currentUserId)
      .catch { error ->
        Log.w(TAG, "Error observing AI usage", error)
        emit(null)
      }
      .stateIn(viewModelScope, SharingStarted.Eagerly, null)

  val quota: StateFlow<AssistantQuota> =
    combine(usage, membershipState) { u, m -> AssistantQuota(m.isActive(), u.usedThisMonth(), FREE_MONTHLY_TOKENS) }
      .stateIn(viewModelScope, SharingStarted.Eagerly, AssistantQuota(false, 0L, FREE_MONTHLY_TOKENS))

  private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
  val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

  private val _sending = MutableStateFlow(false)
  val sending: StateFlow<Boolean> = _sending.asStateFlow()

  val isConfigured: Boolean get() = aiService.isConfigured

  private var nextId = 0L

  private fun add(message: ChatMessage) {
    _messages.update { it + message }
  }

  private fun newId() = nextId++

  fun send(rawText: String) {
    val text = rawText.trim()
    if (text.isEmpty() || _sending.value) return
    add(ChatMessage(newId(), fromUser = true, text = text))

    val currentQuota = quota.value
    if (currentQuota.exhausted) {
      // Permintaan yang tidak dijawab tidak memotong token.
      add(
        ChatMessage(
          newId(),
          fromUser = false,
          text = "Token chat Gratis bulan ini sudah habis. Kuota terisi lagi tanggal 1 pukul 00.00 WIB, atau pakai Astera Plus untuk chat tanpa batas.",
          showPlusCta = true,
        )
      )
      return
    }

    _sending.value = true
    viewModelScope.launch {
      val profile = (profileState.value as? UiState.Success)?.data
      val transactions = (transactionsState.value as? UiState.Success)?.data.orEmpty()
      val context =
        buildAssistantContext(
          userName = profile?.name?.substringBefore(' ').orEmpty().ifBlank { "Nasabah" },
          balance = profile?.balance ?: 0L,
          currentUserId = currentUserId,
          transactions = transactions,
          limitStatus = currentLimitStatus(currentUserId, transactions, limitsState.value),
          isPlus = currentQuota.isPlus,
          savingsTargets = extractRupiahAmounts(text),
        )
      val history =
        _messages.value
          .filter { !it.isError }
          .map { ChatTurn(if (it.fromUser) "user" else "assistant", it.text) }

      when (val res = aiService.chat(assistantSystemPrompt(context, currentQuota.isPlus), history)) {
        is ServiceResult.Error -> add(ChatMessage(newId(), fromUser = false, text = res.message, isError = true))
        is ServiceResult.Success -> {
          val reply = res.data
          // Batas belanja khusus Astera Plus: usulan dari model diabaikan untuk paket Gratis.
          val proposal = reply.proposal?.takeIf { currentQuota.isPlus }
          val lockedLimit = !currentQuota.isPlus && (reply.proposal != null || reply.topic == AiTopic.LIMIT)
          add(
            ChatMessage(
              newId(),
              fromUser = false,
              text = reply.text,
              proposal = proposal,
              showTopics = reply.topic == AiTopic.OTHER && reply.structured,
              showPlusCta = lockedLimit,
            )
          )
          // Jawaban di luar topik atau fitur terkunci tidak memotong token (K08).
          if (reply.topic != AiTopic.OTHER && !lockedLimit) {
            val consumed = assistantService.consumeToken(currentUserId)
            if (consumed is ServiceResult.Error) Log.w(TAG, "Token not recorded: ${consumed.message}")
          }
        }
      }
      _sending.value = false
    }
  }

  fun setProposalState(messageId: Long, state: ProposalState) {
    _messages.update { list -> list.map { if (it.id == messageId) it.copy(proposalState = state) else it } }
  }

  /** Pesan konfirmasi dari asisten setelah batas aktif (C05) atau dihapus (C15). */
  fun addAssistantNote(text: String) {
    add(ChatMessage(newId(), fromUser = false, text = text))
  }

  private companion object {
    const val TAG = "AssistantViewModel"
  }
}
