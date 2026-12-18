package com.astera.wallet.ui.screens.assistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.InsertChart
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TrackChanges
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.astera.wallet.ui.components.AsteraBackground
import com.astera.wallet.ui.components.AsteraOutlinedButton
import com.astera.wallet.ui.components.AsteraPrimaryButton
import com.astera.wallet.ui.components.AsteraTopBar
import com.astera.wallet.ui.theme.AsteraAmber
import com.astera.wallet.ui.theme.AsteraBrightBlue
import com.astera.wallet.ui.theme.AsteraCard
import com.astera.wallet.ui.theme.AsteraCardBorder
import com.astera.wallet.ui.theme.AsteraFieldBg
import com.astera.wallet.ui.theme.AsteraRed
import com.astera.wallet.ui.theme.AsteraSkyBlue
import com.astera.wallet.ui.theme.AsteraTextSecondary
import com.astera.wallet.util.AiLimitProposal
import com.astera.wallet.util.LimitPeriod
import com.astera.wallet.util.formatRupiah
import com.astera.wallet.viewmodel.AssistantQuota
import com.astera.wallet.viewmodel.ChatMessage
import com.astera.wallet.viewmodel.ProposalState

/** Pertanyaan cepat di beranda asisten (C01). Teksnya dikirim apa adanya ke asisten. */
private data class QuickPrompt(val title: String, val subtitle: String, val prompt: String)

private val quickPrompts =
  listOf(
    QuickPrompt("Ringkasan arus kas", "Uang masuk dan keluar bulan ini", "Tolong ringkas arus kasku bulan ini."),
    QuickPrompt("Kategori pengeluaran", "Lihat pos belanja terbesarmu", "Kategori pengeluaran terbesarku bulan ini apa?"),
    QuickPrompt("Target tabungan", "Perkirakan waktu mencapai target", "Kalau pola keuanganku begini, kira-kira berapa lama aku bisa menabung Rp5.000.000?"),
  )

private val topicPrompts =
  listOf(
    "Batas harian" to "Bantu batasi pengeluaranku Rp50.000 hari ini.",
    "Batas mingguan" to "Bantu batasi pengeluaranku Rp300.000 selama seminggu.",
    "Bunga tabungan" to "Jelaskan cara kerja bunga Tabungan Berbunga.",
  )

@Composable
fun AssistantChatScreen(
  userFirstName: String,
  quota: AssistantQuota,
  messages: List<ChatMessage>,
  sending: Boolean,
  isConfigured: Boolean,
  onSend: (String) -> Unit,
  onActivateProposal: (messageId: Long, proposal: AiLimitProposal) -> Unit,
  onCancelProposal: (messageId: Long) -> Unit,
  onOpenQuota: () -> Unit,
  onOpenFeatures: () -> Unit,
  onOpenPlus: () -> Unit,
  onOpenManageLimits: () -> Unit,
  onBack: () -> Unit,
) {
  var input by rememberSaveable { mutableStateOf("") }
  var editing by remember { mutableStateOf<Pair<Long, AiLimitProposal>?>(null) }
  val listState = rememberLazyListState()

  LaunchedEffect(messages.size, sending) {
    val count = messages.size + (if (sending) 1 else 0)
    if (count > 0) listState.animateScrollToItem(count - 1)
  }

  fun submit() {
    if (input.isNotBlank() && !sending) {
      onSend(input)
      input = ""
    }
  }

  AsteraBackground {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .imePadding()
          .widthIn(max = 600.dp)
          .align(Alignment.TopCenter),
    ) {
      AsteraTopBar(
        title = "Asisten Astera",
        subtitle = if (messages.isEmpty()) null else if (quota.isPlus) "Astera Plus" else "Paket Gratis",
        onBack = onBack,
        trailingAction = {
          // Chip paket bisa ditekan (catatan UX): Gratis -> kuota chat, Plus -> keanggotaan.
          Surface(
            shape = CircleShape,
            color = AsteraFieldBg,
            border = BorderStroke(1.dp, AsteraCardBorder.copy(alpha = 0.6f)),
            modifier = Modifier.clip(CircleShape).clickable { if (quota.isPlus) onOpenPlus() else onOpenQuota() },
          ) {
            Text(
              if (quota.isPlus) "Plus" else "Gratis",
              color = if (quota.isPlus) AsteraAmber else AsteraSkyBlue,
              style = MaterialTheme.typography.labelLarge,
              modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
          }
        },
      )

      LazyColumn(
        state = listState,
        modifier = Modifier.weight(1f).fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (messages.isEmpty()) {
          item {
            AssistantHome(
              userFirstName = userFirstName,
              quota = quota,
              isConfigured = isConfigured,
              onPrompt = onSend,
              onOpenQuota = onOpenQuota,
              onOpenFeatures = onOpenFeatures,
            )
          }
        }
        items(messages, key = { it.id }) { message ->
          MessageItem(
            message = message,
            onActivate = { proposal -> onActivateProposal(message.id, proposal) },
            onEditAmount = { proposal -> editing = message.id to proposal },
            onCancel = { onCancelProposal(message.id) },
            onTopic = onSend,
            onOpenPlus = onOpenPlus,
            onOpenManageLimits = onOpenManageLimits,
          )
        }
        if (sending) {
          item {
            Row(verticalAlignment = Alignment.CenterVertically) {
              CircularProgressIndicator(color = AsteraSkyBlue, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(10.dp))
              Text("Astera sedang menyiapkan jawaban…", color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
            }
          }
        }
      }

      // Kotak tulis pesan (C16).
      Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        OutlinedTextField(
          value = input,
          onValueChange = { input = it.take(500) },
          placeholder = { Text("Tulis pesan untuk Astera…", color = AsteraTextSecondary) },
          leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, tint = AsteraTextSecondary) },
          trailingIcon = {
            IconButton(
              onClick = ::submit,
              enabled = input.isNotBlank() && !sending,
              modifier = Modifier.padding(end = 4.dp).size(40.dp).clip(CircleShape).background(AsteraBrightBlue),
            ) {
              Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Kirim", tint = Color.White)
            }
          },
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
          keyboardActions = KeyboardActions(onSend = { submit() }),
          maxLines = 4,
          shape = RoundedCornerShape(18.dp),
          colors =
            OutlinedTextFieldDefaults.colors(
              focusedContainerColor = AsteraCard,
              unfocusedContainerColor = AsteraCard,
              focusedBorderColor = AsteraSkyBlue,
              unfocusedBorderColor = AsteraCardBorder.copy(alpha = 0.6f),
              focusedTextColor = Color.White,
              unfocusedTextColor = Color.White,
              cursorColor = AsteraAmber,
            ),
          modifier = Modifier.fillMaxWidth().testTag("assistant_input"),
        )
      }
    }
  }

  editing?.let { (messageId, proposal) ->
    LimitAmountDialog(
      period = proposal.period,
      initialAmount = proposal.amount,
      onDismiss = { editing = null },
      onSave = { amount ->
        editing = null
        onActivateProposal(messageId, proposal.copy(amount = amount))
      },
    )
  }
}

