package com.fytcan.radiocheck.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fytcan.radiocheck.data.Conn
import com.fytcan.radiocheck.data.RadioRepository
import com.fytcan.radiocheck.data.Report
import com.fytcan.radiocheck.data.StockRadio
import com.fytcan.radiocheck.service.WatchService
import com.fytcan.radiocheck.update.Updater
import com.fytcan.radiocore.Answer
import com.fytcan.radiocore.Checklist
import com.fytcan.radiocore.Freq
import com.fytcan.radiocore.RadioCodes
import com.fytcan.radiocore.VietnamPlan
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val Green = Color(0xFF2E7D32)
val Red = Color(0xFFC62828)
val Amber = Color(0xFFEF6C00)
val Grey = Color(0xFF757575)

@Composable
fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 14.dp, bottom = 4.dp))
}

@Composable
fun Pill(text: String, color: Color) {
    Text(text, color = Color.White, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.background(color, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 3.dp))
}

@Composable
fun Note(title: String, body: String, color: Color = Color(0xFFFFF3E0)) {
    Card(colors = CardDefaults.cardColors(containerColor = color), modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(title, fontWeight = FontWeight.Bold, color = Color(0xFF3E2723))
            if (body.isNotEmpty()) Text(body, color = Color(0xFF3E2723))
        }
    }
}

@Composable
fun Row2(label: String, value: String, mark: Pair<String, Color>? = null) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(0.4f), color = Grey)
        Text(value, Modifier.weight(0.6f), fontWeight = FontWeight.Medium)
        mark?.let { Pill(it.first, it.second) }
    }
}

@Composable
private fun Scroll(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) { content() }
}

// ---------------- Cập nhật ----------------

@Composable
fun UpdateBanner() {
    val ctx = LocalContext.current
    val st by Updater.state.collectAsState()
    when (val s = st) {
        is Updater.State.Available -> Row(Modifier.fillMaxWidth().background(Color(0xFFE3F2FD)).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Có bản mới ${s.info.versionName}", Modifier.weight(1f))
            Button(onClick = { Updater.install(ctx, s.info) }) { Text("Cập nhật") }
        }
        is Updater.State.Downloading -> LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth())
        is Updater.State.Error -> Text(s.message, color = Red, modifier = Modifier.padding(8.dp))
        else -> {}
    }
}

// ---------------- Trạng thái ----------------

@Composable
fun StatusScreen(goScan: () -> Unit) {
    val ctx = LocalContext.current
    val conn by RadioRepository.conn.collectAsState()
    val s by RadioRepository.state.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = System.currentTimeMillis() } }
    val stock = remember { StockRadio.installed(ctx) }

    Scroll {
        Note("App chỉ ĐỌC", "RadioCheck chỉ nghe thông tin radio từ màn hình, không đổi đài, không đổi cài đặt. " +
            "Muốn đổi đài/quét thì thao tác trên app radio gốc.", Color(0xFFE8F5E9))

        Section("Kết nối")
        val connColor = when (conn) { is Conn.Connected -> Green; is Conn.Failed -> Red; else -> Grey }
        Row2("com.syu.ms", Report.connText(conn), (if (conn is Conn.Connected) "OK" else "—") to connColor)
        Row2("App radio gốc", stock ?: "không thấy", (if (stock != null) "có" else "?") to (if (stock != null) Green else Amber))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { RadioRepository.reconnect() }) { Text("Kết nối lại") }
            OutlinedButton(onClick = {
                if (!StockRadio.open(ctx)) Toast.makeText(ctx, "Không mở được app radio gốc", Toast.LENGTH_LONG).show()
            }) { Text("Mở radio gốc") }
        }

        Section("Radio lúc này")
        Row2("Nguồn âm thanh", s.appId?.let { "$it" + if (s.radioIsSource == true) " (radio)" else " (không phải radio)" } ?: "chưa biết")
        Row2("Tần số", Freq.label(s.freqKhz) + if (s.searching) "  (đang dò…)" else "")
        Row2("Stereo", when (s.stereo) { true -> "Có"; false -> "Không"; null -> "—" },
            if (s.stereo == true) "sóng khá" to Green else null)
        Row2("RDS", listOfNotNull(s.rdsName, s.rdsText).joinToString(" · ").ifEmpty { "—" })
        Row2("LOC (chỉ đài mạnh)", s.loc?.let { if (it != 0) "Bật" else "Tắt" } ?: "—",
            if (s.loc != null && s.loc != 0) "nên tắt khi kiểm" to Amber else null)
        Row2("AIR_LINE (thô)", s.airLine?.joinToString() ?: "—")
        Row2("Số tin nhận", "${s.totalUpdates}" + (s.lastUpdateMs?.let { "  (mới nhất ${(now - it) / 1000}s trước)" } ?: ""))
        if (s.freqUpdates == 0 && conn is Conn.Connected) {
            Note("Chưa thấy tần số", "Bấm \"Mở radio gốc\" một lần để MCU gửi thông tin, rồi quay lại đây.")
        }

        Section("Cài đặt vùng (tự đọc)")
        val areaProblem = VietnamPlan.areaProblem(s.area)
        Row2("Vùng", s.area?.let(RadioCodes::areaName) ?: "chưa biết",
            s.area?.let { if (areaProblem == null) "hợp VN" to Green else "sai" to (if (it == 1) Amber else Red) })
        s.fmPlan.let { p ->
            val c = p?.let(VietnamPlan::check)
            Row2("Dải FM", p?.describe() ?: "chưa biết (chuyển sang FM trong radio gốc)",
                c?.let { if (it.ok) "OK" to Green else "sai" to Red })
            c?.problems?.forEach { Text("• $it", color = Red) }
        }
        s.amPlan.let { p ->
            val c = p?.let(VietnamPlan::check)
            Row2("Dải AM", p?.describe() ?: "chưa biết (chuyển sang AM trong radio gốc)",
                c?.let { if (it.ok) "OK" to Green else "lệch" to Amber })
            c?.problems?.forEach { Text("• $it", color = Amber) }
        }
        areaProblem?.let { Note("Vùng radio", it) }
        Row2("Đài đang nhớ", s.presetsKhz?.filter { it > 0 }?.joinToString { Freq.label(it).removeSuffix(" MHz") }?.ifEmpty { "—" } ?: "—")

        Button(onClick = goScan, modifier = Modifier.padding(top = 16.dp)) { Text("Tiếp: Quét đài ›") }
    }
}

