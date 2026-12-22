// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package id.vibetool.multimuse

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Accent = Color(0xFF7C5CFF)
private val Teal = Color(0xFF00C2A8)
private val Warn = Color(0xFFFFB020)
private val Bad = Color(0xFFFF5C7A)

@Composable
fun MultiMuseTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) {
        darkColorScheme(
            primary = Accent, secondary = Teal,
            background = Color(0xFF0F1117), surface = Color(0xFF161925),
            surfaceVariant = Color(0xFF1D2131), onSurfaceVariant = Color(0xFF9AA1BD),
        )
    } else {
        lightColorScheme(primary = Color(0xFF5A3DF0), secondary = Color(0xFF00806F))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

fun parseColor(hex: String): Color =
    try {
        Color(android.graphics.Color.parseColor(hex))
    } catch (_: Exception) {
        Accent
    }

private val dateFmt get() = SimpleDateFormat("d MMM, HH:mm", Locale("id", "ID"))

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
    val s = (System.currentTimeMillis() - ms) / 1000
    return when {
        s < 60 -> "baru saja"
        s < 3600 -> "${s / 60} menit lalu"
        s < 86400 -> "${s / 3600} jam lalu"
        else -> dateFmt.format(Date(ms))
    }
}

fun levelColor(p: Int?): Color = when {
    p == null -> Teal
    p >= 90 -> Bad
    p >= 70 -> Warn
    else -> Teal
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
    val tok = tokenInfo(q)?.let { t -> (if (t.approx && t.left > 0) "±" else "") + (if (t.left > 0) fmtTokens(t.left) else "0") + " token" } ?: ""
    return listOf(q.planLabel, main, tok).filter { it.isNotEmpty() }.joinToString(" · ")
}

private val TokHigh = Color(0xFF3FD9C3)

/** Warna jumlah token dibanding akun lain: banyak, sedang, sedikit/habis. */
fun tokenColor(n: Double, max: Double): Color = when {
    n <= 0 -> Bad
    max <= 0 -> TokHigh
    n / max >= 0.5 -> TokHigh
    n / max >= 0.15 -> Warn
    else -> Bad
}

private fun copyText(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

// ====================================================================== layar

@Composable
fun MainScreen(app: AppController, onExport: () -> Unit, onImport: () -> Unit) {
    val drawer = rememberDrawerState(if (app.activeId == null) DrawerValue.Open else DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf<DialogState>(DialogState.None) }
    val ctx = LocalContext.current
    val active = app.active
    @Suppress("UNUSED_VARIABLE") val tick = app.tick

    BackHandler(enabled = drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(enabled = !drawer.isOpen && active != null) {
        val wv = active?.let { app.pool.get(it.id) }
        if (wv != null && wv.canGoBack()) wv.goBack() else (ctx as? MainActivity)?.moveTaskToBack(true)
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(modifier = Modifier.width(320.dp)) {
                DrawerContent(
                    app = app,
                    onPick = { id -> app.switchTo(id); scope.launch { drawer.close() } },
                    onDialog = { dialog = it },
                )
            }
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Filled.Menu, "Daftar akun") }
                    },
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).clip(CircleShape).background(active?.let { parseColor(it.color) } ?: Color.Gray))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(active?.label ?: "Multi-Muse", maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp)
                                Text(
                                    when {
                                        active == null -> "Pilih akun di panel kiri"
                                        isMuse(active.url) -> quotaSummary(active.quota)
                                        else -> hostOf(active.url)
                                    },
                                    maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    actions = {
                        if (active != null) {
                            IconButton(onClick = { app.reload() }) { Icon(Icons.Filled.Refresh, "Muat ulang") }
                            var menu by remember { mutableStateOf(false) }
                            Box {
                                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Lainnya") }
                                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                    DropdownMenuItem(text = { Text("Halaman awal") }, onClick = { menu = false; app.goHome() })
                                    if (isMuse(active.url)) {
                                        DropdownMenuItem(text = { Text("Segarkan kuota") }, onClick = { menu = false; app.refreshQuota(active.id) })
                                    }
                                    DropdownMenuItem(text = { Text("Buka di browser") }, onClick = {
                                        menu = false
                                        app.currentUrl()?.let { u -> if (u.startsWith("https://") || u.startsWith("http://")) app.pool.openExternal(u) }
                                    })
                                    DropdownMenuItem(text = { Text("Salin tautan halaman") }, onClick = {
                                        menu = false
                                        app.currentUrl()?.let { copyText(ctx, "Tautan", it); app.toast("Tautan disalin") }
                                    })
                                    DropdownMenuItem(text = { Text("Kartu teks") }, onClick = { menu = false; dialog = DialogState.Cards })
                                    DropdownMenuItem(text = { Text("Ubah akun") }, onClick = { menu = false; dialog = DialogState.EditAccount(active) })
                                }
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
                )
            },
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize().imePadding()) {
                if (active == null) {
                    Welcome(app.pool.profilesSupported) { dialog = DialogState.EditAccount(null) }
                } else {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { c -> FrameLayout(c) },
                        update = { fl ->
                            // Membaca tick membuat tampilan diperbarui saat WebView berganti.
                            if (app.tick >= 0) app.attach(fl)
                        },
                    )
                    if (app.pool.isLoading(active.id)) {
                        LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
                    }
                }
            }
        }
    }

    when (val d = dialog) {
        DialogState.None -> Unit
        is DialogState.EditAccount -> AccountDialog(app, d.acc) { dialog = DialogState.None }
        is DialogState.Confirm -> AlertDialog(
            onDismissRequest = { dialog = DialogState.None },
            title = { Text(d.title) },
            text = { Text(d.body) },
            confirmButton = {
                Button(onClick = { dialog = DialogState.None; d.onYes() }) { Text(d.yes) }
            },
            dismissButton = { TextButton(onClick = { dialog = DialogState.None }) { Text("Batal") } },
        )
        DialogState.Settings -> SettingsDialog(app, onExport, onImport, onAbout = { dialog = DialogState.About }) { dialog = DialogState.None }
        DialogState.About -> AboutDialog(app.pool.profilesSupported) { dialog = DialogState.None }
        DialogState.Cards -> CardsDialog(app, onEdit = { dialog = DialogState.EditCard(it) }) { dialog = DialogState.None }
        is DialogState.EditCard -> CardEditDialog(app, d.card) { dialog = DialogState.Cards }
    }
}