@Composable
private fun AssistantHome(
  userFirstName: String,
  quota: AssistantQuota,
  isConfigured: Boolean,
  onPrompt: (String) -> Unit,
  onOpenQuota: () -> Unit,
  onOpenFeatures: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 8.dp)) {
      Box(
        modifier = Modifier.size(56.dp).clip(CircleShape).background(AsteraFieldBg),
        contentAlignment = Alignment.Center,
      ) {
        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = AsteraSkyBlue, modifier = Modifier.size(28.dp))
      }
      Spacer(Modifier.width(14.dp))
      Column {
        Text("Halo, $userFirstName.", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Text("Mau lihat uangmu ke mana bulan ini?", style = MaterialTheme.typography.bodyMedium, color = AsteraTextSecondary)
      }
    }

    if (!isConfigured) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = AsteraRed.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, AsteraRed.copy(alpha = 0.5f)),
      ) {
        Text(
          "Asisten belum terhubung ke 9router. Isi NINE_ROUTER_BASE_URL dan NINE_ROUTER_MODEL di file .env, lalu build ulang aplikasi.",
          color = Color.White,
          style = MaterialTheme.typography.bodySmall,
          modifier = Modifier.padding(14.dp),
        )
      }
    }

    FeatureRow(
      icon = Icons.Rounded.DataUsage,
      title = "Token chat",
      subtitle = if (quota.isPlus) "Astera Plus: chat tanpa batas" else "Lihat jatah dan tanggal isi ulang",
      trailingText = if (quota.isPlus) "∞" else quota.remaining.toString(),
      iconTint = AsteraAmber,
      onClick = onOpenQuota,
    )

    SectionTitle("Tanyakan ke asisten")
    val icons = listOf(Icons.Rounded.InsertChart, Icons.Rounded.PieChart, Icons.Rounded.TrackChanges)
    quickPrompts.forEachIndexed { i, prompt ->
      FeatureRow(icon = icons[i], title = prompt.title, subtitle = prompt.subtitle, onClick = { onPrompt(prompt.prompt) })
    }
    Spacer(Modifier.height(4.dp))
    FeatureRow(
      icon = Icons.Rounded.Dashboard,
      title = "Semua fitur asisten",
      subtitle = "Batas belanja, ekspor dan perbandingan",
      onClick = onOpenFeatures,
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageItem(
  message: ChatMessage,
  onActivate: (AiLimitProposal) -> Unit,
  onEditAmount: (AiLimitProposal) -> Unit,
  onCancel: () -> Unit,
  onTopic: (String) -> Unit,
  onOpenPlus: () -> Unit,
  onOpenManageLimits: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    horizontalAlignment = if (message.fromUser) Alignment.End else Alignment.Start,
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Text(
      if (message.fromUser) "KAMU" else "ASTERA",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
      color = if (message.fromUser) AsteraTextSecondary else AsteraSkyBlue,
    )
    Surface(
      shape = RoundedCornerShape(16.dp),
      color =
        when {
          message.fromUser -> AsteraBrightBlue.copy(alpha = 0.55f)
          message.isError -> AsteraRed.copy(alpha = 0.15f)
          else -> AsteraCard
        },
      border = BorderStroke(1.dp, if (message.isError) AsteraRed.copy(alpha = 0.5f) else AsteraCardBorder.copy(alpha = 0.45f)),
      modifier = Modifier.widthIn(max = 300.dp),
    ) {
      Text(message.text, color = Color.White, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(14.dp))
    }

    message.proposal?.let { proposal ->
      ProposalCard(
        proposal = proposal,
        state = message.proposalState,
        onActivate = { onActivate(proposal) },
        onEditAmount = { onEditAmount(proposal) },
        onCancel = onCancel,
        onOpenManageLimits = onOpenManageLimits,
      )
    }

    if (message.showTopics) {
      FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        topicPrompts.forEach { (label, prompt) ->
          Surface(
            shape = CircleShape,
            color = AsteraFieldBg,
            border = BorderStroke(1.dp, AsteraSkyBlue.copy(alpha = 0.6f)),
            modifier = Modifier.clip(CircleShape).clickable { onTopic(prompt) },
          ) {
            Text(label, color = AsteraSkyBlue, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
          }
        }
      }
    }

    if (message.showPlusCta) {
      AsteraOutlinedButton(text = "Lihat Astera Plus", onClick = onOpenPlus, borderColor = AsteraAmber, modifier = Modifier.widthIn(max = 300.dp))
    }
  }
}

