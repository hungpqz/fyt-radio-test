package com.fytcan.radiocore

enum class Answer { YES, NO, UNKNOWN }

/** Câu hỏi kiểm tra trên xe. id cố định để lưu câu trả lời. */
data class CheckItem(val id: String, val group: String, val question: String, val how: String)

object Checklist {
    const val HISS = "hiss"
    const val CLEAR = "clear"
    const val OTHER_SOUND = "other_sound"
    const val AREA_SET = "area_set"
    const val ADAPTER = "adapter"
    const val ANT_WIRE = "ant_wire"
    const val ANT_VOLT = "ant_volt"
    const val WIRE_TEST = "wire_test"
    const val MAST = "mast"
    const val NOISE = "noise"
    const val OPEN_SKY = "open_sky"

    val items = listOf(
        CheckItem(OTHER_SOUND, "Âm thanh",
            "Nghe nhạc Bluetooth/USB có tiếng bình thường không?",
            "Nếu nguồn khác cũng câm thì lỗi ở loa/ampli/âm lượng, không phải radio."),
        CheckItem(HISS, "Âm thanh",
            "Ở một tần số trống (không có đài), có nghe tiếng rè xè xè không?",
            "Mở radio gốc, chỉnh âm lượng khoảng 15–20, chuyển tới tần số không có đài. Có rè = chip radio và đường tiếng vẫn chạy."),
        CheckItem(CLEAR, "Âm thanh",
            "Có đài nào nghe rõ không?",
            "Ví dụ 91.0 (VOV Giao thông) ở Hà Nội/TP.HCM."),
        CheckItem(AREA_SET, "Cài đặt",
            "Vùng radio trong Cài đặt đã là Châu Âu (hoặc Trung Quốc/Châu Á) chưa?",
            "Cài đặt → Cài đặt nhà máy (mật khẩu hay gặp: 8888) → mục Radio / Vùng radio. Vị trí có thể khác theo firmware. App cũng tự đọc vùng ở màn Trạng thái."),
        CheckItem(ADAPTER, "Ăng-ten",
            "Giắc ăng-ten của xe đã cắm chắc vào lỗ ăng-ten của màn (qua giắc chuyển Hyundai đúng loại)?",
            "Rút màn ra xem: Grand i10 dùng đầu ăng-ten riêng của Hyundai/Kia, màn Android thường là đầu DIN hoặc Fakra, cần giắc chuyển. Cắm lỏng hoặc thiếu giắc chuyển là lỗi hay gặp."),
        CheckItem(ANT_WIRE, "Nguồn ăng-ten",
            "Dây ANT/REM (thường màu xanh dương) của màn đã nối vào dây nguồn của giắc chuyển ăng-ten chưa?",
            "Nếu ăng-ten xe có khuếch đại thì cần 12 V qua giắc chuyển. Nhiều thợ bỏ quên dây này."),
        CheckItem(ANT_VOLT, "Nguồn ăng-ten",
            "Đo dây ANT có khoảng 12 V khi đang bật radio không?",
            "Dùng đồng hồ: que đỏ vào dây ANT, que đen vào mát. Không có đồng hồ thì chọn Chưa kiểm."),
        CheckItem(WIRE_TEST, "Ăng-ten",
            "Thử bỏ ăng-ten xe, cắm một đoạn dây điện dài ~75 cm vào lỗ ăng-ten của màn: có bắt được đài mạnh không?",
            "Đây là phép thử quan trọng nhất: có đài = màn tốt, lỗi nằm ở ăng-ten/cáp/nguồn ăng-ten của xe. Không có đài nào = nghi màn."),
        CheckItem(MAST, "Ăng-ten",
            "Cột ăng-ten trên nóc còn nguyên và vặn chặt?",
            "Cột gãy, lỏng hoặc ren rỉ làm sóng yếu."),
        CheckItem(NOISE, "Nhiễu",
            "Rút sạc điện thoại/cam hành trình/đèn LED cắm tẩu ra thì radio đỡ rè hơn không?",
            "Có đỡ = nhiễu từ thiết bị đó (nhất là sạc rẻ tiền)."),
        CheckItem(OPEN_SKY, "Nhiễu",
            "Ở chỗ thoáng (không hầm, không nhà cao tầng) vẫn kém như cũ?",
            "Trong hầm/nhà xe radio luôn kém, đừng kết luận ở đó."),
    )
}

enum class Cause(val title: String) {
    SETTINGS("Cài đặt vùng radio"),
    ANTENNA("Ăng-ten, cáp hoặc giắc chuyển ăng-ten"),
    ANT_POWER("Nguồn 12 V cho ăng-ten (dây ANT/REM)"),
    SCREEN("Màn hình: phần radio (MCU/chip thu sóng)"),
    AUDIO("Đường tiếng: âm lượng, loa, ampli"),
    NOISE("Nhiễu từ thiết bị trong xe"),
}

