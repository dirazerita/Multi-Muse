// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
package id.vibetool.multimuse

import android.app.Activity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

/** Warna aksen yang bisa dipilih di menu Tema: nama, warna utama, warna kedua gradien. */
val ACCENTS = listOf(
    Triple("Ungu", Color(0xFF6C4DF6), Color(0xFF9A7CFF)),
    Triple("Biru", Color(0xFF2F6BFF), Color(0xFF5FA8FF)),
    Triple("Toska", Color(0xFF0E9F8A), Color(0xFF3CCFB4)),
    Triple("Merah muda", Color(0xFFD63A8A), Color(0xFFFF77B7)),
)

val Good = Color(0xFF1DB57F)
val Warn = Color(0xFFE59A12)
val Bad = Color(0xFFE5486A)

/** Palet tampilan yang dipakai semua layar. */
data class Palette(
    val dark: Boolean,
    val bgTop: Color,
    val bgBottom: Color,
    val card: Color,
    val cardAlt: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val accent2: Color,
    val accentSoft: Color,
    val border: Color,
    val shadow: Color,
)

fun palette(dark: Boolean, accentIndex: Int): Palette {
    val (_, a, a2) = ACCENTS[accentIndex.coerceIn(0, ACCENTS.size - 1)]
    return if (dark) {
        Palette(
            dark = true,
            bgTop = Color(0xFF15122A), bgBottom = Color(0xFF0E0F17),
            card = Color(0xFF1B1D2B), cardAlt = Color(0xFF242739),
            text = Color(0xFFECEAF6), muted = Color(0xFF9EA2BD),
            accent = a, accent2 = a2, accentSoft = a.copy(alpha = 0.22f),
            border = Color(0xFF2C2F45), shadow = Color.Black,
        )
    } else {
        Palette(
            dark = false,
            bgTop = Color(0xFFEDE6FF), bgBottom = Color(0xFFF8F6FF),
            card = Color.White, cardAlt = Color(0xFFF3F0FC),
            text = Color(0xFF1C1A2E), muted = Color(0xFF6E6A85),
            accent = a, accent2 = a2, accentSoft = a.copy(alpha = 0.12f),
            border = Color(0xFFE6E1F5), shadow = a.copy(alpha = 0.35f),
        )
    }
}

val LocalPal = staticCompositionLocalOf { palette(false, 0) }

@Composable
fun MultiMuseTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = when (settings.themeMode) {
        "dark" -> true
        "system" -> isSystemInDarkTheme()
        else -> false
    }
    val p = palette(dark, settings.accent)
    val scheme = if (dark) {
        darkColorScheme(
            primary = p.accent, secondary = p.accent2, background = p.bgBottom, surface = p.card,
            surfaceVariant = p.cardAlt, onSurface = p.text, onSurfaceVariant = p.muted, onBackground = p.text,
        )
    } else {
        lightColorScheme(
            primary = p.accent, secondary = p.accent2, background = p.bgBottom, surface = p.card,
            surfaceVariant = p.cardAlt, onSurface = p.text, onSurfaceVariant = p.muted, onBackground = p.text,
        )
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val c = WindowCompat.getInsetsController(window, view)
            c.isAppearanceLightStatusBars = !dark
            c.isAppearanceLightNavigationBars = !dark
        }
    }
    CompositionLocalProvider(LocalPal provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}

// ============================================================ komponen dasar

/** Latar gradien lembut di belakang semua layar. */
@Composable
fun AppBackground(content: @Composable BoxScope.() -> Unit) {
    val p = LocalPal.current
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.bgTop, p.bgBottom))), content = content)
}

/** Kartu putih membulat dengan bayangan halus. */
@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    radius: Dp = 18.dp,
    padding: Dp = 14.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(radius)
    var m = modifier
        .shadow(if (p.dark) 0.dp else 6.dp, shape, clip = false, ambientColor = p.shadow, spotColor = p.shadow)
        .clip(shape)
        .background(p.card)
        .border(if (selected) 2.dp else 1.dp, if (selected) p.accent else p.border, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(padding), content = content)
}

