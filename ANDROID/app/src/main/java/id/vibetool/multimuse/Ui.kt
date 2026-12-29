// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
@file:OptIn(ExperimentalLayoutApi::class)

package id.vibetool.multimuse

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun parseColor(hex: String): Color =
    try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        Color(0xFF7C5CFF)
    }

private val dateFmt get() = SimpleDateFormat("d MMM, HH:mm", Locale("id", "ID"))
private val dayFmt get() = SimpleDateFormat("EEE, d MMM", Locale("id", "ID"))

/** Penjelasan singkat dari pesan galat pembaca kuota (sama dengan versi Windows). */
fun quotaErrorText(msg: String): String {
    val m = msg.trim()
    return when {
        Regex("failed to fetch|networkerror|load failed|network|internet|ERR_", RegexOption.IGNORE_CASE).containsMatchIn(m) -> "koneksi ke Muse terputus."
        Regex("HTTP 5\\d\\d").containsMatchIn(m) -> "server Muse sedang bermasalah ($m)."
        m.contains("HTTP 409") -> "halaman akun ini sudah lama terbuka sehingga ditolak Muse (HTTP 409)."
        Regex("HTTP 4\\d\\d").containsMatchIn(m) -> "Muse menolak permintaan kuota ($m)."
        Regex("tidak ditemukan|kosong", RegexOption.IGNORE_CASE).containsMatchIn(m) -> "Muse tidak mengirim data kuota."
        Regex("server action|unexpected response|failed to find", RegexOption.IGNORE_CASE).containsMatchIn(m) -> "Muse baru diperbarui."
        m.startsWith("Waktu habis") -> "halaman Muse lambat menjawab."
        m.isEmpty() -> "sebabnya tidak diketahui."
        else -> if (m.endsWith(".")) m else "$m."
    }
}

fun agoText(ms: Long): String {
    if (ms <= 0) return "belum pernah"
    val s = (System.currentTimeMillis() - ms) / 1000
    return when {
        s < 60 -> "baru saja"
        s < 3600 -> "${s / 60} menit lalu"
        s < 86400 -> "${s / 3600} jam lalu"
        else -> dateFmt.format(Date(ms))
    }
}

fun levelColor(p: Int?): Color = when {
    p == null -> Good
    p >= 90 -> Bad
    p >= 70 -> Warn
    else -> Good
}

fun quotaSummary(q: Quota?): String {
    if (q == null || !q.hasData()) {
        return when (q?.status) {
            "login" -> "Perlu login"
            "error" -> "Kuota gagal dibaca"
            else -> "Kuota belum dibaca"
        }
    }
    val main = when {
        q.unlimited -> "Tanpa batas"
        q.planUsedPercent != null -> "${q.planUsedPercent}% terpakai"
        q.planValue.isNotEmpty() -> q.planValue
        else -> "Kuota terbaca"
    }
    val tok = tokenInfo(q)?.let { t -> tokenShort(t) + " token" } ?: ""
    return listOf(q.planLabel, main, tok).filter { it.isNotEmpty() }.joinToString(" · ")
}

fun tokenShort(t: TokenInfo): String = (if (t.approx && t.left > 0) "±" else "") + (if (t.left > 0) fmtTokens(t.left) else "0")

/** Warna jumlah token dibanding akun lain: banyak, sedang, sedikit/habis. */
fun tokenColor(n: Double, max: Double): Color = when {
    n <= 0 -> Bad
    max <= 0 -> Good
    n / max >= 0.5 -> Good
    n / max >= 0.15 -> Warn
    else -> Bad
}

/** Status sambungan sebuah akun, dari hasil baca kuota terakhir. */
data class ConnStatus(val text: String, val color: Color, val connected: Boolean)

fun connStatus(a: Account, open: Boolean, muted: Color): ConnStatus {
    if (!isMuse(a.url)) {
        return ConnStatus(if (open) "Terbuka · login tidak dicek otomatis" else "Login tidak dicek otomatis", muted, false)
    }
    val q = a.quota
    return when {
        q?.status == "login" -> ConnStatus("Perlu login — buka & masuk", Warn, false)
        q != null && q.hasData() && q.status == "error" -> ConnStatus("Terhubung · kuota gagal diperbarui", Warn, true)
        q != null && q.hasData() -> ConnStatus("Terhubung · sesi tersimpan", Good, true)
        q?.status == "error" -> ConnStatus("Kuota gagal dibaca", Bad, false)
        else -> ConnStatus("Belum dicek — buka & masuk", muted, false)
    }
}