sealed interface DialogState {
    data object None : DialogState
    data class EditAccount(val acc: Account?) : DialogState
    data class Confirm(val title: String, val body: String, val yes: String, val onYes: () -> Unit) : DialogState
    data object Settings : DialogState
    data object About : DialogState
    data object Cards : DialogState
    data class EditCard(val card: Card?) : DialogState
}

@Composable
private fun Welcome(profiles: Boolean, onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(24.dp))
        Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(84.dp).clip(RoundedCornerShape(22.dp)))
        Spacer(Modifier.height(16.dp))
        Text("Selamat datang di Multi-Muse", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Satu aplikasi untuk banyak akun Meta Muse, juga ChatGPT, Gemini, Claude dan AI lain. Setiap akun punya sesi login sendiri.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("1. Tambah akun dan beri nama, misalnya “Kerja” atau “Pribadi”.")
                Text("2. Login lewat halaman resmi situsnya.")
                Text("3. Ganti akun dari panel kiri. Kuota akun Muse tampil di daftar.")
            }
        }
        if (!profiles) {
            Spacer(Modifier.height(12.dp))
            NoProfileNotice()
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onAdd) { Text("+ Tambah akun pertama") }
        Spacer(Modifier.height(16.dp))
        Text(
            "Semua data tersimpan di perangkat ini saja. Multi-Muse tidak mengirim data ke server mana pun.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
        Credit()
    }
}

@Composable
private fun NoProfileNotice() {
    Surface(shape = RoundedCornerShape(10.dp), color = Warn.copy(alpha = 0.15f)) {
        Text(
            "WebView di perangkat ini belum mendukung sesi terpisah, jadi semua akun memakai satu sesi login yang sama. " +
                "Perbarui “Android System WebView” atau Chrome di Play Store, lalu buka ulang Multi-Muse.",
            Modifier.padding(12.dp), fontSize = 13.sp,
        )
    }
}

