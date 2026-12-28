// Multi-Muse untuk Android — Dibuat Oleh Harindra Darmawan · By Vibetool.Id
package id.vibetool.multimuse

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ConnLook(val color: Color, val title: String, val line: String)

@Composable
private fun connLook(): ConnLook {
    val p = LocalPal.current
    val a = ConnGate.active ?: return ConnLook(p.muted, "Langsung", "Tanpa koneksi tambahan. Akun tersambung langsung ke Muse.")
    val s = ConnGate.status
    return when (s.state) {
        "online" -> ConnLook(Good, "Tersambung lewat ${a.name}", (if (s.ip.isNotEmpty()) "IP keluar ${s.ip}" else "IP keluar belum terbaca") + (if (s.ms > 0) " · ${s.ms} ms" else ""))
        "starting", "connecting" -> ConnLook(Warn, "Menyambung ke ${a.name}…", "Halaman Muse menunggu sampai koneksi siap.")
        else -> ConnLook(
            Bad,
            if (s.state == "error") "${a.name} gagal dijalankan" else "${a.name} belum terhubung",
            s.message.ifEmpty { "Koneksi belum tersambung." } + " Halaman Muse tidak dimuat langsung selama koneksi ini dipakai.",
        )
    }
}

/** Baris ringkas status koneksi untuk Beranda dan halaman akun. */
@Composable
fun ConnStrip(onClick: () -> Unit) {
    val p = LocalPal.current
    val a = ConnGate.active
    val look = connLook()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.card).border(1.dp, p.border, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 10.dp)
            .semantics { contentDescription = "Buka Koneksi" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(look.color, 10.dp)
        SpacerW(10.dp)
        Column(Modifier.weight(1f)) {
            Text(
                if (a == null) "Koneksi: langsung" else "${connKindLabel(a.kind)} · ${a.name}",
                fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(if (a == null) "Ketuk untuk memakai VLESS, VMess, SSH, SOCKS5 atau HTTP" else look.line, fontSize = 11.5.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("›", fontSize = 20.sp, color = p.muted)
    }
}

@Composable
private fun ToggleChip(text: String, on: Boolean, desc: String? = null, onClick: () -> Unit) {
    val p = LocalPal.current
    val shape = RoundedCornerShape(50)
    Text(
        text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
        color = if (on) Color.White else p.text,
        modifier = Modifier.padding(end = 8.dp, bottom = 8.dp).clip(shape)
            .background(if (on) p.accent else p.card).border(1.dp, if (on) p.accent else p.border, shape)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)
            .then(if (desc != null) Modifier.semantics { contentDescription = desc } else Modifier),
    )
}

@Composable
private fun FlowNode(label: String, glyph: String, color: Color) {
    val p = LocalPal.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(horizontal = 2.dp)) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(p.accentSoft), contentAlignment = Alignment.Center) {
            Text(glyph, fontSize = 18.sp, color = color, fontWeight = FontWeight.Bold)
        }
        SpacerH(4.dp)
        Text(label, fontSize = 11.5.sp, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 2.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnScreen(app: AppController, onClose: () -> Unit) {
    val p = LocalPal.current
    BackHandler(onBack = onClose)
    val profiles = ConnGate.profiles
    val active = ConnGate.active
    val st = ConnGate.status
    val look = connLook()
    var mode by remember { mutableStateOf(active?.kind ?: "") }
    var focus by remember { mutableStateOf(active?.id) }
    var edit by remember { mutableStateOf<Pair<String, ConnProfile?>?>(null) }
    var confirmDel by remember { mutableStateOf<ConnProfile?>(null) }
    val shown = profiles.filter { mode.isEmpty() || it.kind == mode }
    val focused = shown.firstOrNull { it.id == focus } ?: shown.firstOrNull { it.id == ConnGate.activeId } ?: shown.firstOrNull()

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 28.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "‹", fontSize = 28.sp, color = p.text,
                    modifier = Modifier.clip(CircleShape).clickable(onClick = onClose).padding(horizontal = 10.dp).semantics { contentDescription = "Kembali" },
                )
                Column(Modifier.weight(1f)) {
                    Text("Koneksi", fontSize = 21.sp, fontWeight = FontWeight.ExtraBold, color = p.text)
                    Text("Satu jalur koneksi untuk semua akun.", fontSize = 12.5.sp, color = p.muted)
                }
            }
            ConnGate.loadError?.let { SpacerH(8.dp); Text(it, color = Warn, fontSize = 12.sp) }
            if (!ConnGate.proxySupported) {
                SpacerH(8.dp)
                Text("WebView di HP ini belum mendukung pengaturan proxy, jadi koneksi tidak bisa dipakai. Perbarui Android System WebView atau Chrome.", color = Bad, fontSize = 12.sp)
            }

            SectionHeader("Profil tersimpan")
            if (shown.isEmpty()) {
                Text(if (mode.isEmpty()) "Belum ada profil. Tambahkan di bawah." else "Belum ada profil ${connKindLabel(mode)}.", fontSize = 13.sp, color = p.muted)
            }
            FlowRow {
                shown.forEach { pr ->
                    ToggleChip(pr.name + if (pr.id == ConnGate.activeId) " ✓" else "", focused?.id == pr.id, desc = "Profil ${pr.name}") { focus = pr.id }
                }
            }
            focused?.let { pr ->
                SoftCard(Modifier.fillMaxWidth(), selected = pr.id == ConnGate.activeId, radius = 16.dp, padding = 12.dp) {
                    Text(pr.name, fontWeight = FontWeight.Bold, color = p.text, fontSize = 15.sp)
                    Text("${pr.summary} · ${pr.host}:${pr.port}", fontSize = 12.sp, color = p.muted)
                    if (pr.kind == "ssh" && pr.hostKey.isNotEmpty()) Text("Kunci server: ${pr.hostKey}", fontSize = 11.sp, color = p.muted, fontFamily = FontFamily.Monospace)
                    pr.notes.forEach { Text(it, fontSize = 11.5.sp, color = Warn) }
                    FlowRow {
                        if (pr.id != ConnGate.activeId) {
                            TextButton(
                                onClick = {
                                    ConnGate.setActive(pr.id) { app.reloadAll() }?.let { app.toast(it) }
                                },
                                modifier = Modifier.semantics { contentDescription = "Pakai profil" },
                            ) { Text("Pakai untuk semua akun", fontWeight = FontWeight.Bold) }
                        }
                        TextButton(onClick = { edit = pr.kind to pr }) { Text("Ubah") }
                        TextButton(onClick = { confirmDel = pr }) { Text("Hapus", color = Bad) }
                    }
                }
            }

            SectionHeader("Tambah profil")
            FlowRow {
                CONN_KINDS.forEach { (k, n) ->
                    ToggleChip("+ ${n.removePrefix("Proxy ").removePrefix("Tunnel ")}", false, desc = "Tambah $n") { edit = k to null }
                }
            }

            SpacerH(8.dp)
            SoftCard(Modifier.fillMaxWidth(), radius = 18.dp, padding = 14.dp) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    FlowNode("Perangkat ini", "▣", p.accent)
                    Box(Modifier.weight(1f).height(2.dp).background(if (active == null) p.border else look.color))
                    FlowNode(active?.let { connKindLabel(it.kind).removePrefix("Proxy ").removePrefix("Tunnel ") } ?: "Langsung", "≋", p.accent)
                    Box(Modifier.weight(1f).height(2.dp).background(if (active == null) p.border else look.color))
                    FlowNode("Muse", "↗", p.accent)
                }
            }
            SpacerH(10.dp)
            SoftCard(Modifier.fillMaxWidth(), radius = 16.dp, padding = 12.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(look.color, 10.dp)
                    SpacerW(8.dp)
                    Text(look.title, fontWeight = FontWeight.Bold, color = if (look.color == Bad) Bad else p.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                }
                SpacerH(2.dp)
                Text(look.line, fontSize = 12.sp, color = p.muted)
                if (active != null) {
                    Row {
                        TextButton(onClick = { ConnGate.check() }, modifier = Modifier.semantics { contentDescription = "Tes koneksi" }) { Text("Tes koneksi") }
                        TextButton(onClick = { ConnGate.setActive(null) { app.reloadAll() } }) { Text("Matikan") }
                    }
                }
            }
            st.alert?.let { al ->
                SpacerH(10.dp)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Warn.copy(alpha = 0.12f)).border(1.dp, Warn, RoundedCornerShape(16.dp)).padding(12.dp)) {
                    Text("Kunci server SSH berubah", fontWeight = FontWeight.Bold, color = p.text)
                    Text("Sejak terakhir tersambung, server memberi kunci yang berbeda. Bisa jadi server dipasang ulang, atau ada pihak lain di tengah jalan. Sambungan dihentikan sampai kamu memutuskan.", fontSize = 12.sp, color = p.muted)
                    Text("Lama: ${al.known}\nBaru: ${al.got}", fontSize = 11.sp, color = p.text, fontFamily = FontFamily.Monospace)
                    TextButton(onClick = { ConnGate.trustHostKey() }) { Text("Percayai kunci baru") }
                }
            }

            SectionHeader("Mode koneksi")
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                ToggleChip("Langsung", active == null && mode.isEmpty(), desc = "Mode Langsung") {
                    mode = ""
                    if (active != null) ConnGate.setActive(null) { app.reloadAll() }
                }
                CONN_KINDS.forEach { (k, n) -> ToggleChip(n, mode == k, desc = "Mode $n") { mode = k; focus = null } }
            }
            Text(
                "Selama koneksi dipakai, halaman Muse hanya dimuat lewat jalur ini. Bila jalurnya putus, halaman tidak dimuat langsung. Profil disimpan terenkripsi di HP ini dan tidak ikut cadangan.",
                fontSize = 11.5.sp, color = p.muted,
            )
        }
    }

    edit?.let { (kind, pr) -> ConnEditDialog(app, kind, pr) { saved -> edit = null; if (saved != null) { mode = kind; focus = saved } } }
    confirmDel?.let { pr ->
        AlertDialog(
            onDismissRequest = { confirmDel = null },
            title = { Text("Hapus profil ${pr.name}?") },
            text = { Text(if (pr.id == ConnGate.activeId) "Profil ini sedang dipakai. Setelah dihapus, akun kembali tersambung langsung." else "Profil koneksi ini akan dihapus.") },
            confirmButton = { Button(onClick = { val wasActive = pr.id == ConnGate.activeId; ConnGate.delete(pr.id); if (wasActive) app.reloadAll(); confirmDel = null }) { Text("Hapus") } },
            dismissButton = { TextButton(onClick = { confirmDel = null }) { Text("Batal") } },
        )
    }
}