private fun copyText(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

sealed interface DialogState {
    data object None : DialogState
    data class EditAccount(val acc: Account?) : DialogState
    data class Confirm(val title: String, val body: String, val yes: String, val onYes: () -> Unit) : DialogState
    data object About : DialogState
    data class Note(val acc: Account) : DialogState
    data object Cards : DialogState
    data class EditCard(val card: Card?) : DialogState
    data object Theme : DialogState
    data object Sound : DialogState
    data object Automation : DialogState
    data object Groups : DialogState
    data object Sessions : DialogState
    data object Health : DialogState
    data object Backup : DialogState
}

// ====================================================================== layar

@Composable
fun MainScreen(app: AppController, onExport: () -> Unit, onImport: () -> Unit) {
    var dialog by remember { mutableStateOf<DialogState>(DialogState.None) }
    var groupFilter by remember { mutableStateOf("") }
    // Posisi gulir daftar akun tetap sama setelah membuka akun lalu kembali.
    val accountsList = rememberLazyListState()
    @Suppress("UNUSED_VARIABLE") val tick = app.tick
    val ctx = LocalContext.current
    val active = app.active

    BackHandler(enabled = app.browsing) {
        val wv = active?.let { app.pool.get(it.id) }
        if (wv != null && wv.canGoBack()) wv.goBack() else app.closeBrowser()
    }
    BackHandler(enabled = !app.browsing && app.tab != Tab.Home) { app.openTab(Tab.Home) }

    val actions = UiActions(
        dialog = { dialog = it },
        filterGroup = { g -> groupFilter = g; app.openTab(Tab.Accounts) },
    )

    AppBackground {
        if (app.browsing && active != null) {
            BrowserScreen(app, active, actions, ctx)
        } else {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = { BottomNav(app.tab) { app.openTab(it) } },
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize().statusBarsPadding()) {
                    if (app.connOpen) ConnScreen(app) { app.connOpen = false } else when (app.tab) {
                        Tab.Home -> HomeScreen(app, actions)
                        Tab.Accounts -> AccountsScreen(app, actions, groupFilter, accountsList) { groupFilter = it }
                        Tab.Broadcast -> BroadcastScreen(app)
                        Tab.Compare -> CompareScreen(app)
                        Tab.More -> MoreScreen(app, actions)
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        DialogState.None -> Unit
        is DialogState.EditAccount -> AccountDialog(app, d.acc) { dialog = DialogState.None }
        is DialogState.Note -> NoteDialog(app, app.account(d.acc.id) ?: d.acc) { dialog = DialogState.None }
        is DialogState.Confirm -> AlertDialog(
            onDismissRequest = { dialog = DialogState.None },
            title = { Text(d.title) },
            text = { Text(d.body) },
            confirmButton = { Button(onClick = { dialog = DialogState.None; d.onYes() }) { Text(d.yes) } },
            dismissButton = { TextButton(onClick = { dialog = DialogState.None }) { Text("Batal") } },
        )
        DialogState.About -> AboutDialog(app.pool.profilesSupported) { dialog = DialogState.None }
        DialogState.Cards -> CardsDialog(app, onEdit = { dialog = DialogState.EditCard(it) }) { dialog = DialogState.None }
        is DialogState.EditCard -> CardEditDialog(app, d.card) { dialog = DialogState.Cards }
        DialogState.Theme -> ThemeDialog(app) { dialog = DialogState.None }
        DialogState.Sound -> SoundDialog(app) { dialog = DialogState.None }
        DialogState.Automation -> AutomationDialog(app) { dialog = DialogState.None }
        DialogState.Groups -> GroupsDialog(
            app,
            onPick = { g -> dialog = DialogState.None; actions.filterGroup(g) },
            onRenamed = { old, new -> if (groupFilter == old) groupFilter = new },
        ) { dialog = DialogState.None }
        DialogState.Sessions -> SessionsDialog(app) { dialog = DialogState.None }
        DialogState.Health -> HealthDialog(app) { dialog = DialogState.None }
        DialogState.Backup -> BackupDialog(onExport, onImport) { dialog = DialogState.None }
    }
}

/** Aksi yang dipakai bersama oleh layar-layar. */
class UiActions(val dialog: (DialogState) -> Unit, val filterGroup: (String) -> Unit)

// ============================================================ navigasi bawah

@Composable
private fun BottomNav(current: Tab, onPick: (Tab) -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth()
            .shadow(if (p.dark) 0.dp else 12.dp, shape, ambientColor = p.shadow, spotColor = p.shadow)
            .clip(shape).background(p.card).border(1.dp, p.border, shape).padding(6.dp),
    ) {
        Tab.entries.forEach { t ->
            val sel = t == current
            val color = if (sel) p.accent else p.muted
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (sel) p.accentSoft else Color.Transparent)
                    .clickable { onPick(t) }.padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (t) {
                    Tab.Home -> Icon(Icons.Filled.Home, null, tint = color, modifier = Modifier.size(22.dp))
                    Tab.Accounts -> Icon(Icons.Filled.Person, null, tint = color, modifier = Modifier.size(22.dp))
                    Tab.Broadcast -> Icon(Icons.AutoMirrored.Filled.Send, null, tint = color, modifier = Modifier.size(20.dp))
                    Tab.Compare -> BarsGlyph(color, 20.dp)
                    Tab.More -> Icon(Icons.Filled.MoreVert, null, tint = color, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.height(2.dp))
                Text(t.label, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = color, maxLines = 1)
            }
        }
    }
}

// ================================================================ beranda

@Composable
private fun HomeScreen(app: AppController, ui: UiActions) {
    val p = LocalPal.current
    val accounts = app.data.accounts
    val statuses = accounts.map { connStatus(it, app.pool.isOpen(it.id), p.muted) }
    val connected = statuses.count { it.connected }
    val needLogin = accounts.count { isMuse(it.url) && it.quota?.status == "login" }
    val keepAlive = accounts.count { it.keepAlive }
    val numbers = sortedAccounts(accounts).withIndex().associate { (i, a) -> a.id to i + 1 }
    val maxTok = accounts.filter { isMuse(it.url) }.mapNotNull { tokenInfo(it.quota)?.left }.maxOrNull() ?: 0.0
    val preview = sortedAccounts(accounts).sortedByDescending { it.lastUsedMs }.take(3)

    LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppMark(44.dp)
                SpacerW(12.dp)
                Column(Modifier.weight(1f)) {
                    Text("Multi-Muse", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = p.text)
                    Text("Semua akun Muse-mu, satu tempat", fontSize = 12.5.sp, color = p.muted)
                }
                Pill("v${BuildConfig.VERSION_NAME}", Color.White, Brush.horizontalGradient(listOf(p.accent, p.accent2)))
            }
            SpacerH(14.dp)
            SoftCard(Modifier.fillMaxWidth(), radius = 22.dp, padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Ruang Kerja Digitalmu", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = p.text)
                        SpacerH(4.dp)
                        Text("Ketuk akun untuk membuka chat-nya.", fontSize = 13.sp, color = p.muted)
                    }
                    WorkspaceArt(72.dp)
                }
                SpacerH(12.dp)
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.cardAlt).padding(vertical = 10.dp),
                ) {
                    Stat("${accounts.size}", "Total", p.text, Modifier.weight(1f))
                    Stat("$connected", "Terhubung", Good, Modifier.weight(1f))
                    Stat("$needLogin", "Perlu login", if (needLogin > 0) Warn else p.text, Modifier.weight(1f))
                    Stat(if (keepAlive > 0) "$keepAlive" else "Mati", "Keep-Alive", p.text, Modifier.weight(1f))
                }
            }
            SpacerH(10.dp)
            ConnStrip { app.connOpen = true }
        }

        item {
            SectionHeader("Aksi Cepat", action = "Kelola", onAction = { app.openTab(Tab.Accounts) })
            TileRow {
                ActionTile("Akun", Modifier.weight(1f), { app.openTab(Tab.Accounts) }) { Icon(Icons.Filled.Person, null, tint = p.accent, modifier = Modifier.size(20.dp)) }
                ActionTile("Suara", Modifier.weight(1f), { app.startVoice(null) }) { MicGlyph(p.accent) }
                ActionTile("Prompt", Modifier.weight(1f), { ui.dialog(DialogState.Cards) }) { Icon(Icons.Filled.Create, null, tint = p.accent, modifier = Modifier.size(19.dp)) }
            }
            TileRow {
                ActionTile("Tema", Modifier.weight(1f), { ui.dialog(DialogState.Theme) }) { PaletteGlyph(p.accent) }
                ActionTile("Bunyi", Modifier.weight(1f), { ui.dialog(DialogState.Sound) }) { WaveGlyph(p.accent) }
                ActionTile("Otomasi", Modifier.weight(1f), { ui.dialog(DialogState.Automation) }) { BoltGlyph(p.accent) }
            }
        }

        item {
            SectionHeader("Alat", badge = "Baru di v${BuildConfig.VERSION_NAME}")
            TileRow {
                ActionTile("Koneksi", Modifier.weight(1f), { app.connOpen = true }) { Icon(Icons.Filled.Lock, null, tint = p.accent, modifier = Modifier.size(19.dp)) }
                ActionTile("Grup", Modifier.weight(1f), { ui.dialog(DialogState.Groups) }) { Icon(Icons.AutoMirrored.Filled.List, null, tint = p.accent, modifier = Modifier.size(20.dp)) }
                ActionTile("Kirim", Modifier.weight(1f), { app.openTab(Tab.Broadcast) }) { Icon(Icons.AutoMirrored.Filled.Send, null, tint = p.accent, modifier = Modifier.size(18.dp)) }
                ActionTile("Bandingkan", Modifier.weight(1f), { app.openTab(Tab.Compare) }) { BarsGlyph(p.accent) }
            }
        }

        item {
            SectionHeader("Kesehatan & Sesi")
            TileRow {
                ActionTile("Kesehatan", Modifier.weight(1f), { ui.dialog(DialogState.Health) }) { Icon(Icons.Filled.Favorite, null, tint = p.accent, modifier = Modifier.size(18.dp)) }
                ActionTile("Sesi", Modifier.weight(1f), { ui.dialog(DialogState.Sessions) }) { LayersGlyph(p.accent) }
                ActionTile("Tes akun", Modifier.weight(1f), { app.runCheck(); ui.dialog(DialogState.Health) }) { SignalGlyph(p.accent) }
                ActionTile("Pengaturan", Modifier.weight(1f), { app.openTab(Tab.More) }) { Icon(Icons.Filled.Settings, null, tint = p.accent, modifier = Modifier.size(19.dp)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GradientButton(
                    "Segarkan kuota", "Semua akun Muse yang terbuka", Modifier.weight(1f),
                    onClick = { app.refreshQuota(null) },
                ) { Icon(Icons.Filled.Refresh, null, tint = Color.White, modifier = Modifier.size(18.dp)) }
                val last = app.data.settings.lastActiveId?.let { app.account(it) }
                GradientButton(
                    "Lanjutkan", last?.label ?: "Belum ada akun", Modifier.weight(1f), enabled = last != null,
                    onClick = { last?.let { app.open(it.id) } },
                ) { Icon(Icons.AutoMirrored.Filled.Send, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            }
        }

        item {
            Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Akunmu (${accounts.size})", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = p.text, modifier = Modifier.weight(1f))
                AddButton { ui.dialog(DialogState.EditAccount(null)) }
            }
        }
        if (accounts.isEmpty()) {
            item { EmptyAccounts(app.pool.profilesSupported) { ui.dialog(DialogState.EditAccount(null)) } }
        }
        items(preview, key = { it.id }) { a ->
            AccountCard(app, a, numbers[a.id] ?: 0, maxTok, ui)
        }
        if (accounts.size > preview.size) {
            item {
                TextButton(onClick = { app.openTab(Tab.Accounts) }, modifier = Modifier.fillMaxWidth()) {
                    Text("Lihat semua ${accounts.size} akun →", color = p.accent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        item {
            SpacerH(12.dp)
            Credit()
        }
    }
}

@Composable
private fun Stat(value: String, label: String, color: Color, modifier: Modifier) {
    val p = LocalPal.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = color, maxLines = 1)
        Text(label, fontSize = 11.sp, color = p.muted, maxLines = 1)
    }
}

@Composable
private fun AddButton(floating: Boolean = false, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.shadow(if (floating && !p.dark) 10.dp else 0.dp, RoundedCornerShape(50), ambientColor = p.shadow, spotColor = p.shadow)
            .clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(p.accent, p.accent2)))
            .clickable(onClick = onClick).semantics { contentDescription = "Tambah Akun" }
            .padding(horizontal = if (floating) 18.dp else 14.dp, vertical = if (floating) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Add, null, tint = Color.White, modifier = Modifier.size(16.dp))
        SpacerW(4.dp)
        Text("Tambah Akun", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun EmptyAccounts(profiles: Boolean, onAdd: () -> Unit) {
    val p = LocalPal.current
    SoftCard(Modifier.fillMaxWidth()) {
        Text("Belum ada akun", fontWeight = FontWeight.Bold, color = p.text)
        SpacerH(6.dp)
        Text("1. Tambah akun dan beri nama, misalnya “Kerja” atau “Pribadi”.", fontSize = 13.sp, color = p.muted)
        Text("2. Login lewat halaman resmi situsnya.", fontSize = 13.sp, color = p.muted)
        Text("3. Kuota dan sisa token akun Muse tampil di kartunya.", fontSize = 13.sp, color = p.muted)
        if (!profiles) {
            SpacerH(8.dp)
            NoProfileNotice()
        }
        SpacerH(10.dp)
        Button(onClick = onAdd) { Text("+ Tambah akun pertama") }
        SpacerH(6.dp)
        Text("Semua data tersimpan di perangkat ini saja.", fontSize = 12.sp, color = p.muted)
    }
}

@Composable
fun NoProfileNotice() {
    Text(
        "WebView di perangkat ini belum mendukung sesi terpisah, jadi semua akun memakai satu sesi login yang sama. " +
            "Perbarui “Android System WebView” atau Chrome di Play Store, lalu buka ulang Multi-Muse.",
        fontSize = 13.sp, color = LocalPal.current.text,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Warn.copy(alpha = 0.15f)).padding(12.dp),
    )
}

@Composable
fun Credit() {
    val p = LocalPal.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Dibuat Oleh Harindra Darmawan", fontSize = 12.sp, color = p.muted)
        Text("By Vibetool.Id", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
    }
}

// ================================================================== akun

@Composable
private fun AccountsScreen(
    app: AppController,
    ui: UiActions,
    group: String,
    listState: androidx.compose.foundation.lazy.LazyListState,
    setGroup: (String) -> Unit,
) {
    val p = LocalPal.current
    var query by remember { mutableStateOf("") }
    val all = app.data.accounts
    val groups = all.map { it.group }.filter { it.isNotEmpty() }.distinct().sorted()
    val g = if (group.isNotEmpty() && group !in groups) "" else group
    val q = query.trim().lowercase()
    val sortMode = app.data.settings.sortMode
    val known = all.filter { isMuse(it.url) }.mapNotNull { tokenInfo(it.quota) }
    val maxTok = known.maxOfOrNull { it.left } ?: 0.0
    // Nomor tetap tiap akun = urutannya di daftar lengkap (juga saat dicari atau diurutkan).
    val numbers = sortedAccounts(all).withIndex().associate { (i, a) -> a.id to i + 1 }
    val list = sortByTokens(sortedAccounts(all), sortMode).filter { a ->
        (g.isEmpty() || a.group == g) &&
            (q.isEmpty() || a.label.lowercase().contains(q) || a.note.lowercase().contains(q) ||
                a.group.lowercase().contains(q) || siteName(a.url).lowercase().contains(q))
    }

    val scope = rememberCoroutineScope()
    // Kembali ke atas saat saringan berubah, supaya hasil pencarian langsung terlihat.
    val toTop = { scope.launch { if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0) } }
    val headerHidden by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
    val canDown by remember { derivedStateOf { listState.canScrollForward } }
    val long = list.size >= 4

    Box(Modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        // Ruang kosong di bawah supaya kartu terakhir tidak tertutup tombol mengambang.
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, if (long) 150.dp else 24.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Akun & Kuota", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = p.text)
                    Text(
                        if (list.size == all.size) "${all.size} akun" else "${list.size} dari ${all.size} akun",
                        fontSize = 12.5.sp, color = p.muted,
                    )
                }
                AddButton { ui.dialog(DialogState.EditAccount(null)) }
            }
            SpacerH(12.dp)
            if (all.size > 4) {
                SearchField(query) { query = it; toTop() }
                SpacerH(10.dp)
            }
            if (all.isNotEmpty()) {
                // Bilah grup selalu tampil: ketuk nama grup untuk melihat akunnya saja.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        SegmentBar(
                            listOf("" to "Semua ${all.size}") + groups.map { gr -> gr to "$gr ${all.count { it.group == gr }}" },
                            g,
                        ) { setGroup(it); toTop() }
                    }
                    SpacerW(8.dp)
                    Text(
                        if (groups.isEmpty()) "+ Grup" else "⚙ Grup", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.accent, maxLines = 1,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(p.accentSoft).clickable { ui.dialog(DialogState.Groups) }
                            .semantics { contentDescription = "Kelola grup" }.padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
                SpacerH(8.dp)
            }
            if (known.isNotEmpty()) {
                val total = known.sumOf { it.left }
                val empty = known.count { it.left <= 0 }
                val approx = known.any { it.approx }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Total ${if (approx) "±" else ""}${fmtTokens(total)} token" + (if (empty > 0) " · $empty habis" else ""),
                        fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = p.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                    )
                    SortMenu(sortMode) { app.setSortMode(it); toTop() }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ketuk akun untuk membuka chat-nya.", fontSize = 12.sp, color = p.muted, modifier = Modifier.weight(1f))
                TextButton(onClick = { app.refreshQuota(null) }) { Text("⟳ Segarkan kuota", fontSize = 12.5.sp, color = p.accent) }
            }
            SpacerH(4.dp)
        }
        if (list.isEmpty()) {
            item {
                if (all.isEmpty()) {
                    EmptyAccounts(app.pool.profilesSupported) { ui.dialog(DialogState.EditAccount(null)) }
                } else {
                    Text("Tidak ada akun yang cocok.", Modifier.padding(12.dp), fontSize = 13.sp, color = p.muted)
                }
            }
        }
        items(list, key = { it.id }) { a ->
            AccountCard(app, a, numbers[a.id] ?: 0, maxTok, ui)
        }
    }

    // Tombol mengambang: ke atas, ke akun terakhir, dan Tambah Akun saat judul tergulir.
    Column(
        Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (long && headerHidden) {
            FloatPill("Ke atas", "Ke atas", up = true) { scope.launch { listState.animateScrollToItem(0) } }
        }
        if (long && canDown) {
            val lastNo = list.lastOrNull()?.let { numbers[it.id] }
            FloatPill(
                if (lastNo != null) "Akun terakhir #$lastNo" else "Akun terakhir", "Ke akun terakhir", up = false,
            ) { scope.launch { listState.animateScrollToItem(list.size) } }
        }
        if (headerHidden) {
            AddButton(floating = true) { ui.dialog(DialogState.EditAccount(null)) }
        }
    }
    }
}