@Composable
private fun Credit() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("Dibuat Oleh Harindra Darmawan", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("By Vibetool.Id", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ================================================================ panel akun

@Composable
private fun DrawerContent(app: AppController, onPick: (String) -> Unit, onDialog: (DialogState) -> Unit) {
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }
    @Suppress("UNUSED_VARIABLE") val tick = app.tick
    val groups = app.data.accounts.map { it.group }.filter { it.isNotEmpty() }.distinct().sorted()
    if (group.isNotEmpty() && group !in groups) group = ""
    val q = query.trim().lowercase()
    val sortMode = app.data.settings.sortMode
    val known = app.data.accounts.filter { isMuse(it.url) }.mapNotNull { tokenInfo(it.quota) }
    val maxTok = known.maxOfOrNull { it.left } ?: 0.0
    // Nomor tetap tiap akun = urutannya di daftar lengkap (juga saat dicari atau diurutkan).
    val numbers = sortedAccounts(app.data.accounts).withIndex().associate { (i, a) -> a.id to i + 1 }
    val list = sortByTokens(sortedAccounts(app.data.accounts), sortMode).filter { a ->
        (group.isEmpty() || a.group == group) &&
            (q.isEmpty() || a.label.lowercase().contains(q) || a.note.lowercase().contains(q) ||
                a.group.lowercase().contains(q) || siteName(a.url).lowercase().contains(q))
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(16.dp, 16.dp, 16.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.mipmap.ic_launcher), null, Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Multi-Muse", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Text("Banyak akun Muse & AI lain", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Button(onClick = { onDialog(DialogState.EditAccount(null)) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Icon(Icons.Filled.Add, null)
            Spacer(Modifier.width(6.dp))
            Text("Tambah akun")
        }
        if (app.data.accounts.size > 4) {
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Cari akun…") },
                modifier = Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 0.dp),
            )
        }
        if (groups.isNotEmpty()) {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item { FilterChip(selected = group.isEmpty(), onClick = { group = "" }, label = { Text("Semua") }) }
                items(groups) { g -> FilterChip(selected = g == group, onClick = { group = g }, label = { Text(g) }) }
            }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val total = app.data.accounts.size
            val count = when {
                total == 0 -> ""
                list.size == total -> " · $total akun"
                else -> " · ${list.size} dari $total akun"
            }
            Text("AKUN & KUOTA$count", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            TextButton(onClick = { app.refreshQuota(null) }) { Text("⟳ Segarkan kuota", fontSize = 12.sp) }
        }
        if (known.isNotEmpty()) {
            val total = known.sumOf { it.left }
            val empty = known.count { it.left <= 0 }
            val approx = known.any { it.approx }
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Total ${if (approx) "±" else ""}${fmtTokens(total)} token" + (if (empty > 0) " · $empty habis" else ""),
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                var sortMenu by remember { mutableStateOf(false) }
                Box {
                    TextButton(onClick = { sortMenu = true }) {
                        Text(SORT_MODES.firstOrNull { it.first == sortMode }?.second ?: "Urutan bawaan", fontSize = 12.sp)
                        Text(" ▾", fontSize = 12.sp)
                    }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        SORT_MODES.forEach { (m, label) ->
                            DropdownMenuItem(
                                text = { Text(if (m == sortMode) "✓ $label" else label) },
                                onClick = { sortMenu = false; app.setSortMode(m) },
                            )
                        }
                    }
                }
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp)) {
            if (list.isEmpty()) {
                item {
                    Text(
                        if (app.data.accounts.isEmpty()) "Belum ada akun. Tekan “Tambah akun” untuk mulai." else "Tidak ada akun yang cocok.",
                        Modifier.padding(12.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(list, key = { it.id }) { a ->
                AccountRow(
                    a = a,
                    active = a.id == app.activeId,
                    open = app.pool.isOpen(a.id),
                    refreshing = app.refreshing.contains(a.id),
                    maxTokens = maxTok,
                    number = numbers[a.id] ?: 0,
                    onClick = { onPick(a.id) },
                    onRefresh = { app.refreshQuota(a.id) },
                    onEdit = { onDialog(DialogState.EditAccount(a)) },
                    onClose = { app.pool.close(a.id); app.switchToNothingIf(a.id) },
                    onClear = {
                        onDialog(
                            DialogState.Confirm(
                                "Hapus data login?", "Cookie dan data situs untuk ${a.label} dihapus, lalu kamu perlu login lagi. Akun tetap ada di daftar.",
                                "Hapus data login",
                            ) { app.clearSession(a.id) },
                        )
                    },
                    onDelete = {
                        onDialog(
                            DialogState.Confirm(
                                "Hapus akun ${a.label}?", "Akun dihapus dari daftar beserta data login-nya di perangkat ini. Akun Muse-mu sendiri tidak terhapus.",
                                "Hapus",
                            ) { app.deleteAccount(a.id) },
                        )
                    },
                )
            }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onDialog(DialogState.Settings) }) { Icon(Icons.Filled.Settings, "Pengaturan") }
            IconButton(onClick = { onDialog(DialogState.Cards) }) { Icon(Icons.Filled.List, "Kartu teks") }
            IconButton(onClick = { onDialog(DialogState.About) }) { Icon(Icons.Filled.Info, "Tentang") }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 8.dp)) {
                Text("Dibuat Oleh Harindra Darmawan", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("By Vibetool.Id", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AccountRow(
    a: Account,
    active: Boolean,
    open: Boolean,
    refreshing: Boolean,
    maxTokens: Double,
    number: Int,
    onClick: () -> Unit,
    onRefresh: () -> Unit,
    onEdit: () -> Unit,
    onClose: () -> Unit,
    onClear: () -> Unit,
    onDelete: () -> Unit,
) {
    val bg = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).clip(RoundedCornerShape(10.dp)).background(bg)
            .clickable(onClick = onClick).padding(10.dp),
    ) {
        Box {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(parseColor(a.color)),
                contentAlignment = Alignment.Center,
            ) {
                Text(a.label.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.Bold)
            }
            if (number > 0) {
                Text(
                    "$number", fontSize = 9.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.TopStart).offset(x = (-4).dp, y = (-4).dp)
                        .clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surface)
                        .border(1.dp, MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(8.dp))
                        .padding(horizontal = 4.dp),
                )
            }
            if (open) {
                Box(
                    Modifier.align(Alignment.BottomEnd).size(10.dp).clip(CircleShape).background(Teal)
                        .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(a.label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (a.pinned) Text(" ★", color = Warn, fontSize = 12.sp)
            }
            val muse = isMuse(a.url)
            if (!muse || a.group.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 2.dp)) {
                    if (!muse) Badge(siteName(a.url), Teal)
                    if (a.group.isNotEmpty()) Badge(a.group, MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (a.note.isNotEmpty()) {
                Text(a.note, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (muse) {
                QuotaBlock(a.quota, refreshing, maxTokens, onRefresh)
            } else {
                Text(
                    (if (open) "Terbuka" else "Ketuk untuk membuka") + " · " + hostOf(a.url),
                    fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        var menu by remember { mutableStateOf(false) }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(32.dp)) { Icon(Icons.Filled.MoreVert, "Menu akun") }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("Buka") }, onClick = { menu = false; onClick() })
                if (isMuse(a.url)) DropdownMenuItem(text = { Text("Segarkan kuota") }, onClick = { menu = false; onRefresh() })
                DropdownMenuItem(text = { Text("Ubah") }, onClick = { menu = false; onEdit() })
                if (open) DropdownMenuItem(text = { Text("Tutup dari memori") }, onClick = { menu = false; onClose() })
                DropdownMenuItem(text = { Text("Hapus data login") }, onClick = { menu = false; onClear() })
                DropdownMenuItem(text = { Text("Hapus akun", color = Bad) }, onClick = { menu = false; onDelete() })
            }
        }
    }
}

@Composable
private fun Badge(text: String, color: Color) {
    Text(
        text, fontSize = 10.5.sp, color = color, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.14f)).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
private fun Bar(percent: Int?, color: Color) {
    Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        if (percent != null) {
            Box(Modifier.fillMaxWidth((percent.coerceIn(0, 100) / 100f).coerceAtLeast(0.02f)).height(6.dp).clip(RoundedCornerShape(4.dp)).background(color))
        }
    }
}

@Composable
private fun QuotaBlock(q: Quota?, refreshing: Boolean, maxTokens: Double, onRefresh: () -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (q == null || !q.hasData()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (msg, color) = when {
                    refreshing -> "Membaca kuota…" to muted
                    q?.status == "login" -> "Login dulu agar kuota bisa dibaca" to Warn
                    q?.status == "error" -> "Kuota gagal dibaca" to Bad
                    else -> "Kuota tampil setelah akun dibuka dan login" to muted
                }
                Text(msg, fontSize = 11.5.sp, color = color, modifier = Modifier.weight(1f))
                RefreshLink(refreshing, onRefresh)
            }
            if (q?.status == "error" && !refreshing) {
                Text("Penyebab: ${quotaErrorText(q.message)} Tekan ⟳ untuk mencoba lagi.", fontSize = 11.sp, color = Bad)
            }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(q.planLabel.ifEmpty { "Paket" }, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val v = when {
                q.unlimited -> "Tanpa batas"
                q.planUsedPercent != null -> "${q.planUsedPercent}%"
                else -> q.planValue
            }
            Text(v, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (q.depleted) Bad else levelColor(q.planUsedPercent))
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
                Box(Modifier.size(8.dp).clip(CircleShape).background(c))
                Spacer(Modifier.width(6.dp))
                Text(
                    (if (tok.approx && tok.left > 0) "±" else "") + (if (tok.left > 0) fmtTokens(tok.left) else "0"),
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = c,
                )
                Text(
                    " token tersisa" + (tok.total?.let { " dari ${fmtTokens(it)}" } ?: ""),
                    fontSize = 12.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            if (q.extraUsedPercent != null) Bar(q.extraUsedPercent, levelColor(q.extraUsedPercent))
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
    Text(
        if (refreshing) "…" else "⟳",
        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(5.dp)).clickable(enabled = !refreshing, onClick = onRefresh).padding(horizontal = 6.dp),
    )
}

// =================================================================== dialog

@Composable
private fun AccountDialog(app: AppController, acc: Account?, onDone: () -> Unit) {
    val editing = acc != null
    val presetOf: (String) -> String = { u -> SITES.firstOrNull { hostOf(it.second) == hostOf(u) }?.second ?: "custom" }
    var label by remember { mutableStateOf(acc?.label ?: "") }
    var note by remember { mutableStateOf(acc?.note ?: "") }
    var group by remember { mutableStateOf(acc?.group ?: "") }
    var site by remember { mutableStateOf(presetOf(acc?.url ?: DEFAULT_SITE)) }
    var customUrl by remember { mutableStateOf(if (acc != null && presetOf(acc.url) == "custom") acc.url else "") }
    var color by remember { mutableStateOf(acc?.color ?: COLORS[app.data.accounts.size % COLORS.size]) }
    var pinned by remember { mutableStateOf(acc?.pinned ?: false) }
    var error by remember { mutableStateOf<String?>(null) }
    var siteMenu by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (editing) "Ubah akun" else "Tambah akun") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!editing) {
                    Text("Setelah disimpan, halaman resmi situs itu terbuka. Login di sana seperti biasa.", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OutlinedTextField(label, { label = it.take(60) }, label = { Text("Nama akun") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Box {
                    OutlinedButton(onClick = { siteMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Situs: " + (SITES.firstOrNull { it.second == site }?.first ?: "Alamat lain"))
                    }
                    DropdownMenu(expanded = siteMenu, onDismissRequest = { siteMenu = false }) {
                        SITES.forEach { (n, u) -> DropdownMenuItem(text = { Text(n) }, onClick = { site = u; siteMenu = false }) }
                        DropdownMenuItem(text = { Text("Alamat lain…") }, onClick = { site = "custom"; siteMenu = false })
                    }
                }
                if (site == "custom") {
                    OutlinedTextField(customUrl, { customUrl = it.take(300) }, label = { Text("Alamat (https://…)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Text("Kuota hanya bisa ditampilkan untuk akun Muse.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(note, { note = it.take(200) }, label = { Text("Catatan (opsional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(group, { group = it.take(30) }, label = { Text("Grup (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    COLORS.forEach { c ->
                        Box(
                            Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(parseColor(c))
                                .border(if (c == color) 3.dp else 0.dp, MaterialTheme.colorScheme.onSurface, RoundedCornerShape(8.dp))
                                .clickable { color = c },
                        )
                    }
                }
                if (editing) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { pinned = !pinned }) {
                        Checkbox(pinned, { pinned = it })
                        Text("Sematkan di atas")
                    }
                }
                error?.let { Text(it, color = Bad, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            Button(onClick = {
                val url = if (site == "custom") customUrl else site
                error = if (acc == null) {
                    app.addAccount(label, note, color, url, group)
                } else {
                    app.updateAccount(acc.id, label, note, color, pinned, url, group)
                }
                if (error == null) onDone()
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Batal") } },
    )
}

@Composable
private fun SettingsDialog(app: AppController, onExport: () -> Unit, onImport: () -> Unit, onAbout: () -> Unit, onDone: () -> Unit) {
    val s = app.data.settings
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Pengaturan") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Perbarui kuota otomatis (akun Muse yang terbuka)", fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "Mati", 5 to "5 mnt", 10 to "10 mnt", 15 to "15 mnt", 30 to "30 mnt", 60 to "1 jam").forEach { (v, t) ->
                        FilterChip(selected = s.quotaMinutes == v, onClick = { app.setQuotaMinutes(v) }, label = { Text(t) })
                    }
                }
                Text("Akun yang tetap terbuka di memori", fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..5).forEach { n -> FilterChip(selected = s.maxWarm == n, onClick = { app.setMaxWarm(n) }, label = { Text("$n") }) }
                }
                Text(
                    "Akun lain ditutup otomatis untuk menghemat memori; login-nya tetap tersimpan.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                Text("Cadangan", fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onExport) { Text("Simpan") }
                    OutlinedButton(onClick = onImport) { Text("Pulihkan") }
                }
                Text(
                    "Berisi daftar akun, grup, catatan dan kartu teks. Data login tidak ikut. File yang sama bisa dibuka di Multi-Muse versi Windows dan web.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                HorizontalDivider()
                Text(
                    if (app.pool.profilesSupported) "Sesi terpisah per akun: aktif." else "Sesi terpisah per akun: tidak didukung WebView perangkat ini.",
                    fontSize = 13.sp,
                )
                TextButton(onClick = onAbout) { Text("Tentang Multi-Muse") }
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Selesai") } },
    )
}

@Composable
private fun AboutDialog(profiles: Boolean, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Multi-Muse ${BuildConfig.VERSION_NAME}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kelola banyak akun Meta Muse dan situs AI lain dalam satu aplikasi. Setiap akun punya sesi login sendiri.")
                if (!profiles) NoProfileNotice()
                Text(
                    "Login Google sering ditolak di dalam aplikasi seperti ini karena aturan keamanan Google. Jika itu terjadi, pakai cara login lain yang ditawarkan situsnya.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Sengaja tidak disertakan: rotasi akun otomatis saat kuota habis, persetujuan alat otomatis, proxy per akun, impor cookie dari browser dan pemalsuan identitas browser.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Terinspirasi dari muse-switcher (MIT, © 2026 muse-switcher contributors) dan ide-ide MuseDesk. Kode Multi-Muse ditulis sendiri.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                Credit()
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Tutup") } },
    )
}

@Composable
private fun CardsDialog(app: AppController, onEdit: (Card?) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Kartu teks") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Simpan teks yang sering dipakai. Ketuk Salin, lalu tempel di kolom chat.",
                    fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (app.data.cards.isEmpty()) Text("Belum ada kartu.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    app.data.cards.forEach { c ->
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Text(c.title, fontWeight = FontWeight.SemiBold)
                                Text(c.text, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row {
                                    TextButton(onClick = { copyText(ctx, c.title, c.text); app.toast("Teks disalin") }) { Text("Salin") }
                                    TextButton(onClick = { onEdit(c) }) { Text("Ubah") }
                                    TextButton(onClick = { app.deleteCard(c.id) }) { Text("Hapus", color = Bad) }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Tutup") } },
        dismissButton = { TextButton(onClick = { onEdit(null) }) { Text("+ Kartu baru") } },
    )
}

@Composable
private fun CardEditDialog(app: AppController, card: Card?, onDone: () -> Unit) {
    var title by remember { mutableStateOf(card?.title ?: "") }
    var text by remember { mutableStateOf(card?.text ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (card == null) "Kartu baru" else "Ubah kartu") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it.take(60) }, label = { Text("Judul") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(text, { text = it.take(8000) }, label = { Text("Isi") }, minLines = 5, maxLines = 10, modifier = Modifier.fillMaxWidth())
                error?.let { Text(it, color = Bad, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            Button(onClick = {
                error = app.saveCard(card?.id, title, text)
                if (error == null) onDone()
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Kembali") } },
    )
}
