package com.astera.wallet.ui.screens.assistant

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.astera.wallet.ui.components.AsteraBackground
import com.astera.wallet.ui.components.AsteraTopBar
import com.astera.wallet.ui.theme.AsteraAmber
import com.astera.wallet.ui.theme.AsteraCard
import com.astera.wallet.ui.theme.AsteraCardBorder
import com.astera.wallet.ui.theme.AsteraFieldBg
import com.astera.wallet.ui.theme.AsteraSkyBlue
import com.astera.wallet.ui.theme.AsteraTextSecondary

/** Kerangka layar asisten: latar, top bar dengan tombol kembali, isi yang bisa digulir, dan area tombol bawah. */
@Composable
fun AssistantPage(
  title: String,
  onBack: () -> Unit,
  subtitle: String? = null,
  trailingAction: (@Composable () -> Unit)? = null,
  bottomBar: (@Composable ColumnScope.() -> Unit)? = null,
  content: @Composable ColumnScope.() -> Unit,
) {
  AsteraBackground {
    Column(
      modifier =
        Modifier
          .fillMaxSize()
          .windowInsetsPadding(WindowInsets.safeDrawing)
          .widthIn(max = 600.dp)
          .align(Alignment.TopCenter),
    ) {
      AsteraTopBar(title = title, subtitle = subtitle, onBack = onBack, trailingAction = trailingAction)
      Column(
        modifier =
          Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
      )
      if (bottomBar != null) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
          content = bottomBar,
        )
      }
    }
  }
}

/** Baris fitur dengan ikon, judul, keterangan, dan panah (kartu di C01, K01, V01). */
@Composable
fun FeatureRow(
  icon: ImageVector,
  title: String,
  subtitle: String,
  onClick: () -> Unit,
  locked: Boolean = false,
  iconTint: Color = AsteraSkyBlue,
  trailingText: String? = null,
) {
  val shape = RoundedCornerShape(16.dp)
  Surface(
    modifier = Modifier.fillMaxWidth().clip(shape).clickable(onClick = onClick),
    shape = shape,
    color = AsteraCard,
    border = BorderStroke(1.dp, AsteraCardBorder.copy(alpha = 0.45f)),
  ) {
    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(
        modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(AsteraFieldBg),
        contentAlignment = Alignment.Center,
      ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
      }
      Spacer(Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), color = Color.White)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = AsteraTextSecondary)
      }
      if (trailingText != null) {
        Text(
          trailingText,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
          color = AsteraAmber,
          modifier = Modifier.padding(end = 6.dp),
        )
      }
      Icon(
        imageVector = if (locked) Icons.Rounded.Lock else Icons.AutoMirrored.Rounded.KeyboardArrowRight,
        contentDescription = if (locked) "Khusus Astera Plus" else null,
        tint = if (locked) AsteraAmber else AsteraTextSecondary,
        modifier = Modifier.size(20.dp),
      )
    }
  }
}

@Composable
fun SectionTitle(text: String) {
  Text(
    text,
    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
    color = Color.White,
    modifier = Modifier.padding(top = 8.dp),
  )
}

/** Baris label-nilai di kartu ringkasan. */
@Composable
fun ValueRow(label: String, value: String, valueColor: Color = Color.White, bold: Boolean = false) {
  Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(label, style = MaterialTheme.typography.bodyMedium, color = AsteraTextSecondary, modifier = Modifier.weight(1f))
    Text(
      value,
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (bold) FontWeight.Bold else FontWeight.SemiBold),
      color = valueColor,
    )
  }
}

/** Tombol teks untuk aksi paling ringan (mis. "Batal"), sesuai catatan analisis UX. */
@Composable
fun QuietButton(text: String, onClick: () -> Unit) {
  TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth().height(48.dp)) {
    Text(text, color = AsteraTextSecondary, style = MaterialTheme.typography.titleSmall)
  }
}