/** Tombol kapsul mengambang dengan panah naik atau turun. */
@Composable
private fun FloatPill(label: String, desc: String, up: Boolean, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(50)
    Row(
        Modifier.shadow(if (p.dark) 0.dp else 8.dp, shape, ambientColor = p.shadow, spotColor = p.shadow)
            .clip(shape).background(p.card).border(1.dp, p.border, shape)
            .clickable(onClick = onClick).semantics { contentDescription = desc }
            .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (up) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null, tint = p.accent, modifier = Modifier.size(20.dp))
        SpacerW(4.dp)
        Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.accent)
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card).border(1.dp, p.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = p.muted, modifier = Modifier.size(18.dp))
        androidx.compose.foundation.text.BasicTextField(
            value = value, onValueChange = { onChange(it.take(60)) }, singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = p.text, fontSize = 14.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(p.accent),
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 12.dp),
            decorationBox = { inner ->
                if (value.isEmpty()) Text("Cari akun…", color = p.muted, fontSize = 14.sp)
                inner()
            },
        )
    }
}

/** Pilihan berbentuk kapsul dalam satu wadah putih, seperti tab. */
@Composable
private fun SegmentBar(options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(p.card).border(1.dp, p.border, RoundedCornerShape(50))
            .horizontalScroll(rememberScrollState()).padding(4.dp),
    ) {
        options.forEach { (key, label) ->
            val sel = key == selected
            Text(
                label, fontSize = 13.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                color = if (sel) Color.White else p.muted, maxLines = 1,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (sel) Brush.horizontalGradient(listOf(p.accent, p.accent2)) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent)))
                    .clickable { onPick(key) }.padding(horizontal = 16.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun SortMenu(mode: String, onPick: (String) -> Unit) {
    val p = LocalPal.current
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            Text((SORT_MODES.firstOrNull { it.first == mode }?.second ?: "Urutan bawaan") + " ▾", fontSize = 12.5.sp, color = p.accent)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            SORT_MODES.forEach { (m, label) ->
                DropdownMenuItem(text = { Text(if (m == mode) "✓ $label" else label) }, onClick = { open = false; onPick(m) })
            }
        }
    }
}