/** Kartu "Batas yang akan diaktifkan" (C02/C04). Asisten hanya mengusulkan; pengguna yang mengaktifkan. */
@Composable
private fun ProposalCard(
  proposal: AiLimitProposal,
  state: ProposalState,
  onActivate: () -> Unit,
  onEditAmount: () -> Unit,
  onCancel: () -> Unit,
  onOpenManageLimits: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
    Surface(
      shape = RoundedCornerShape(16.dp),
      color = AsteraCard,
      border = BorderStroke(1.dp, AsteraCardBorder.copy(alpha = 0.45f)),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
          modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(AsteraFieldBg),
          contentAlignment = Alignment.Center,
        ) {
          Icon(Icons.Rounded.Speed, contentDescription = null, tint = AsteraSkyBlue)
        }
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            when (state) {
              ProposalState.PENDING -> "Batas yang akan diaktifkan"
              ProposalState.ACTIVATED -> "Batas aktif"
              ProposalState.CANCELLED -> "Usulan dibatalkan"
            },
            style = MaterialTheme.typography.bodySmall,
            color = AsteraTextSecondary,
          )
          Text(formatRupiah(proposal.amount), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold), color = Color.White)
        }
        Text(
          proposal.period.label.replaceFirstChar { it.uppercase() },
          color = AsteraSkyBlue,
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
    when (state) {
      ProposalState.PENDING -> {
        AsteraPrimaryButton(text = "Aktifkan batas ${proposal.period.label}", onClick = onActivate)
        AsteraOutlinedButton(text = "Ubah nominal", onClick = onEditAmount, borderColor = AsteraSkyBlue)
        QuietButton(text = "Batal", onClick = onCancel)
      }
      ProposalState.ACTIVATED -> AsteraOutlinedButton(text = "Kelola batas", onClick = onOpenManageLimits, borderColor = AsteraSkyBlue)
      ProposalState.CANCELLED -> Unit
    }
  }
}

/** Kalimat asisten setelah batas aktif (C05). */
fun limitActivatedNote(period: LimitPeriod, amount: Long, spent: Long): String {
  val until = if (period == LimitPeriod.DAILY) "hari ini dihitung sampai pukul 23.59 WIB" else "minggu ini dihitung sampai Minggu pukul 23.59 WIB"
  val remaining = (amount - spent).coerceAtLeast(0L)
  return "Batas ${formatRupiah(amount)} aktif. Pemakaian $until. Sisa ${formatRupiah(remaining)} " +
    "(terpakai ${formatRupiah(spent)}). Aku akan menjeda pembayaran yang melewati batas ini."
}
