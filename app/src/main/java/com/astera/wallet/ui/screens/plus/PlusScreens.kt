package com.astera.wallet.ui.screens.plus

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.astera.wallet.model.Membership
import com.astera.wallet.service.PLUS_PRICE
import com.astera.wallet.service.expiresAt
import com.astera.wallet.service.isActive
import com.astera.wallet.ui.components.AsteraCard
import com.astera.wallet.ui.components.AsteraOutlinedButton
import com.astera.wallet.ui.components.AsteraPrimaryButton
import com.astera.wallet.ui.screens.assistant.AssistantPage
import com.astera.wallet.ui.screens.assistant.ValueRow
import com.astera.wallet.ui.theme.AsteraAmber
import com.astera.wallet.ui.theme.AsteraCard
import com.astera.wallet.ui.theme.AsteraDivider
import com.astera.wallet.ui.theme.AsteraGreen
import com.astera.wallet.ui.theme.AsteraSkyBlue
import com.astera.wallet.ui.theme.AsteraTextSecondary
import com.astera.wallet.util.formatRupiah
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private fun formatWib(date: Date?): String {
  if (date == null) return "-"
  val fmt = SimpleDateFormat("d MMM yyyy · HH.mm", Locale.forLanguageTag("id-ID"))
  fmt.timeZone = TimeZone.getTimeZone("Asia/Jakarta")
  return fmt.format(date) + " WIB"
}

/** Astera Plus (L01). Jika masih aktif, tombol beli diganti status keanggotaan. */
@Composable
fun PlusScreen(
  membership: Membership?,
  balance: Long,
  onBuy: () -> Unit,
  onOpenStatus: () -> Unit,
  onTopUp: () -> Unit,
  insufficientBalance: Boolean,
  onDismissInsufficient: () -> Unit,
  onBack: () -> Unit,
) {
  val active = membership.isActive()
  AssistantPage(
    title = "Astera Plus",
    subtitle = "Keanggotaan ASTERA",
    onBack = onBack,
    bottomBar = {
      if (!active) AsteraPrimaryButton(text = "Beli Astera Plus", onClick = onBuy)
      AsteraOutlinedButton(text = "Lihat status keanggotaan", onClick = onOpenStatus, borderColor = AsteraSkyBlue)
    },
  ) {
    AsteraCard {
      Text("KEANGGOTAAN ASTERA", color = AsteraAmber, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold))
      Text("Plus", color = Color.White, style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold))
      Text(formatRupiah(PLUS_PRICE), color = Color.White, style = MaterialTheme.typography.headlineSmall)
      Text("Akses 30 hari", color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
      if (active) {
        Spacer(Modifier.size(8.dp))
        Text("Aktif hingga ${formatWib(membership.expiresAt())}", color = AsteraGreen, style = MaterialTheme.typography.bodyMedium)
      }
    }
    Text("Asisten untuk laporan dan anggaranmu", color = Color.White, style = MaterialTheme.typography.titleMedium)
    Benefit(Icons.Rounded.Description, "Laporan arus kas", "Unduh rincian bulanan sebagai Excel, PDF, atau PowerPoint, lalu bandingkan pengeluaranmu.")
    Benefit(Icons.Rounded.Shield, "Batas belanja dan jatah harian", "Jeda pembayaran yang melewati batas atau hitung jatah sampai gajian.")
    Benefit(Icons.Rounded.Autorenew, "Perpanjangan manual", "Aktif 30 hari sejak pembayaran berhasil. Chat asisten tanpa batas token.")
    Text("Saldo dompet: ${formatRupiah(balance)}", color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
  }

  if (insufficientBalance) {
    // L09: saldo belum cukup.
    AlertDialog(
      onDismissRequest = onDismissInsufficient,
      containerColor = AsteraCard,
      titleContentColor = Color.White,
      textContentColor = AsteraTextSecondary,
      title = { Text("Saldo belum cukup") },
      text = { Text("Pembayaran Astera Plus memerlukan ${formatRupiah(PLUS_PRICE)}. Isi saldo dompet atau lanjutkan nanti.") },
      confirmButton = { TextButton(onClick = onTopUp) { Text("Isi saldo", color = AsteraAmber, fontWeight = FontWeight.Bold) } },
      dismissButton = { TextButton(onClick = onDismissInsufficient) { Text("Kembali ke pesanan", color = AsteraTextSecondary) } },
    )
  }
}