data class Finding(val cause: Cause, val score: Int, val reasons: List<String>, val actions: List<String>) {
    val level: String get() = when {
        score >= 60 -> "Khả năng cao"
        score >= 30 -> "Có thể"
        else -> "Ít khả năng"
    }
}

data class DiagInput(
    /** null = chưa thử kết nối; false = không kết nối được com.syu.ms */
    val connected: Boolean?,
    val radioModule: Boolean,
    val state: RadioState,
    val scan: ScanSummary?,
    val answers: Map<String, Answer>,
)

data class Verdict(val headline: String, val findings: List<Finding>, val notes: List<String>)

object Diagnosis {
    fun run(i: DiagInput): Verdict {
        val score = HashMap<Cause, Int>()
        val why = HashMap<Cause, MutableList<String>>()
        val todo = HashMap<Cause, MutableList<String>>()
        val notes = ArrayList<String>()
        fun add(c: Cause, pts: Int, reason: String, action: String? = null) {
            score.merge(c, pts, Int::plus)
            why.getOrPut(c) { mutableListOf() } += reason
            if (action != null) todo.getOrPut(c) { mutableListOf() }.let { if (action !in it) it += action }
        }
        fun a(id: String) = i.answers[id] ?: Answer.UNKNOWN
        val s = i.state
        val scan = i.scan

        // 1) Đọc được radio từ máy không
        when {
            i.connected == false -> notes += "Không kết nối được com.syu.ms nên app không đọc được radio. Kết luận chỉ dựa vào checklist."
            i.connected == true && !i.radioModule -> notes += "Kết nối được com.syu.ms nhưng không có module radio. Máy này có thể không có radio MCU."
        }

        // 2) Cài đặt vùng / dải tần
        VietnamPlan.areaProblem(s.area)?.let {
            add(Cause.SETTINGS, if (s.area == 1) 25 else 70, it, "Đổi vùng radio sang Châu Âu (hoặc Trung Quốc/Châu Á) trong Cài đặt nhà máy, rồi quét lại.")
        }
        listOfNotNull(s.fmPlan, s.amPlan).forEach { p ->
            val c = VietnamPlan.check(p)
            if (!c.ok) add(Cause.SETTINGS, if (p.isFm) 60 else 15, c.problems.joinToString(" "),
                "Đổi vùng radio sang Châu Âu (hoặc Trung Quốc/Châu Á) trong Cài đặt nhà máy, rồi quét lại.")
        }
        if (a(Checklist.AREA_SET) == Answer.NO) add(Cause.SETTINGS, 30, "Bạn trả lời vùng radio chưa đúng.",
            "Đổi vùng radio sang Châu Âu (hoặc Trung Quốc/Châu Á).")

        // 3) MCU có báo tần số không
        if (i.connected == true && i.radioModule && scan != null && scan.freqUpdates == 0 && s.freqUpdates == 0) {
            add(Cause.SCREEN, 60, "Đã mở radio và quét nhưng MCU không gửi tần số nào.",
                "Khởi động lại màn (tắt máy xe 1 phút). Kiểm bản MCU trong Thông tin máy; cập nhật MCU đúng bản của nơi bán.")
            notes += "Nếu app radio gốc vẫn hiện tần số chạy mà app này không thấy gì, có thể firmware dùng mã khác: gửi file log cho Claude."
        }

        // 4) Kết quả quét
        if (scan != null && scan.freqUpdates > 0) {
            val n = scan.stations
            val strong = scan.strongFm
            when {
                n >= 6 || strong >= 3 -> {
                    notes += "Bắt sóng tốt: $n đài, stereo ở $strong đài FM. Ăng-ten và chip radio đang chạy."
                    if (a(Checklist.CLEAR) == Answer.NO || a(Checklist.HISS) == Answer.NO) {
                        add(Cause.AUDIO, 60, "Máy bắt được đài nhưng bạn không nghe rõ.",
                            "Kiểm âm lượng riêng của radio, chế độ tắt tiếng, EQ/Fader; thử nguồn Bluetooth để so.")
                    }
                }
                n in 3..5 -> {
                    add(Cause.ANT_POWER, 30, "Chỉ bắt được $n đài (sóng yếu).",
                        "Nối dây ANT/REM của màn vào dây nguồn của giắc chuyển ăng-ten.")
                    add(Cause.ANTENNA, 25, "Chỉ bắt được $n đài (sóng yếu).",
                        "Kiểm giắc chuyển ăng-ten và cột ăng-ten trên nóc.")
                    add(Cause.NOISE, 15, "Sóng yếu có thể do nhiễu.", "Rút các thiết bị cắm tẩu rồi quét lại.")
                }
                else -> {
                    val reason = if (n == 0) "Quét không bắt được đài nào." else "Quét chỉ bắt được $n đài."
                    if (scan.stereoKhz.isNotEmpty()) notes += "Có stereo ở ${scan.stereoKhz.size} tần số."
                    if (a(Checklist.HISS) == Answer.NO && a(Checklist.OTHER_SOUND) != Answer.NO) {
                        add(Cause.SCREEN, 45, "$reason Không nghe cả tiếng rè ở tần số trống: chip radio không ra tiếng.",
                            "Làm phép thử dây 75 cm; nếu vẫn câm hoàn toàn thì mang màn đi bảo hành.")
                        add(Cause.ANTENNA, 15, reason, "Kiểm giắc ăng-ten cắm vào màn.")
                    } else {
                        add(Cause.ANTENNA, 45, "$reason Chip radio vẫn chạy (có tần số" +
                            (if (a(Checklist.HISS) == Answer.YES) ", có tiếng rè" else "") + ") nhưng không có sóng vào.",
                            "Kiểm giắc ăng-ten cắm vào màn và giắc chuyển Hyundai.")
                        add(Cause.ANT_POWER, 35, reason,
                            "Nối dây ANT/REM của màn vào dây nguồn của giắc chuyển ăng-ten.")
                    }
                }
            }
        }

        // 5) Checklist
        if (a(Checklist.OTHER_SOUND) == Answer.NO) add(Cause.AUDIO, 70, "Nguồn khác (Bluetooth/USB) cũng không có tiếng.",
            "Kiểm loa, ampli, dây loa trong giắc nguồn, âm lượng tổng.")
        when (a(Checklist.WIRE_TEST)) {
            Answer.YES -> {
                add(Cause.ANTENNA, 40, "Dây 75 cm bắt được đài: phần radio của màn tốt.", "Thay/kiểm giắc chuyển và cáp ăng-ten của xe.")
                add(Cause.ANT_POWER, 25, "Dây 75 cm bắt được đài: nghi nguồn khuếch đại ăng-ten.", "Nối dây ANT/REM vào giắc chuyển có nguồn.")
                score[Cause.SCREEN] = (score[Cause.SCREEN] ?: 0) / 3
            }
            Answer.NO -> add(Cause.SCREEN, 50, "Cắm dây 75 cm thẳng vào màn vẫn không có đài nào.",
                "Kiểm lại vùng radio; nếu vùng đúng mà vẫn vậy thì mang màn đi bảo hành.")
            Answer.UNKNOWN -> {}
        }
        if (a(Checklist.ADAPTER) == Answer.NO) add(Cause.ANTENNA, 45, "Giắc ăng-ten chưa cắm chắc / thiếu giắc chuyển.",
            "Dùng giắc chuyển ăng-ten Hyundai → loại lỗ của màn (DIN hoặc Fakra).")
        if (a(Checklist.ANT_WIRE) == Answer.NO) add(Cause.ANT_POWER, 40, "Dây ANT/REM chưa nối.",
            "Nối dây ANT/REM (xanh dương) của màn vào dây nguồn của giắc chuyển.")
        if (a(Checklist.ANT_VOLT) == Answer.NO) add(Cause.ANT_POWER, 40, "Đo dây ANT không có 12 V khi bật radio.",
            "Kiểm cầu chì/giắc nguồn của màn; dây ANT có thể chỉ có điện khi đang ở radio.")
        if (a(Checklist.ANT_VOLT) == Answer.YES && a(Checklist.ANT_WIRE) == Answer.YES) {
            score[Cause.ANT_POWER] = (score[Cause.ANT_POWER] ?: 0) / 2
        }
        if (a(Checklist.MAST) == Answer.NO) add(Cause.ANTENNA, 35, "Cột ăng-ten hỏng hoặc lỏng.", "Vặn chặt hoặc thay cột ăng-ten.")
        if (a(Checklist.NOISE) == Answer.YES) add(Cause.NOISE, 60, "Rút thiết bị cắm tẩu thì đỡ rè.",
            "Thay sạc tẩu loại tốt, đi dây cam hành trình xa dây ăng-ten.")
        if (a(Checklist.OPEN_SKY) == Answer.NO) notes += "Ở chỗ thoáng thì tốt hơn: kiểm lại ở chỗ thoáng trước khi kết luận."

        if (scan == null) notes += "Chưa chạy bước Quét đài: kết luận mới dựa vào cài đặt và checklist."

        val findings = score.filterValues { it > 0 }.map { (c, v) ->
            Finding(c, v.coerceAtMost(100), why[c].orEmpty(), todo[c].orEmpty())
        }.sortedByDescending { it.score }
        val top = findings.firstOrNull()
        val headline = when {
            top == null && scan != null && scan.stations >= 6 -> "Radio bắt sóng tốt. Chưa thấy lỗi."
            top == null -> "Chưa đủ dữ liệu để kết luận."
            top.score >= 60 -> "Nhiều khả năng: ${top.cause.title}."
            else -> "Nghi: ${top.cause.title} (chưa chắc, làm thêm checklist)."
        }
        return Verdict(headline, findings, notes)
    }
}
