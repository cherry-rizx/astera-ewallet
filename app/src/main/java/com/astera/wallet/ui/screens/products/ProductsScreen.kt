package com.astera.wallet.ui.screens.products

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.InsertChart
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.astera.wallet.model.Membership
import com.astera.wallet.service.PLUS_PRICE
import com.astera.wallet.service.isActive
import com.astera.wallet.ui.screens.assistant.FeatureRow
import com.astera.wallet.ui.screens.assistant.SectionTitle
import com.astera.wallet.ui.theme.AsteraAmber
import com.astera.wallet.ui.theme.AsteraCard
import com.astera.wallet.ui.theme.AsteraTextSecondary
import com.astera.wallet.util.formatRupiah

/** Produk & Layanan (V01). Tab bottom bar "Produk"; pintu masuk Asisten Astera dan Astera Plus. */
@Composable
fun ProductsScreen(
  membership: Membership?,
  onOpenAssistant: () -> Unit,
  onOpenPlus: () -> Unit,
  onOpenSummary: () -> Unit,
) {
  var comingSoon by remember { mutableStateOf<String?>(null) }
  Column(
    modifier =
      Modifier
        .fillMaxSize()
        .widthIn(max = 600.dp)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text("Produk & Layanan", style = MaterialTheme.typography.headlineMedium, color = Color.White)
    Text("Pilih layanan untuk dompet Astera kamu.", style = MaterialTheme.typography.bodyMedium, color = AsteraTextSecondary)
    Spacer(Modifier.height(4.dp))

    FeatureRow(
      icon = Icons.Rounded.AutoAwesome,
      title = "Asisten Astera",
      subtitle = "Mulai chat dengan paket Gratis atau Plus",
      onClick = onOpenAssistant,
    )

    SectionTitle("Keanggotaan")
    FeatureRow(
      icon = Icons.Rounded.WorkspacePremium,
      title = "Astera Plus",
      subtitle =
        if (membership.isActive()) "Aktif · ekspor laporan dan atur anggaran lewat asisten"
        else "${formatRupiah(PLUS_PRICE)} / 30 hari · ekspor laporan dan atur anggaran lewat asisten",
      iconTint = AsteraAmber,
      onClick = onOpenPlus,
    )

    SectionTitle("Layanan lainnya")
    FeatureRow(Icons.Rounded.InsertChart, "Ringkasan pengeluaran", "Grafik 6 bulan dan penerima terbesar", onOpenSummary)
    // Belum termasuk tahap ini (lihat desain S01-S15 dan P), ditandai "Segera hadir".
    FeatureRow(Icons.Rounded.Savings, "Tabungan Berbunga", "3,65% per tahun · segera hadir", { comingSoon = "Tabungan Berbunga" })
    FeatureRow(Icons.Rounded.PhoneAndroid, "Pulsa & Data", "Isi pulsa atau beli paket internet · segera hadir", { comingSoon = "Pulsa & Data" })
    FeatureRow(Icons.Rounded.Bolt, "Token PLN", "Beli token listrik simulasi · segera hadir", { comingSoon = "Token PLN" })
  }

  comingSoon?.let { name ->
    AlertDialog(
      onDismissRequest = { comingSoon = null },
      containerColor = AsteraCard,
      titleContentColor = Color.White,
      textContentColor = AsteraTextSecondary,
      title = { Text(name) },
      text = { Text("Layanan ini segera hadir di ASTERA.") },
      confirmButton = { TextButton(onClick = { comingSoon = null }) { Text("Oke", color = AsteraAmber) } },
    )
  }
}