@Composable
private fun Benefit(icon: ImageVector, title: String, body: String) {
  Row(verticalAlignment = Alignment.Top, modifier = Modifier.padding(vertical = 4.dp)) {
    Icon(icon, contentDescription = null, tint = AsteraAmber, modifier = Modifier.size(22.dp))
    Spacer(Modifier.width(12.dp))
    Column {
      Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall)
      Text(body, color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
    }
  }
}

/**
 * Status keanggotaan: baru dibayar (L04), aktif (L05), atau berakhir (L06). Bukti pembelian (L07)
 * dibuka lewat detail transaksi.
 */
@Composable
fun PlusStatusScreen(
  membership: Membership?,
  justPaid: Boolean,
  onOpenChat: () -> Unit,
  onManageLimits: () -> Unit,
  onShowReceipt: (() -> Unit)?,
  onRenew: () -> Unit,
  onBack: () -> Unit,
) {
  val active = membership.isActive()
  AssistantPage(
    title =
      when {
        justPaid -> "Astera Plus aktif"
        active -> "Keanggotaan Plus"
        membership != null -> "Masa Plus berakhir"
        else -> "Keanggotaan Plus"
      },
    onBack = onBack,
    bottomBar = {
      if (active) {
        AsteraPrimaryButton(text = "Buka chat asisten", onClick = onOpenChat)
        AsteraOutlinedButton(text = "Kelola batas", onClick = onManageLimits, borderColor = AsteraSkyBlue)
      } else {
        AsteraPrimaryButton(text = if (membership != null) "Perpanjang Plus" else "Beli Astera Plus", onClick = onRenew)
        AsteraOutlinedButton(text = "Buka chat Gratis", onClick = onOpenChat, borderColor = AsteraSkyBlue)
      }
    },
  ) {
    if (justPaid && active) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = AsteraGreen, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(10.dp))
        Text("Pembayaran berhasil", color = Color.White, style = MaterialTheme.typography.titleMedium)
      }
    }
    AsteraCard {
      Text(
        if (active) "KEANGGOTAAN AKTIF" else "KEANGGOTAAN TIDAK AKTIF",
        color = if (active) AsteraGreen else AsteraAmber,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
      )
      Text("Astera Plus", color = Color.White, style = MaterialTheme.typography.headlineSmall)
      HorizontalDivider(color = AsteraDivider, modifier = Modifier.padding(vertical = 8.dp))
      if (membership == null) {
        Text("Kamu memakai paket Gratis: 8 token chat per bulan untuk ringkasan arus kas, kategori, dan tabungan.",
          color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
      } else {
        ValueRow("Total pembayaran", formatRupiah(PLUS_PRICE))
        ValueRow("Tanggal pembayaran", formatWib(membership.paidAt?.toDate()))
        ValueRow(if (active) "Aktif hingga" else "Berakhir", formatWib(membership.expiresAt()))
        ValueRow("Perpanjangan", "Manual")
      }
    }
    if (!active && membership != null) {
      Text("Chat Gratis tetap tersedia. Aktifkan lagi untuk 30 hari: bayar ${formatRupiah(PLUS_PRICE)} dari Dompet Astera.",
        color = AsteraTextSecondary, style = MaterialTheme.typography.bodySmall)
    }
    if (onShowReceipt != null) {
      AsteraOutlinedButton(text = "Lihat bukti pembelian", onClick = onShowReceipt, borderColor = AsteraSkyBlue)
    }
  }
}