@Composable
private fun ConnEditDialog(app: AppController, kind: String, pr: ConnProfile?, onDone: (String?) -> Unit) {
    val p = LocalPal.current
    val scope = rememberCoroutineScope()
    val isLink = kind == "vless" || kind == "vmess"
    var link by remember { mutableStateOf("") }
    var name by remember { mutableStateOf(pr?.name ?: "") }
    var host by remember { mutableStateOf(pr?.host ?: "") }
    var port by remember { mutableStateOf((pr?.port ?: mapOf("ssh" to 22, "socks" to 1080, "http" to 8080)[kind] ?: 0).toString()) }
    var user by remember { mutableStateOf(pr?.user ?: "") }
    var pass by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var pp by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val label = connKindLabel(kind)
    AlertDialog(
        onDismissRequest = { if (!busy) onDone(null) },
        title = { Text((if (pr == null) "Tambah " else "Ubah ") + label) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (isLink) {
                    OutlinedTextField(
                        link, { link = it.take(16 * 1024) }, label = { Text("Tautan $label") }, placeholder = { Text("$kind://…") },
                        minLines = 3, maxLines = 5, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Tautan" },
                    )
                    Text(
                        if (pr != null) "Kosongkan bila hanya mengganti nama. Tautan lama tidak ditampilkan karena berisi data rahasia."
                        else "Didukung: TCP (juga header HTTP), WebSocket, gRPC, HTTPUpgrade dan XHTTP, dengan TLS atau REALITY.",
                        fontSize = 12.sp, color = p.muted,
                    )
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text("Nama profil (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                } else {
                    OutlinedTextField(name, { name = it.take(60) }, label = { Text("Nama profil") }, placeholder = { Text("Contoh: VPS SG") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(host, { host = it.take(253) }, label = { Text("Alamat server") }, singleLine = true, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Alamat server" })
                    OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, label = { Text("Port") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(user, { user = it.take(255) }, label = { Text(if (kind == "ssh") "Nama pengguna" else "Nama pengguna (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Nama pengguna" })
                    OutlinedTextField(
                        pass, { pass = it.take(1024) }, label = { Text(if (kind == "ssh") "Kata sandi" else "Kata sandi (opsional)") },
                        placeholder = { if (pr?.hasPassword == true) Text("tetap yang lama") }, singleLine = true,
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Kata sandi" },
                    )
                    if (kind == "ssh") {
                        OutlinedTextField(
                            key, { key = it.take(16 * 1024) }, label = { Text("Kunci privat (opsional)") },
                            placeholder = { Text(if (pr?.hasKey == true) "tetap kunci yang lama" else "-----BEGIN OPENSSH PRIVATE KEY-----") },
                            minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(pp, { pp = it.take(1024) }, label = { Text("Frasa sandi kunci (bila ada)") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
                        Text(
                            if (pr?.hostKey?.isNotEmpty() == true) "Kunci server yang dipercaya: ${pr.hostKey}. Bila kunci server berubah, Multi-Muse berhenti dan bertanya dulu."
                            else "Kunci server dicatat saat pertama tersambung. Bila nanti berubah, Multi-Muse berhenti dan bertanya dulu.",
                            fontSize = 12.sp, color = p.muted,
                        )
                    }
                }
                error?.let { Text(it, color = Bad, fontSize = 13.sp) }
            }
        },
        confirmButton = {
            Button(
                enabled = !busy,
                onClick = save@{
                    error = null
                    if (isLink && link.isBlank() && pr == null) {
                        error = "Tempel tautannya dulu."
                        return@save
                    }
                    if (isLink && link.isNotBlank() && !link.trim().lowercase().startsWith("$kind://")) {
                        error = "Tautan ini bukan $kind://. Pilih jenis yang sesuai."
                        return@save
                    }
                    busy = true
                    scope.launch {
                        val err = withContext(Dispatchers.IO) {
                            if (isLink) ConnGate.addLink(link, name, pr?.id)
                            else ConnGate.saveManual(pr?.id, kind, name, host, port.toIntOrNull() ?: 0, user, pass, key, pp)
                        }
                        busy = false
                        if (err != null) {
                            error = err
                        } else {
                            val id = pr?.id ?: ConnGate.lastSavedId
                            onDone(id ?: "")
                        }
                    }
                },
                modifier = Modifier.semantics { contentDescription = "Simpan profil" },
            ) { Text(if (busy) "Memeriksa…" else "Simpan") }
        },
        dismissButton = { TextButton(onClick = { onDone(null) }, enabled = !busy) { Text("Batal") } },
    )
}