@Composable
fun SectionHeader(title: String, badge: String? = null, action: String? = null, onAction: (() -> Unit)? = null) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text, modifier = Modifier.weight(1f))
        if (badge != null) Pill(badge, Color.White, Brush.horizontalGradient(listOf(p.accent, p.accent2)))
        if (action != null && onAction != null) {
            Text(
                "$action →", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.accent,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onAction).padding(6.dp),
            )
        }
    }
}

/** Label kecil berbentuk kapsul. */
@Composable
fun Pill(text: String, fg: Color, bg: Brush) {
    Text(
        text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 9.dp, vertical = 3.dp),
    )
}

@Composable
fun Chip(text: String, color: Color) {
    Text(
        text, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = color, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Ubin menu: ikon dalam lingkaran lembut dan label di bawahnya. */
@Composable
fun ActionTile(label: String, modifier: Modifier = Modifier, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val p = LocalPal.current
    SoftCard(modifier, radius = 16.dp, padding = 10.dp, onClick = onClick) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(38.dp).clip(CircleShape).background(p.accentSoft), contentAlignment = Alignment.Center) { icon() }
            Spacer(Modifier.height(6.dp))
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.text, maxLines = 1)
        }
    }
}

/** Tombol lebar berwarna gradien. */
@Composable
fun GradientButton(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
    icon: (@Composable () -> Unit)? = null,
) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier
            .shadow(if (p.dark || !enabled) 0.dp else 8.dp, shape, ambientColor = p.shadow, spotColor = p.shadow)
            .clip(shape)
            .background(Brush.horizontalGradient(if (enabled) listOf(p.accent, p.accent2) else listOf(p.muted, p.muted)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Color.White.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) { icon() }
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f, fill = false)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
            if (subtitle != null) Text(subtitle, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp, maxLines = 1)
        }
    }
}

@Composable
fun StatusDot(color: Color, size: Dp = 8.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

// ================================================= ikon gambar sendiri

/** Mikrofon. */
@Composable
fun MicGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val sw = w * 0.1f
        drawRoundRect(color, Offset(w * 0.34f, h * 0.06f), Size(w * 0.32f, h * 0.52f), CornerRadius(w * 0.16f))
        drawArc(color, 0f, 180f, false, Offset(w * 0.2f, h * 0.22f), Size(w * 0.6f, h * 0.5f), style = Stroke(sw, cap = StrokeCap.Round))
        drawLine(color, Offset(w * 0.5f, h * 0.72f), Offset(w * 0.5f, h * 0.9f), sw, StrokeCap.Round)
        drawLine(color, Offset(w * 0.34f, h * 0.92f), Offset(w * 0.66f, h * 0.92f), sw, StrokeCap.Round)
    }
}

/** Diagram batang (Bandingkan). */
@Composable
fun BarsGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val bw = w * 0.2f
        listOf(0.55f, 0.85f, 0.4f).forEachIndexed { i, f ->
            val x = w * 0.12f + i * (bw + w * 0.1f)
            drawRoundRect(color, Offset(x, h * (0.95f - f)), Size(bw, h * f), CornerRadius(bw / 3))
        }
    }
}

/** Palet warna (Tema). */
@Composable
fun PaletteGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val r = w * 0.15f
        drawCircle(color, w * 0.46f, Offset(w / 2, w / 2), style = Stroke(w * 0.09f))
        drawCircle(color, r, Offset(w * 0.35f, w * 0.36f))
        drawCircle(color, r, Offset(w * 0.64f, w * 0.36f))
        drawCircle(color, r, Offset(w * 0.4f, w * 0.66f))
    }
}

/** Kotak arsip (Cadangan). */
@Composable
fun BoxGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val sw = w * 0.09f
        drawRoundRect(color, Offset(w * 0.1f, w * 0.14f), Size(w * 0.8f, w * 0.22f), CornerRadius(w * 0.05f))
        drawRoundRect(color, Offset(w * 0.16f, w * 0.4f), Size(w * 0.68f, w * 0.48f), CornerRadius(w * 0.06f), style = Stroke(sw))
        drawLine(color, Offset(w * 0.4f, w * 0.56f), Offset(w * 0.6f, w * 0.56f), sw, StrokeCap.Round)
    }
}

