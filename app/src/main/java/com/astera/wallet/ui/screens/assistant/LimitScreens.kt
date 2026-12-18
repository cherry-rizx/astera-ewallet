package com.astera.wallet.ui.screens.assistant

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.astera.wallet.ui.components.AsteraCard
import com.astera.wallet.ui.components.AsteraOutlinedButton
import com.astera.wallet.ui.components.AsteraPrimaryButton
import com.astera.wallet.ui.components.AsteraTextField
import com.astera.wallet.ui.theme.AsteraAmber
import com.astera.wallet.ui.theme.AsteraCard
import com.astera.wallet.ui.theme.AsteraDivider
import com.astera.wallet.ui.theme.AsteraGreen
import com.astera.wallet.ui.theme.AsteraRed
import com.astera.wallet.ui.theme.AsteraSkyBlue
import com.astera.wallet.ui.theme.AsteraTextSecondary
import com.astera.wallet.util.LimitCheck
import com.astera.wallet.util.LimitPeriod
import com.astera.wallet.util.formatRupiah
import com.astera.wallet.util.parseRupiahInput

/**
 * Ubah nominal batas (C12/C13). Masukan diperiksa dengan [parseRupiahInput]; nominal yang tidak
 * valid memunculkan pesan "Periksa nominal batas" (C20).
 */
@Composable
fun LimitAmountDialog(
  period: LimitPeriod,
  initialAmount: Long?,
  onDismiss: () -> Unit,
  onSave: (Long) -> Unit,
) {
  var text by remember { mutableStateOf(initialAmount?.toString().orEmpty()) }
  var error by remember { mutableStateOf<String?>(null) }
  AlertDialog(
    onDismissRequest = onDismiss,
    containerColor = AsteraCard,
    titleContentColor = Color.White,
    textContentColor = AsteraTextSecondary,
    title = { Text("Ubah batas ${period.label}", style = MaterialTheme.typography.titleLarge) },
    text = {
      Column {
        AsteraTextField(
          value = text,
          onValueChange = {
            text = it.take(20)
            error = null
          },
          label = "Nominal batas",
          placeholder = "50000 atau Rp50.000",
          errorText = error,
          helperText = "Gunakan nominal rupiah lebih dari nol.",
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Text),
        )
        Spacer(Modifier.height(10.dp))
        Text(
          "Peringatan pengeluaran: asisten akan menjeda transaksi berikutnya yang melewati batas.",
          style = MaterialTheme.typography.bodySmall,
          color = AsteraTextSecondary,
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          val amount = parseRupiahInput(text)
          if (amount == null) error = "Nominal harus berupa rupiah positif, contoh 50000 atau Rp50.000."
          else onSave(amount)
        }
      ) { Text("Simpan batas", color = AsteraAmber, fontWeight = FontWeight.Bold) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Batal", color = AsteraTextSecondary) } },
  )
}

/** Kelola batas (C06), termasuk ubah (C12/C13) dan hapus (C18, C14/C19). */
@Composable
fun ManageLimitsScreen(
  status: List<LimitCheck>,
  isPlus: Boolean,
  onSave: (LimitPeriod, Long?, (Boolean) -> Unit) -> Unit,
  onOpenPlus: () -> Unit,
  onBackToChat: () -> Unit,
  onBack: () -> Unit,
) {
  var editing by remember { mutableStateOf<LimitPeriod?>(null) }
  var choosingDelete by remember { mutableStateOf(false) }
  var confirmDelete by remember { mutableStateOf<LimitPeriod?>(null) }
  val byPeriod = status.associateBy { it.period }

  AssistantPage(
    title = "Kelola batas",
    subtitle = "Batas pengeluaran",
    onBack = onBack,
    bottomBar = {
      if (status.isNotEmpty()) {
        AsteraOutlinedButton(text = "Hapus batas", onClick = { choosingDelete = true }, borderColor = AsteraRed)
      }
      AsteraPrimaryButton(text = "Kembali ke chat", onClick = onBackToChat)
    },
  ) {
    LimitPeriod.entries.forEach { period ->
      val check = byPeriod[period]
      AsteraCard(onClick = { if (isPlus) editing = period else onOpenPlus() }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            if (period == LimitPeriod.DAILY) Icons.Rounded.Today else Icons.Rounded.CalendarMonth,
            contentDescription = null,
            tint = AsteraSkyBlue,
          )
          Spacer(Modifier.size(12.dp))
          Column(Modifier.weight(1f)) {
            Text("Batas ${period.label}", color = Color.White, style = MaterialTheme.typography.titleSmall)
            Text(
              if (check == null) "Belum diatur" else "Sisa ${formatRupiah(check.remaining)} ${period.current}",
              color = AsteraTextSecondary,
              style = MaterialTheme.typography.bodySmall,
            )
          }
          Text(
            check?.let { formatRupiah(it.limit) } ?: if (isPlus) "Atur" else "Plus",
            color = if (check != null) Color.White else AsteraAmber,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
        }
        if (check != null) {
          Spacer(Modifier.height(10.dp))
          LinearProgressIndicator(
            progress = { (check.spent.toFloat() / check.limit).coerceIn(0f, 1f) },
            color = if (check.spent >= check.limit) AsteraRed else AsteraGreen,
            trackColor = AsteraDivider,
            modifier = Modifier.fillMaxWidth(),
          )
          Text(
            "Terpakai ${formatRupiah(check.spent)} dari ${formatRupiah(check.limit)}",
            color = AsteraTextSecondary,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 6.dp),
          )
        }
      }
    }
    Text(
      "Beda dengan anggaran bulanan: anggaran hanya memberi peringatan, sedangkan batas harian/mingguan " +
        "menjeda pembayaran yang melewatinya. Top up tidak dihitung.",
      color = AsteraTextSecondary,
      style = MaterialTheme.typography.bodySmall,
    )
    if (!isPlus) {
      Text(
        "Mengatur batas baru memerlukan Astera Plus. Batas yang sudah ada tetap berlaku dan bisa dihapus.",
        color = AsteraAmber,
        style = MaterialTheme.typography.bodySmall,
      )
    }
  }

  editing?.let { period ->
    LimitAmountDialog(
      period = period,
      initialAmount = byPeriod[period]?.limit,
      onDismiss = { editing = null },
      onSave = { amount -> onSave(period, amount) { ok -> if (ok) editing = null } },
    )
  }

  if (choosingDelete) {
    // C18: pilih periode yang ingin dihentikan.
    AlertDialog(
      onDismissRequest = { choosingDelete = false },
      containerColor = AsteraCard,
      titleContentColor = Color.White,
      textContentColor = AsteraTextSecondary,
      title = { Text("Hapus batas") },
      text = {
        Column {
          Text("Pilih periode yang ingin dihentikan.")
          status.forEach { check ->
            TextButton(onClick = {
              choosingDelete = false
              confirmDelete = check.period
            }) {
              Text(
                "${check.period.label.replaceFirstChar { it.uppercase() }} · pengingat pengeluaran ${check.period.current}",
                color = AsteraSkyBlue,
              )
            }
          }
        }
      },
      confirmButton = {},
      dismissButton = { TextButton(onClick = { choosingDelete = false }) { Text("Batal", color = AsteraTextSecondary) } },
    )
  }

  confirmDelete?.let { period ->
    // C14/C19: konfirmasi hapus.
    AlertDialog(
      onDismissRequest = { confirmDelete = null },
      containerColor = AsteraCard,
      titleContentColor = Color.White,
      textContentColor = AsteraTextSecondary,
      title = { Text("Hapus batas ${period.label}?") },
      text = {
        Text("Pengingat ${period.label} akan dihentikan. Pengeluaran yang sudah terjadi, riwayat, dan saldo tetap tersimpan.")
      },
      confirmButton = {
        TextButton(onClick = { onSave(period, null) { confirmDelete = null } }) {
          Text("Ya, hapus batas ${period.label}", color = AsteraRed, fontWeight = FontWeight.Bold)
        }
      },
      dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Pertahankan", color = AsteraTextSecondary) } },
    )
  }
}

