// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
@file:OptIn(ExperimentalLayoutApi::class)

package id.vibetool.multimuse

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private fun copy(ctx: Context, label: String, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
private fun Hint(text: String) = Text(text, fontSize = 12.sp, color = LocalPal.current.muted)

@Composable
private fun SwitchRow(title: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, color = LocalPal.current.text)
            Hint(sub)
        }
        Switch(on, onChange)
    }
}

// =============================================================== akun

@Composable
fun AccountDialog(app: AppController, acc: Account?, onDone: () -> Unit) {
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
    val groups = app.data.accounts.map { it.group }.filter { it.isNotEmpty() }.distinct().sorted()

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (editing) "Ubah akun" else "Tambah akun") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!editing) Hint("Setelah disimpan, halaman resmi situs itu terbuka. Login di sana seperti biasa.")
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
                Hint("Kuota hanya bisa ditampilkan untuk akun Muse.")
                OutlinedTextField(note, { note = it.take(200) }, label = { Text("Catatan (opsional)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(group, { group = it.take(30) }, label = { Text("Grup (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (groups.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groups.forEach { g -> FilterChip(selected = g == group, onClick = { group = g }, label = { Text(g) }) }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    COLORS.forEach { c ->
                        Box(
                            Modifier.size(30.dp).clip(RoundedCornerShape(8.dp)).background(parseColor(c))
                                .border(if (c == color) 3.dp else 0.dp, LocalPal.current.text, RoundedCornerShape(8.dp))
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

// ============================================================= prompt

@Composable
fun CardsDialog(app: AppController, onEdit: (Card?) -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val p = LocalPal.current
    val target = app.active ?: app.data.settings.lastActiveId?.let { app.account(it) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Prompt tersimpan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint(
                    if (target != null) "Sisipkan mengisi teks ke kolom chat ${target.label}. Kamu yang menekan kirim."
                    else "Simpan teks yang sering dipakai. Buka akun dulu agar bisa langsung menyisipkannya.",
                )
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (app.data.cards.isEmpty()) Text("Belum ada prompt.", color = p.muted)
                    app.data.cards.forEach { c ->
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.cardAlt).padding(10.dp)) {
                            Text(c.title, fontWeight = FontWeight.SemiBold, color = p.text)
                            Text(c.text, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, color = p.muted)
                            FlowRow {
                                if (target != null) {
                                    TextButton(onClick = { onDone(); app.insertInto(target.id, c.text) }) { Text("Sisipkan") }
                                }
                                TextButton(onClick = { copy(ctx, c.title, c.text); app.toast("Teks disalin") }) { Text("Salin") }
                                TextButton(onClick = { onEdit(c) }) { Text("Ubah") }
                                TextButton(onClick = { app.deleteCard(c.id) }) { Text("Hapus", color = Bad) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Tutup") } },
        dismissButton = { TextButton(onClick = { onEdit(null) }) { Text("+ Prompt baru") } },
    )
}

@Composable
fun CardEditDialog(app: AppController, card: Card?, onDone: () -> Unit) {
    var title by remember { mutableStateOf(card?.title ?: "") }
    var text by remember { mutableStateOf(card?.text ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (card == null) "Prompt baru" else "Ubah prompt") },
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

// ========================================================== tema, bunyi

@Composable
fun ThemeDialog(app: AppController, onDone: () -> Unit) {
    val s = app.data.settings
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Tema") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Mode", fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    THEME_MODES.forEach { (m, t) -> FilterChip(selected = s.themeMode == m, onClick = { app.setThemeMode(m) }, label = { Text(t) }) }
                }
                Text("Warna aksen", fontSize = 13.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ACCENTS.forEachIndexed { i, (name, a, a2) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { app.setAccent(i) }) {
                            Box(
                                Modifier.size(38.dp).clip(CircleShape)
                                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(a2, a)))
                                    .border(if (s.accent == i) 3.dp else 0.dp, LocalPal.current.text, CircleShape),
                            )
                            Text(name, fontSize = 11.sp)
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Selesai") } },
    )
}

@Composable
fun SoundDialog(app: AppController, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Bunyi") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SwitchRow("Bunyi pemberitahuan", "Dua bunyi saat token akun habis, satu bunyi saat kiriman atau tes koneksi selesai.", app.data.settings.sound) { app.setSound(it) }
                Hint("Bunyi hanya terdengar saat Multi-Muse terbuka. Volume mengikuti volume notifikasi HP.")
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Selesai") } },
    )
}

// ============================================================== otomasi

@Composable
fun AutomationDialog(app: AppController, onDone: () -> Unit) {
    val s = app.data.settings
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Otomasi") },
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
                Hint("Akun lain ditutup otomatis untuk menghemat memori; login-nya tetap tersimpan. Akun Keep-Alive tidak ikut ditutup.")
                HorizontalDivider()
                SwitchRow("Siapkan akun terakhir", "Saat Multi-Muse dibuka, akun terakhir dimuat di latar.", s.openLast) { app.setOpenLast(it) }
                HorizontalDivider()
                Text("Keep-Alive", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                Hint(
                    "Nyalakan dari menu ⋮ di kartu akun (paling banyak $MAX_KEEP_ALIVE akun). Akun itu tetap terbuka dan kuotanya ikut diperbarui " +
                        "selama Multi-Muse berjalan. Bila Android menutup aplikasi, Keep-Alive berhenti sampai aplikasi dibuka lagi.",
                )
                Hint("Sengaja tidak ada: pindah akun otomatis saat kuota habis dan persetujuan otomatis di halaman situs.")
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Selesai") } },
    )
}

// ================================================================ grup

@Composable
fun GroupsDialog(app: AppController, onPick: (String) -> Unit, onDone: () -> Unit) {
    val p = LocalPal.current
    val groups = app.data.accounts.groupBy { it.group }.filterKeys { it.isNotEmpty() }.toSortedMap()
    var editing by remember { mutableStateOf<String?>(null) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Grup akun") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint("Atur grup tiap akun lewat Ubah akun. Di sini kamu bisa melihat, mengganti nama atau menghapus grup.")
                if (groups.isEmpty()) Text("Belum ada grup.", color = p.muted)
                groups.forEach { (g, list) ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.cardAlt).padding(10.dp)) {
                        if (editing == g) {
                            OutlinedTextField(name, { name = it.take(30) }, label = { Text("Nama baru") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Row {
                                TextButton(onClick = { app.renameGroup(g, name); editing = null }) { Text("Simpan") }
                                TextButton(onClick = { editing = null }) { Text("Batal") }
                            }
                        } else {
                            Text(g, fontWeight = FontWeight.SemiBold, color = p.text)
                            Hint("${list.size} akun: " + list.joinToString(", ") { it.label })
                            FlowRow {
                                TextButton(onClick = { onPick(g) }) { Text("Tampilkan") }
                                TextButton(onClick = { editing = g; name = g }) { Text("Ganti nama") }
                                TextButton(onClick = { app.renameGroup(g, "") }) { Text("Hapus grup", color = Bad) }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Tutup") } },
    )
}

// ================================================================ sesi

@Composable
fun SessionsDialog(app: AppController, onDone: () -> Unit) {
    val p = LocalPal.current
    @Suppress("UNUSED_VARIABLE") val tick = app.tick
    val open = app.pool.openIds().mapNotNull { app.account(it) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Sesi terbuka") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Hint("Akun berikut sedang terbuka di memori. Menutupnya tidak menghapus login.")
                if (open.isEmpty()) Text("Tidak ada akun yang terbuka.", color = p.muted)
                open.forEach { a ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.cardAlt).padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusDot(if (a.id == app.activeId) Good else p.accent)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, color = p.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Hint(
                                listOfNotNull(
                                    if (a.id == app.activeId) "sedang dibuka" else null,
                                    if (a.keepAlive) "Keep-Alive" else null,
                                    if (app.pool.isLoading(a.id)) "memuat…" else null,
                                ).ifEmpty { listOf("di latar") }.joinToString(" · "),
                            )
                        }
                        TextButton(onClick = { app.closeAccount(a.id) }) { Text("Tutup") }
                    }
                }
                Hint("Batas akun terbuka: ${app.data.settings.maxWarm} (ubah di Otomasi). Akun Keep-Alive tidak dihitung.")
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Selesai") } },
        dismissButton = { TextButton(onClick = { app.closeOthers() }) { Text("Tutup lainnya") } },
    )
}

// ========================================================== kesehatan

@Composable
fun HealthDialog(app: AppController, onDone: () -> Unit) {
    val p = LocalPal.current
    val c = app.check
    val accounts = sortedAccounts(app.data.accounts)
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Kesehatan akun") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (c.running) {
                    val cur = c.currentId?.let { app.account(it)?.label } ?: ""
                    Text("Tes koneksi ${c.done + 1} dari ${c.total}: $cur", fontSize = 13.sp, color = p.text)
                    LinearProgressIndicator(progress = { if (c.total == 0) 0f else c.done / c.total.toFloat() }, modifier = Modifier.fillMaxWidth(), color = p.accent)
                } else {
                    Hint(
                        if (c.finishedMs > 0) "Tes koneksi terakhir selesai ${agoText(c.finishedMs)}."
                        else "Tes koneksi membuka tiap akun Muse satu per satu di latar, lalu membaca status login dan kuotanya.",
                    )
                }
                accounts.forEach { a ->
                    val st = connStatus(a, app.pool.isOpen(a.id), p.muted)
                    val q = a.quota
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.cardAlt).padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StatusDot(if (c.currentId == a.id) p.accent else st.color, 10.dp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(a.label, color = p.text, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(st.text, fontSize = 12.sp, color = st.color, maxLines = 2)
                            if (isMuse(a.url)) {
                                Hint(
                                    listOfNotNull(
                                        q?.takeIf { it.hasData() }?.planUsedPercent?.let { "paket $it%" },
                                        tokenInfo(q)?.let { tokenShort(it) + " token" },
                                        q?.takeIf { it.checkedMs > 0 }?.let { "dicek ${agoText(it.checkedMs)}" },
                                    ).ifEmpty { listOf("belum dicek") }.joinToString(" · "),
                                )
                                if (q?.status == "error") Text(quotaErrorText(q.message), fontSize = 11.5.sp, color = Bad)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (c.running) Button(onClick = { app.stopCheck() }) { Text("Hentikan") }
            else Button(onClick = { app.runCheck() }) { Text("Tes koneksi") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Tutup") } },
    )
}

// ============================================================ cadangan

@Composable
fun BackupDialog(onExport: () -> Unit, onImport: () -> Unit, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Cadangan") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Hint("Berisi daftar akun, grup, catatan dan prompt. Data login tidak ikut. File yang sama bisa dibuka di Multi-Muse versi Windows dan web.")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onDone(); onExport() }) { Text("Simpan") }
                    OutlinedButton(onClick = { onDone(); onImport() }) { Text("Pulihkan") }
                }
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Tutup") } },
    )
}

// =============================================================== tentang

@Composable
fun AboutDialog(profiles: Boolean, onDone: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Multi-Muse ${BuildConfig.VERSION_NAME}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Kelola banyak akun Meta Muse dan situs AI lain dalam satu aplikasi. Setiap akun punya sesi login sendiri.")
                if (!profiles) NoProfileNotice()
                Hint("Login Google sering ditolak di dalam aplikasi seperti ini karena aturan keamanan Google. Jika itu terjadi, pakai cara login lain yang ditawarkan situsnya.")
                Hint("Sengaja tidak disertakan: rotasi akun otomatis saat kuota habis, persetujuan alat otomatis, proxy per akun, impor cookie dari browser dan pemalsuan identitas browser.")
                Hint("Terinspirasi dari muse-switcher (MIT, © 2026 muse-switcher contributors) dan ide-ide MuseDesk. Kode Multi-Muse ditulis sendiri.")
                Spacer(Modifier.height(4.dp))
                Credit()
            }
        },
        confirmButton = { Button(onClick = onDone) { Text("Tutup") } },
    )
}