@Composable
private fun AccountCard(app: AppController, a: Account, number: Int, maxTokens: Double, ui: UiActions) {
    val p = LocalPal.current
    val active = a.id == app.activeId
    val open = app.pool.isOpen(a.id)
    val st = connStatus(a, open, p.muted)
    val muse = isMuse(a.url)
    SoftCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), selected = active, onClick = { app.open(a.id) }) {
        Row {
            Avatar(a, number, open)
            SpacerW(12.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        a.label, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = p.text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                    )
                    if (a.pinned) Text(" ★", color = Warn, fontSize = 13.sp)
                    SpacerW(6.dp)
                    when {
                        active -> Chip("Sedang dibuka", Good)
                        open -> Chip("Terbuka", p.accent)
                        else -> Chip("Tidak aktif", p.muted)
                    }
                }
                SpacerH(4.dp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Chip(siteName(a.url), p.accent)
                    if (a.group.isNotEmpty()) Chip(a.group, p.muted)
                }
                SpacerH(5.dp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(st.color, 7.dp)
                    SpacerW(5.dp)
                    Text(st.text, fontSize = 12.sp, color = st.color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(
                    "Terakhir dipakai: ${agoText(a.lastUsedMs)} · Keep-Alive: ${if (a.keepAlive) "Nyala" else "Mati"}",
                    fontSize = 11.5.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                AccountNote(a) { ui.dialog(DialogState.Note(a)) }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier.size(34.dp).clip(CircleShape).background(p.accentSoft).clickable { app.startVoice(a.id) },
                    contentAlignment = Alignment.Center,
                ) { MicGlyph(p.accent, 17.dp) }
                AccountMenu(app, a, open, ui)
            }
        }
        if (muse) QuotaBlock(a.quota, app.refreshing.contains(a.id), maxTokens) { app.refreshQuota(a.id) }
    }
}