/** Melewati batas belanja (C07 harian / C17 mingguan): pembayaran dijeda sampai pengguna memilih. */
@Composable
fun LimitExceededScreen(
  check: LimitCheck,
  recipientLabel: String,
  onKeepLimit: () -> Unit,
  onContinueOnce: () -> Unit,
) {
  AssistantPage(
    title = "Melewati batas belanja",
    subtitle = "Pembayaran dijeda",
    onBack = onKeepLimit,
    bottomBar = {
      AsteraPrimaryButton(text = "Pertahankan batas", onClick = onKeepLimit)
      AsteraOutlinedButton(text = "Lanjutkan satu kali", onClick = onContinueOnce, borderColor = AsteraAmber)
    },
  ) {
    Box(Modifier.fillMaxWidth().padding(vertical = 12.dp), contentAlignment = Alignment.Center) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Rounded.PauseCircle, contentDescription = null, tint = AsteraAmber, modifier = Modifier.size(64.dp))
        Spacer(Modifier.height(8.dp))
        Text("Melebihi batas sebesar", color = AsteraTextSecondary, style = MaterialTheme.typography.bodyMedium)
        Text(
          formatRupiah(check.overBy),
          color = AsteraAmber,
          style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
        )
      }
    }
    AsteraCard {
      Text("Rincian pengeluaran", color = Color.White, style = MaterialTheme.typography.titleSmall)
      Spacer(Modifier.height(6.dp))
      ValueRow("Sudah dibelanjakan", formatRupiah(check.spent))
      ValueRow("Transaksi ini · $recipientLabel", formatRupiah(check.amount))
      HorizontalDivider(color = AsteraDivider, modifier = Modifier.padding(vertical = 6.dp))
      ValueRow("Total jika dilanjutkan", formatRupiah(check.total), bold = true)
      ValueRow("Batas ${check.period.current}", formatRupiah(check.limit), valueColor = AsteraSkyBlue)
    }
    Text(
      "Batasmu tetap berlaku untuk transaksi berikutnya.",
      color = AsteraTextSecondary,
      style = MaterialTheme.typography.bodySmall,
      textAlign = TextAlign.Center,
      modifier = Modifier.fillMaxWidth(),
    )
  }
}

/** Transaksi dibatalkan karena pengguna mempertahankan batas (C08). */
@Composable
fun TransactionCancelledScreen(
  amount: Long,
  recipientLabel: String,
  onBackHome: () -> Unit,
  onManageLimits: () -> Unit,
) {
  AssistantPage(
    title = "Transaksi dibatalkan",
    subtitle = "Kamu memilih mempertahankan batas.",
    onBack = onBackHome,
    bottomBar = {
      AsteraPrimaryButton(text = "Kembali ke Beranda", onClick = onBackHome)
      AsteraOutlinedButton(text = "Kelola batas", onClick = onManageLimits, borderColor = AsteraSkyBlue)
    },
  ) {
    AsteraCard {
      Text(recipientLabel, color = Color.White, style = MaterialTheme.typography.titleSmall)
      Text("Permintaan ${formatRupiah(amount)} dibatalkan.", color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
      HorizontalDivider(color = AsteraDivider, modifier = Modifier.padding(vertical = 8.dp))
      ValueRow("Saldo yang terpotong", formatRupiah(0L), valueColor = AsteraGreen, bold = true)
    }
  }
}