// ---------------- Quét đài ----------------

@Composable
fun ScanScreen(goVerdict: () -> Unit) {
    val ctx = LocalContext.current
    val running by RadioRepository.scanRunning.collectAsState()
    val live by RadioRepository.scanLive.collectAsState()
    val last by RadioRepository.lastScan.collectAsState()
    val s by RadioRepository.state.collectAsState()
    var canOverlay by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    LaunchedEffect(Unit) { while (true) { canOverlay = Settings.canDrawOverlays(ctx); delay(1500) } }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}

    Scroll {
        Note("Cách làm", "1. Đỗ xe chỗ thoáng (không trong hầm), nổ máy hoặc bật ACC.\n" +
            "2. Bấm \"Bắt đầu quét\": app mở radio gốc và hiện bảng nổi màu xanh.\n" +
            "3. Trong radio gốc: chọn FM, bấm Quét tự động (AS / Search / Scan). Không có thì bấm nút Tìm đài ⏭ nhiều lần cho đi hết băng.\n" +
            "4. Tắt LOC (chỉ đài mạnh) nếu đang bật.\n" +
            "5. Quét xong bấm \"Xong\" trên bảng nổi.", Color(0xFFE3F2FD))
        if (!canOverlay) {
            Note("Nên cho phép hiện trên app khác", "Để thấy bảng nổi khi đang ở radio gốc. Không cho thì vẫn quét được, quay lại app bấm Dừng.")
            OutlinedButton(onClick = {
                ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
            }) { Text("Cho phép bảng nổi") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            if (!running) Button(onClick = {
                if (Build.VERSION.SDK_INT >= 33 &&
                    ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
                RadioRepository.startScan()
                WatchService.start(ctx)
                if (!StockRadio.open(ctx)) Toast.makeText(ctx, "Không mở được radio gốc: tự mở nó nhé", Toast.LENGTH_LONG).show()
            }) { Text("Bắt đầu quét") }
            else Button(onClick = { RadioRepository.stopScan(); WatchService.stop(ctx) }) { Text("Dừng / Xong") }
        }

        if (running) {
            Section("Đang ghi")
            Row2("Tần số", Freq.label(s.freqKhz) + if (s.searching) " (đang dò…)" else "")
            live?.let {
                Row2("Đài bắt được", "${it.stations}")
                Row2("Stereo ở", "${it.stereoKhz.size} tần số")
                Row2("Tần số đã đi qua", "${it.visitedCount}")
            }
        }

        last?.let { r ->
            Section("Kết quả lần quét gần nhất")
            val color = when { r.stations >= 6 -> Green; r.stations >= 3 -> Amber; else -> Red }
            Row2("Số đài", "${r.stations} (FM ${r.fmStations}, AM ${r.amStations})",
                (when { r.stations >= 6 -> "tốt"; r.stations >= 3 -> "yếu"; else -> "rất yếu" }) to color)
            Row2("Stereo", if (r.stereoKhz.isEmpty()) "không lần nào" else r.stereoKhz.joinToString { Freq.label(it).removeSuffix(" MHz") })
            Row2("MCU báo tần số", "${r.freqUpdates} lần", if (r.freqUpdates == 0) "không có!" to Red else null)
            Row2("MCU báo đang dò", if (r.searchSeen) "có" else "không thấy")
            Row2("Thời gian", "${r.durationMs / 1000} s")
            if (r.stationsKhz.isNotEmpty()) Text("Đài: " + r.stationsKhz.joinToString { Freq.label(it) })
            Text("Ở thành phố lớn thường bắt được trên 10 đài FM; tỉnh lẻ ít hơn. 0–2 đài là bất thường.",
                color = Grey, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
            Button(onClick = goVerdict, modifier = Modifier.padding(top = 12.dp)) { Text("Xem kết luận ›") }
        }
    }
}

// ---------------- Checklist ----------------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChecklistScreen(goVerdict: () -> Unit) {
    val answers by RadioRepository.answers.collectAsState()
    Scroll {
        Text("Trả lời những câu bạn kiểm được. Chưa kiểm thì để nguyên. Câu quan trọng nhất là phép thử dây 75 cm.",
            color = Grey)
        Checklist.items.groupBy { it.group }.forEach { (group, items) ->
            Section(group)
            items.forEach { item ->
                Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Column(Modifier.padding(12.dp)) {
                        Text(item.question, fontWeight = FontWeight.Medium)
                        Text(item.how, color = Grey, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(Answer.YES, Answer.NO, Answer.UNKNOWN).forEach { a ->
                                FilterChip(
                                    selected = (answers[item.id] ?: Answer.UNKNOWN) == a,
                                    onClick = { RadioRepository.setAnswer(item.id, a) },
                                    label = { Text(Report.answerText(a)) },
                                )
                            }
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
            Button(onClick = goVerdict) { Text("Xem kết luận ›") }
            OutlinedButton(onClick = { RadioRepository.clearAnswers() }) { Text("Xóa câu trả lời") }
        }
    }
}

// ---------------- Kết luận ----------------

@Composable
fun VerdictScreen() {
    val ctx = LocalContext.current
    // Đọc các flow để màn tự tính lại khi có dữ liệu mới.
    val conn by RadioRepository.conn.collectAsState()
    val st by RadioRepository.state.collectAsState()
    val scan by RadioRepository.lastScan.collectAsState()
    val answers by RadioRepository.answers.collectAsState()
    val v = remember(conn, st.area, st.fmPlan, st.amPlan, st.freqUpdates > 0, scan, answers) { RadioRepository.verdict() }

    Scroll {
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF263238)), modifier = Modifier.fillMaxWidth()) {
            Text(v.headline, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
        }
        v.findings.forEach { f ->
            val color = when { f.score >= 60 -> Red; f.score >= 30 -> Amber; else -> Grey }
            Card(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(f.cause.title, Modifier.weight(1f), fontWeight = FontWeight.Bold)
                        Pill("${f.level} ${f.score}", color)
                    }
                    f.reasons.forEach { Text("• $it") }
                    if (f.actions.isNotEmpty()) {
                        Text("Nên làm:", fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 4.dp))
                        f.actions.forEach { Text("→ $it") }
                    }
                }
            }
        }
        v.notes.forEach { Note("Ghi chú", it, Color(0xFFF5F5F5)) }
        Text("Kết luận là suy luận từ dữ liệu đọc được và câu trả lời của bạn, không phải đo cường độ sóng " +
            "(màn FYT không gửi cường độ sóng ra ngoài).", color = Grey, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        Button(onClick = {
            val msg = runCatching { "Đã lưu: " + RadioRepository.export() }.getOrElse { "Lưu lỗi: ${it.message}" }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }, modifier = Modifier.padding(top = 12.dp)) { Text("Lưu báo cáo + log vào Download") }
    }
}

// ---------------- Nhật ký ----------------

@Composable
fun LogScreen() {
    val log by RadioRepository.log.collectAsState()
    val fmt = remember { SimpleDateFormat("HH:mm:ss.SSS", Locale.US) }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Text("${log.size} tin gần nhất từ com.syu.ms (mới nhất ở trên)", color = Grey, modifier = Modifier.padding(vertical = 6.dp))
        LazyColumn {
            items(log.asReversed()) { e ->
                val strs = e.strs.filterNotNull().joinToString(" | ")
                Text("${fmt.format(Date(e.timeMs))}  ${e.module}:${e.code} ${RadioCodes.name(e.module, e.code)} = " +
                    e.ints.joinToString(" ") + (if (strs.isNotEmpty()) "  \"$strs\"" else ""),
                    fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(vertical = 1.dp))
            }
        }
    }
}