/** Catatan akun di kartu: dua baris, ketuk untuk mengubah. Tanpa catatan: tombol kecil "+ Catatan". */
@Composable
private fun AccountNote(a: Account, onClick: () -> Unit) {
    val p = LocalPal.current
    if (a.note.isEmpty()) {
        Text(
            "+ Catatan", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = p.accent,
            modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick)
                .padding(horizontal = 6.dp, vertical = 3.dp).semantics { contentDescription = "Tulis catatan ${a.label}" },
        )
    } else {
        Row(
            Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(p.accentSoft)
                .clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 5.dp)
                .semantics { contentDescription = "Catatan ${a.label}" },
        ) {
            Text("📝", fontSize = 11.sp)
            SpacerW(5.dp)
            Text(a.note, fontSize = 12.5.sp, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun Avatar(a: Account, number: Int, open: Boolean) {
    val p = LocalPal.current
    Box {
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(listOf(parseColor(a.color), parseColor(a.color).copy(alpha = 0.7f)))),
            contentAlignment = Alignment.Center,
        ) {
            Text(a.label.take(2).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
        if (number > 0) {
            Text(
                "$number", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, color = p.text,
                modifier = Modifier.align(Alignment.TopStart).offset(x = (-5).dp, y = (-5).dp)
                    .clip(RoundedCornerShape(8.dp)).background(p.card)
                    .border(1.dp, p.border, RoundedCornerShape(8.dp)).padding(horizontal = 5.dp),
            )
        }
        if (open) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(x = 3.dp, y = 3.dp).size(13.dp).clip(CircleShape).background(Good)
                    .border(2.dp, p.card, CircleShape),
            )
        }
    }
}

@Composable
private fun AccountMenu(app: AppController, a: Account, open: Boolean, ui: UiActions) {
    var menu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }, modifier = Modifier.size(34.dp)) {
            Icon(Icons.Filled.MoreVert, "Menu akun", tint = LocalPal.current.muted)
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(text = { Text("Buka") }, onClick = { menu = false; app.open(a.id) })
            DropdownMenuItem(text = { Text("Dikte suara ke chat") }, onClick = { menu = false; app.startVoice(a.id) })
            if (isMuse(a.url)) DropdownMenuItem(text = { Text("Segarkan kuota") }, onClick = { menu = false; app.refreshQuota(a.id) })
            DropdownMenuItem(
                text = { Text(if (a.keepAlive) "Matikan Keep-Alive" else "Nyalakan Keep-Alive") },
                onClick = { menu = false; app.setKeepAlive(a.id, !a.keepAlive) },
            )
            DropdownMenuItem(text = { Text(if (a.note.isEmpty()) "Tulis catatan" else "Ubah catatan") }, onClick = { menu = false; ui.dialog(DialogState.Note(a)) })
            DropdownMenuItem(text = { Text("Ubah akun") }, onClick = { menu = false; ui.dialog(DialogState.EditAccount(a)) })
            if (open) DropdownMenuItem(text = { Text("Tutup dari memori") }, onClick = { menu = false; app.closeAccount(a.id) })
            DropdownMenuItem(text = { Text("Hapus data login") }, onClick = {
                menu = false
                ui.dialog(
                    DialogState.Confirm(
                        "Hapus data login?", "Cookie dan data situs untuk ${a.label} dihapus, lalu kamu perlu login lagi. Akun tetap ada di daftar.",
                        "Hapus data login",
                    ) { app.clearSession(a.id) },
                )
            })
            DropdownMenuItem(text = { Text("Hapus akun", color = Bad) }, onClick = {
                menu = false
                ui.dialog(
                    DialogState.Confirm(
                        "Hapus akun ${a.label}?", "Akun dihapus dari daftar beserta data login-nya di perangkat ini. Akun Muse-mu sendiri tidak terhapus.",
                        "Hapus",
                    ) { app.deleteAccount(a.id) },
                )
            })
        }
    }
}