/** Gelombang suara (Bunyi). */
@Composable
fun WaveGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val sw = w * 0.1f
        listOf(0.3f, 0.6f, 0.9f, 0.6f, 0.3f).forEachIndexed { i, f ->
            val x = w * (0.14f + i * 0.18f)
            drawLine(color, Offset(x, w * (0.5f - f / 2.4f)), Offset(x, w * (0.5f + f / 2.4f)), sw, StrokeCap.Round)
        }
    }
}

/** Lapisan (Sesi terbuka). */
@Composable
fun LayersGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val sw = w * 0.09f
        drawRoundRect(color, Offset(w * 0.12f, w * 0.12f), Size(w * 0.56f, w * 0.44f), CornerRadius(w * 0.08f), style = Stroke(sw))
        drawRoundRect(color, Offset(w * 0.32f, w * 0.44f), Size(w * 0.56f, w * 0.44f), CornerRadius(w * 0.08f))
    }
}

/** Petir (Otomasi). */
@Composable
fun BoltGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val path = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.58f, w * 0.05f)
            lineTo(w * 0.2f, w * 0.56f)
            lineTo(w * 0.48f, w * 0.56f)
            lineTo(w * 0.4f, w * 0.95f)
            lineTo(w * 0.8f, w * 0.42f)
            lineTo(w * 0.52f, w * 0.42f)
            close()
        }
        drawPath(path, color)
    }
}

/** Sinyal (Tes koneksi). */
@Composable
fun SignalGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val sw = w * 0.09f
        drawCircle(color, w * 0.08f, Offset(w / 2, w * 0.8f))
        drawArc(color, 225f, 90f, false, Offset(w * 0.27f, w * 0.52f), Size(w * 0.46f, w * 0.46f), style = Stroke(sw, cap = StrokeCap.Round))
        drawArc(color, 225f, 90f, false, Offset(w * 0.08f, w * 0.33f), Size(w * 0.84f, w * 0.84f), style = Stroke(sw, cap = StrokeCap.Round))
    }
}

/** Ikon aplikasi sederhana: huruf M dalam kotak gradien. */
@Composable
fun AppMark(size: Dp = 40.dp) {
    val p = LocalPal.current
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(Brush.linearGradient(listOf(p.accent2, p.accent))),
        contentAlignment = Alignment.Center,
    ) {
        Text("M", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.5f).sp)
    }
}

/** Ilustrasi kartu ruang kerja: tumpukan kartu akun yang tersambung. */
@Composable
fun WorkspaceArt(size: Dp = 76.dp) {
    val p = LocalPal.current
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        drawCircle(p.accentSoft, w * 0.5f, Offset(w / 2, w / 2))
        drawRoundRect(p.accent2.copy(alpha = 0.55f), Offset(w * 0.2f, w * 0.18f), Size(w * 0.46f, w * 0.34f), CornerRadius(w * 0.08f))
        drawRoundRect(p.accent, Offset(w * 0.34f, w * 0.4f), Size(w * 0.46f, w * 0.34f), CornerRadius(w * 0.08f))
        drawCircle(Color.White, w * 0.06f, Offset(w * 0.46f, w * 0.57f))
        drawLine(Color.White, Offset(w * 0.56f, w * 0.53f), Offset(w * 0.72f, w * 0.53f), w * 0.04f, StrokeCap.Round)
        drawLine(Color.White, Offset(w * 0.56f, w * 0.62f), Offset(w * 0.67f, w * 0.62f), w * 0.04f, StrokeCap.Round)
        drawCircle(Good, w * 0.07f, Offset(w * 0.8f, w * 0.74f))
    }
}

@Composable
fun SpacerH(h: Dp) = Spacer(Modifier.height(h))

@Composable
fun SpacerW(w: Dp) = Spacer(Modifier.width(w))

/** Baris dengan jarak antar-elemen sama, untuk grid ubin. */
@Composable
fun TileRow(content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)
}
