package com.fytcan.radiocheck.data

import android.content.Context
import android.content.Intent
import android.os.Build
import com.fytcan.radiocore.Answer
import com.fytcan.radiocore.Checklist
import com.fytcan.radiocore.Freq
import com.fytcan.radiocore.RadioCodes
import com.fytcan.radiocore.RadioState
import com.fytcan.radiocore.ScanSummary
import com.fytcan.radiocore.Verdict

object Report {
    fun connText(c: Conn): String = when (c) {
        Conn.Idle -> "Chưa kết nối"
        Conn.Connecting -> "Đang kết nối com.syu.ms…"
        is Conn.Connected -> if (c.radioModule) "Đã kết nối, có module radio" else "Đã kết nối, KHÔNG có module radio"
        is Conn.Failed -> "Lỗi: ${c.why}"
    }

    fun build(s: RadioState, c: Conn, scan: ScanSummary?, answers: Map<String, Answer>, v: Verdict): String = buildString {
        appendLine("RadioCheck: báo cáo")
        appendLine("Máy: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
        appendLine("Kết nối: ${connText(c)}")
        appendLine()
        appendLine("== KẾT LUẬN ==")
        appendLine(v.headline)
        v.findings.forEach { f ->
            appendLine("- ${f.cause.title}: ${f.level} (${f.score})")
            f.reasons.forEach { appendLine("    vì: $it") }
            f.actions.forEach { appendLine("    nên: $it") }
        }
        v.notes.forEach { appendLine("* $it") }
        appendLine()
        appendLine("== TRẠNG THÁI ==")
        appendLine("Nguồn âm thanh (app id): ${s.appId ?: "—"}" + (if (s.radioIsSource == true) " (radio)" else ""))
        appendLine("Tần số: ${Freq.label(s.freqKhz)}  băng thô: ${s.bandRaw ?: "—"}")
        appendLine("Vùng: ${s.area?.let(RadioCodes::areaName) ?: "—"}")
        appendLine("Dải FM: ${s.fmPlan?.describe() ?: "—"}")
        appendLine("Dải AM: ${s.amPlan?.describe() ?: "—"}")
        appendLine("Stereo: ${s.stereo ?: "—"}  LOC: ${s.loc ?: "—"}  AIR_LINE: ${s.airLine ?: "—"}")
        appendLine("RDS: ${s.rdsName ?: "—"} / ${s.rdsText ?: "—"}")
        appendLine("Đài nhớ: ${s.presetsKhz?.joinToString { Freq.label(it) } ?: "—"}")
        appendLine("Số update: ${s.totalUpdates} (tần số: ${s.freqUpdates})")
        appendLine()
        appendLine("== QUÉT ĐÀI ==")
        appendLine(scan?.describe() ?: "Chưa quét")
        scan?.stationsKhz?.let { l -> if (l.isNotEmpty()) appendLine("Đài: " + l.joinToString { Freq.label(it) }) }
        appendLine()
        appendLine("== CHECKLIST ==")
        Checklist.items.forEach { appendLine("- ${it.question}: ${answerText(answers[it.id])}") }
    }

    fun answerText(a: Answer?): String = when (a) {
        Answer.YES -> "Có"
        Answer.NO -> "Không"
        else -> "Chưa kiểm"
    }
}

/** Mở app radio gốc của FYT (tên gói khác nhau theo đời máy). */
object StockRadio {
    val PACKAGES = listOf("com.syu.radio", "com.syu.carradio", "com.syu.radio2")

    fun installed(c: Context): String? = PACKAGES.firstOrNull { p ->
        runCatching { c.packageManager.getPackageInfo(p, 0) }.isSuccess
    }

    fun open(c: Context): Boolean {
        for (p in PACKAGES) {
            val i = c.packageManager.getLaunchIntentForPackage(p) ?: continue
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return true
        }
        return false
    }
}