@Composable
private fun Bar(percent: Int?, color: Color) {
    val p = LocalPal.current
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)).background(p.cardAlt)) {
        if (percent != null && percent > 0) {
            Box(Modifier.fillMaxWidth((percent.coerceIn(0, 100) / 100f).coerceAtLeast(0.02f)).height(6.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
    }
}

@Composable
private fun QuotaBlock(q: Quota?, refreshing: Boolean, maxTokens: Double, onRefresh: () -> Unit) {
    val p = LocalPal.current
    val muted = p.muted
    Column(
        Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.cardAlt).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (q == null || !q.hasData()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (msg, color) = when {
                    refreshing -> "Membaca kuota…" to muted
                    q?.status == "login" -> "Login dulu agar kuota bisa dibaca" to Warn
                    q?.status == "error" -> "Kuota gagal dibaca" to Bad
                    else -> "Kuota tampil setelah akun dibuka dan login" to muted
                }
                Text(msg, fontSize = 12.sp, color = color, modifier = Modifier.weight(1f))
                RefreshLink(refreshing, onRefresh)
            }
            if (q?.status == "error" && !refreshing) {
                Text("Penyebab: ${quotaErrorText(q.message)} Tekan ⟳ untuk mencoba lagi.", fontSize = 11.sp, color = Bad)
            }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(q.planLabel.ifEmpty { "Paket" }, fontSize = 12.5.sp, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val v = when {
                q.unlimited -> "Tanpa batas"
                q.planUsedPercent != null -> "${q.planUsedPercent}%"
                else -> q.planValue
            }
            Text(v, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = if (q.depleted) Bad else levelColor(q.planUsedPercent))
            RefreshLink(refreshing, onRefresh)
        }
        Bar(if (q.unlimited) 0 else q.planUsedPercent, if (q.depleted) Bad else levelColor(q.planUsedPercent))
        val sub = buildList {
            q.resetsAtMs?.let { add("Reset ${dateFmt.format(Date(it))}") } ?: q.planSubtext.takeIf { it.isNotEmpty() }?.let { add(it) }
            add(agoText(q.updatedMs))
            if (q.status == "login") add("perlu login ulang")
        }
        Text(sub.joinToString(" · "), fontSize = 11.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (q.status == "error" && !refreshing) {
            val hint = if (q.message.contains("HTTP 409")) "Tekan ⟳ untuk memuat ulang halamannya." else "Dicoba lagi otomatis, atau tekan ⟳."
            Text("Gagal diperbarui: ${quotaErrorText(q.message)} $hint", fontSize = 11.sp, color = Bad)
        }
        val tok = tokenInfo(q)
        if (tok != null) {
            val c = tokenColor(tok.left, maxTokens)
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                StatusDot(c, 8.dp)
                SpacerW(6.dp)
                Text(tokenShort(tok), fontSize = 13.5.sp, fontWeight = FontWeight.Bold, color = c)
                Text(
                    " token tersisa" + (tok.total?.let { " dari ${fmtTokens(it)}" } ?: ""),
                    fontSize = 12.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (q.extraUsedPercent != null && q.extraUsedPercent > 0) Bar(q.extraUsedPercent, levelColor(q.extraUsedPercent))
        } else if (q.extraLabel.isNotEmpty() || q.extraValue.isNotEmpty()) {
            Text(
                listOf(q.extraLabel, q.extraValue).filter { it.isNotEmpty() }.joinToString(": "),
                fontSize = 11.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RefreshLink(refreshing: Boolean, onRefresh: () -> Unit) {
    val p = LocalPal.current
    Text(
        if (refreshing) "…" else "⟳",
        fontSize = 15.sp, color = p.accent,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable(enabled = !refreshing, onClick = onRefresh).padding(horizontal = 8.dp),
    )
}

// ====================================================== halaman akun penuh

@Composable
private fun BrowserScreen(app: AppController, active: Account, ui: UiActions, ctx: Context) {
    val p = LocalPal.current
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(p.card).statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { app.closeBrowser() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Kembali ke daftar", tint = p.text) }
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(parseColor(active.color)),
                contentAlignment = Alignment.Center,
            ) { Text(active.label.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
            SpacerW(10.dp)
            Column(Modifier.weight(1f)) {
                Text(active.label, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    if (isMuse(active.url)) quotaSummary(active.quota) else hostOf(active.url),
                    fontSize = 11.5.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { app.startVoice(active.id) }) { MicGlyph(p.accent, 19.dp) }
            IconButton(onClick = { app.reload() }) { Icon(Icons.Filled.Refresh, "Muat ulang", tint = p.text) }
            var menu by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Lainnya", tint = p.text) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Halaman awal") }, onClick = { menu = false; app.goHome() })
                    if (isMuse(active.url)) {
                        DropdownMenuItem(text = { Text("Segarkan kuota") }, onClick = { menu = false; app.refreshQuota(active.id) })
                    }
                    DropdownMenuItem(text = { Text("Prompt tersimpan") }, onClick = { menu = false; ui.dialog(DialogState.Cards) })
                    DropdownMenuItem(text = { Text("Buka di browser") }, onClick = {
                        menu = false
                        app.currentUrl()?.let { u -> if (u.startsWith("https://") || u.startsWith("http://")) app.pool.openExternal(u) }
                    })
                    DropdownMenuItem(text = { Text("Salin tautan halaman") }, onClick = {
                        menu = false
                        app.currentUrl()?.let { copyText(ctx, "Tautan", it); app.toast("Tautan disalin") }
                    })
                    DropdownMenuItem(text = { Text("Ubah akun") }, onClick = { menu = false; ui.dialog(DialogState.EditAccount(active)) })
                }
            }
        }
        if (app.pool.isLoading(active.id)) LinearProgressIndicator(Modifier.fillMaxWidth(), color = p.accent)
        ConnGate.active?.let { c ->
            val st = ConnGate.status.state
            if (st != "online") {
                Text(
                    if (st == "starting" || st == "connecting") "Menyambung lewat ${c.name}… Halaman dimuat setelah koneksi siap."
                    else "Koneksi ${c.name} belum terhubung. Halaman Muse tidak dimuat langsung. Ketuk untuk memeriksa.",
                    fontSize = 12.sp, color = Color.White,
                    modifier = Modifier.fillMaxWidth().background(if (st == "starting" || st == "connecting") Warn else Bad)
                        .clickable { app.closeBrowser(); app.connOpen = true }.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxWidth().weight(1f).navigationBarsPadding().imePadding(),
            factory = { c -> FrameLayout(c) },
            update = { fl ->
                // Membaca tick membuat tampilan diperbarui saat WebView berganti.
                if (app.tick >= 0) app.attach(fl)
            },
        )
    }
}

// ================================================================== kirim

@Composable
private fun BroadcastScreen(app: AppController) {
    val p = LocalPal.current
    var text by remember { mutableStateOf("") }
    var send by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    val ctx = LocalContext.current
    val b = app.broadcast
    val accounts = sortedAccounts(app.data.accounts)
    val groups = accounts.map { it.group }.filter { it.isNotEmpty() }.distinct().sorted()

    LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp)) {
        item {
            Text("Kirim ke Banyak Akun", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = p.text)
            Text("Isi teks yang sama ke kolom chat beberapa akun sekaligus.", fontSize = 12.5.sp, color = p.muted)
            SpacerH(12.dp)
            SoftCard(Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    text, { text = it.take(8000) }, label = { Text("Teks") }, minLines = 4, maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (app.data.cards.isNotEmpty()) {
                    SpacerH(6.dp)
                    Text("Ambil dari prompt tersimpan:", fontSize = 12.sp, color = p.muted)
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        app.data.cards.take(20).forEach { c ->
                            Text(
                                c.title, fontSize = 12.sp, color = p.accent, maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(p.accentSoft).clickable { text = c.text }
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
                SpacerH(6.dp)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { send = !send }) {
                    Checkbox(send, { send = it })
                    Column {
                        Text("Kirim otomatis", fontSize = 14.sp, color = p.text)
                        Text("Bila tidak dicentang, teks hanya diisi dan kamu kirim sendiri.", fontSize = 11.5.sp, color = p.muted)
                    }
                }
            }
            SectionHeader("Pilih akun (${picked.size}/${AppController.MAX_BROADCAST})")
            if (groups.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    groups.forEach { g ->
                        Text(
                            "Pilih grup $g", fontSize = 12.sp, color = p.accent, maxLines = 1,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(p.accentSoft)
                                .clickable { picked = accounts.filter { it.group == g }.map { it.id }.take(AppController.MAX_BROADCAST).toSet() }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
        if (accounts.isEmpty()) {
            item { Text("Belum ada akun.", color = p.muted, fontSize = 13.sp) }
        }
        items(accounts, key = { it.id }) { a ->
            val on = a.id in picked
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).background(p.card)
                    .border(1.dp, if (on) p.accent else p.border, RoundedCornerShape(14.dp))
                    .clickable {
                        picked = when {
                            on -> picked - a.id
                            picked.size >= AppController.MAX_BROADCAST -> { app.toast("Paling banyak ${AppController.MAX_BROADCAST} akun sekali kirim."); picked }
                            else -> picked + a.id
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(on, null)
                Text(a.label, fontSize = 14.sp, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Chip(siteName(a.url), p.accent)
                SpacerW(6.dp)
            }
        }
        item {
            SpacerH(8.dp)
            if (b.running) {
                OutlinedButton(onClick = { app.stopBroadcast() }, modifier = Modifier.fillMaxWidth()) { Text("Hentikan") }
            } else {
                GradientButton(
                    if (send) "Isi dan kirim ke ${picked.size} akun" else "Isi ke ${picked.size} akun",
                    "Halaman tiap akun dibuka satu per satu",
                    Modifier.fillMaxWidth(), enabled = picked.isNotEmpty() && text.isNotBlank(),
                    onClick = { app.startBroadcast(accounts.filter { it.id in picked }.map { it.id }, text, send) },
                ) { Icon(Icons.AutoMirrored.Filled.Send, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
            }
            if (b.results.isNotEmpty()) {
                SectionHeader(if (b.running) "Sedang berjalan…" else "Hasil", action = if (b.running) null else "Bersihkan", onAction = { app.clearBroadcast() })
                SoftCard(Modifier.fillMaxWidth()) {
                    b.results.forEach { (id, res) ->
                        val acc = app.account(id)
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            StatusDot(
                                when {
                                    res.startsWith("Gagal") -> Bad
                                    res == "Terkirim" || res.startsWith("Terisi") -> Good
                                    else -> p.muted
                                },
                            )
                            SpacerW(8.dp)
                            Column(Modifier.weight(1f)) {
                                Text(acc?.label ?: "Akun", fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                Text(res, fontSize = 12.sp, color = p.muted)
                            }
                            if (acc != null && !b.running) TextButton(onClick = { app.open(acc.id) }) { Text("Buka", color = p.accent) }
                        }
                    }
                }
                SpacerH(6.dp)
                Text(
                    "Teks hanya diisi ke kolom ketik. Buka tiap akun untuk memeriksa lalu menekan kirim, kecuali kamu mencentang Kirim otomatis.",
                    fontSize = 11.5.sp, color = p.muted,
                )
            }
            if (text.isNotBlank()) {
                TextButton(onClick = { copyText(ctx, "Teks", text); app.toast("Teks disalin") }) { Text("Salin teks", color = p.accent) }
            }
        }
    }
}

// ============================================================= bandingkan

@Composable
private fun CompareScreen(app: AppController) {
    val p = LocalPal.current
    val muse = sortedAccounts(app.data.accounts).filter { isMuse(it.url) }
    val numbers = sortedAccounts(app.data.accounts).withIndex().associate { (i, a) -> a.id to i + 1 }
    val withTok = muse.map { it to tokenInfo(it.quota) }
    val ranked = withTok.filter { it.second != null }.sortedByDescending { it.second!!.left } + withTok.filter { it.second == null }
    val maxTok = withTok.mapNotNull { it.second?.left }.maxOrNull() ?: 0.0
    val total = withTok.mapNotNull { it.second?.left }.sum()
    val empty = withTok.count { (it.second?.left ?: 1.0) <= 0 }
    val plans = muse.mapNotNull { it.quota?.takeIf { q -> q.hasData() }?.planUsedPercent }
    val nextReset = muse.mapNotNull { it.quota?.resetsAtMs }.filter { it > System.currentTimeMillis() }.minOrNull()

    LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp)) {
        item {
            Text("Bandingkan Kuota", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = p.text)
            Text("Akun Muse diurutkan dari token terbanyak.", fontSize = 12.5.sp, color = p.muted)
            SpacerH(12.dp)
            SoftCard(Modifier.fillMaxWidth()) {
                Row {
                    Stat(if (total > 0) fmtTokens(total) else "0", "Total token", p.accent, Modifier.weight(1.4f))
                    Stat("$empty", "Token habis", if (empty > 0) Bad else p.text, Modifier.weight(1f))
                    Stat(if (plans.isEmpty()) "–" else "${plans.average().toInt()}%", "Rata-rata paket", p.text, Modifier.weight(1f))
                }
                if (nextReset != null) {
                    SpacerH(8.dp)
                    Text("Reset terdekat: ${dayFmt.format(Date(nextReset))}", fontSize = 12.sp, color = p.muted, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                }
            }
            SectionHeader("Peringkat")
        }
        if (muse.isEmpty()) {
            item { Text("Belum ada akun Muse.", color = p.muted, fontSize = 13.sp) }
        }
        items(ranked, key = { it.first.id }) { (a, tok) ->
            val q = a.quota
            SoftCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), padding = 12.dp, onClick = { app.open(a.id) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("#${numbers[a.id] ?: 0}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.muted, modifier = Modifier.width(34.dp))
                    Text(a.label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(
                        tok?.let { tokenShort(it) } ?: "–", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        color = tok?.let { tokenColor(it.left, maxTok) } ?: p.muted,
                    )
                }
                SpacerH(6.dp)
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(5.dp)).background(p.cardAlt)) {
                    if (tok != null && maxTok > 0) {
                        Box(
                            Modifier.fillMaxWidth((tok.left / maxTok).toFloat().coerceIn(0.02f, 1f)).height(8.dp)
                                .clip(RoundedCornerShape(5.dp)).background(Brush.horizontalGradient(listOf(p.accent, p.accent2))),
                        )
                    }
                }
                SpacerH(4.dp)
                Text(
                    listOfNotNull(
                        q?.takeIf { it.hasData() }?.planUsedPercent?.let { "Paket $it% terpakai" },
                        q?.resetsAtMs?.let { "reset ${dayFmt.format(Date(it))}" },
                        q?.takeIf { it.hasData() }?.let { "dicek ${agoText(it.updatedMs)}" } ?: "belum dicek",
                    ).joinToString(" · "),
                    fontSize = 11.5.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item {
            val others = app.data.accounts.size - muse.size
            if (others > 0) Text("$others akun situs lain tidak punya data kuota.", fontSize = 12.sp, color = p.muted)
        }
    }
}

// ================================================================ lainnya

@Composable
private fun MoreScreen(app: AppController, ui: UiActions) {
    val p = LocalPal.current
    val s = app.data.settings
    LazyColumn(contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 24.dp)) {
        item {
            Text("Lainnya", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = p.text)
            SpacerH(10.dp)
            SoftCard(Modifier.fillMaxWidth(), padding = 4.dp) {
                MenuRow(
                    "Koneksi",
                    ConnGate.active?.let { "${connKindLabel(it.kind)} · ${it.name}" } ?: "Langsung · VLESS, VMess, SSH, SOCKS5, HTTP",
                    { Icon(Icons.Filled.Lock, null, tint = p.accent, modifier = Modifier.size(18.dp)) },
                ) { app.connOpen = true }
                MenuRow("Prompt tersimpan", "${app.data.cards.size} prompt", { Icon(Icons.Filled.Create, null, tint = p.accent, modifier = Modifier.size(18.dp)) }) { ui.dialog(DialogState.Cards) }
                MenuRow("Grup akun", "Ganti nama atau saring per grup", { Icon(Icons.AutoMirrored.Filled.List, null, tint = p.accent, modifier = Modifier.size(19.dp)) }) { ui.dialog(DialogState.Groups) }
                MenuRow("Kesehatan akun", "Status login dan kuota semua akun", { Icon(Icons.Filled.Favorite, null, tint = p.accent, modifier = Modifier.size(17.dp)) }) { ui.dialog(DialogState.Health) }
                MenuRow("Sesi terbuka", "${app.pool.openIds().size} akun di memori", { LayersGlyph(p.accent) }) { ui.dialog(DialogState.Sessions) }
            }
            SectionHeader("Pengaturan")
            SoftCard(Modifier.fillMaxWidth(), padding = 4.dp) {
                MenuRow("Tema", THEME_MODES.firstOrNull { it.first == s.themeMode }?.second + " · " + ACCENTS[s.accent].first, { PaletteGlyph(p.accent) }) { ui.dialog(DialogState.Theme) }
                MenuRow("Bunyi", if (s.sound) "Nyala" else "Mati", { WaveGlyph(p.accent) }) { ui.dialog(DialogState.Sound) }
                MenuRow(
                    "Otomasi",
                    (if (s.quotaMinutes == 0) "Kuota manual" else "Kuota tiap ${s.quotaMinutes} mnt") + " · ${s.maxWarm} akun terbuka",
                    { BoltGlyph(p.accent) },
                ) { ui.dialog(DialogState.Automation) }
                MenuRow("Cadangan", "Simpan atau pulihkan daftar akun", { BoxGlyph(p.accent) }) { ui.dialog(DialogState.Backup) }
                MenuRow("Tentang Multi-Muse", "Versi ${BuildConfig.VERSION_NAME}", { Icon(Icons.Filled.Info, null, tint = p.accent, modifier = Modifier.size(19.dp)) }) { ui.dialog(DialogState.About) }
            }
            SpacerH(10.dp)
            Text(
                if (app.pool.profilesSupported) "Sesi terpisah per akun: aktif." else "Sesi terpisah per akun: tidak didukung WebView perangkat ini.",
                fontSize = 12.sp, color = p.muted,
            )
            SpacerH(16.dp)
            Credit()
        }
    }
}

@Composable
private fun MenuRow(title: String, subtitle: String, icon: @Composable () -> Unit, onClick: () -> Unit) {
    val p = LocalPal.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(CircleShape).background(p.accentSoft), contentAlignment = Alignment.Center) { icon() }
        SpacerW(12.dp)
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, color = p.text)
            Text(subtitle, fontSize = 12.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("›", fontSize = 20.sp, color = p.muted)
    }
}
