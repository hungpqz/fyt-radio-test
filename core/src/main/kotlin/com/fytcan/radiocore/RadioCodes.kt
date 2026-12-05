package com.fytcan.radiocore

/**
 * Mã update của module radio (module 1) trong com.syu.ms.
 *
 * Nguồn thông tin (chỉ lấy dữ kiện, không chép mã):
 *  - FYT-Launcher-Mod (vasyl91): bảng hằng FinalRadio dịch ngược từ FYT, launcher nghe 0,1,2,20,23,21,13,26.
 *  - FytRadio (PimpinPumpkin): đã kiểm trên máy UIS7870 các mã 0,1,2,3,4,13,14,16,21,22.
 *  - Cả hai nói rõ: module radio KHÔNG gửi cường độ sóng. App đo gián tiếp (số đài, stereo).
 */
object RadioCodes {
    const val MODULE_MAIN = 0
    const val MODULE_RADIO = 1

    /** Module main, mã 0: app đang giữ nguồn âm thanh (1 hoặc 11 = radio). */
    const val MAIN_APP_ID = 0
    val APP_ID_RADIO = setOf(1, 11)

    const val U_BAND = 0
    const val U_FREQ = 1
    const val U_AREA = 2
    const val U_CHANNEL = 3
    const val U_CHANNEL_FREQ = 4
    const val U_PTY_ID = 5
    const val U_RDS_TEXT = 13
    const val U_RDS_CHANNEL_TEXT = 14
    const val U_RDS_ENABLE = 15
    const val U_EXTRA_FREQ_INFO = 16
    const val U_SENSITY_AM = 17
    const val U_SENSITY_FM = 18
    const val U_AUTO_SENSITY = 19
    const val U_SCAN = 20
    const val U_STEREO = 21
    const val U_SEARCH_STATE = 22
    const val U_LOC = 23
    const val U_SORT_TYPE = 24
    /** "AIR_LINE" (天线 = ăng-ten). Ý nghĩa chưa kiểm chứng: chỉ hiện giá trị thô. */
    const val U_AIR_LINE = 25
    const val U_PS_TEXT = 26

    /** FinalRadio.U_CNT_MAX: app nghe toàn bộ 0..99 để ghi log, kể cả mã chưa biết. */
    val ALL_RADIO_CODES = 0 until 100

    fun name(module: Int, code: Int): String = when (module) {
        MODULE_MAIN -> if (code == MAIN_APP_ID) "Nguồn âm thanh (app id)" else "main:$code"
        MODULE_RADIO -> when (code) {
            U_BAND -> "Băng tần"
            U_FREQ -> "Tần số"
            U_AREA -> "Vùng radio"
            U_CHANNEL -> "Đài nhớ đang chọn"
            U_CHANNEL_FREQ -> "Danh sách đài nhớ"
            U_PTY_ID -> "RDS PTY"
            U_RDS_TEXT -> "RDS chữ chạy"
            U_RDS_CHANNEL_TEXT -> "RDS tên đài"
            U_RDS_ENABLE -> "RDS bật"
            U_EXTRA_FREQ_INFO -> "Dải tần + bước dò"
            U_SENSITY_AM -> "Độ nhạy dò AM"
            U_SENSITY_FM -> "Độ nhạy dò FM"
            U_AUTO_SENSITY -> "Độ nhạy tự động"
            U_SCAN -> "Đang quét"
            U_STEREO -> "Stereo"
            U_SEARCH_STATE -> "Trạng thái dò"
            U_LOC -> "LOC (chỉ đài mạnh)"
            U_SORT_TYPE -> "Kiểu sắp xếp"
            U_AIR_LINE -> "Ăng-ten (AIR_LINE, chưa rõ)"
            U_PS_TEXT -> "RDS PS"
            else -> "radio:$code"
        }
        else -> "$module:$code"
    }

    /** Vùng radio theo FinalRadio (AREA_CHINA và AREA_EUROPE cùng = 2). */
    fun areaName(area: Int): String = when (area) {
        0 -> "Mỹ (USA)"
        1 -> "Mỹ Latinh"
        2 -> "Châu Âu / Trung Quốc"
        3 -> "Đông Âu (OIRT)"
        4 -> "Nhật Bản"
        else -> "không rõ ($area)"
    }
}

/** Một lần com.syu.ms gọi update(code, ints, flts, strs). */
data class RadioEvent(
    val module: Int,
    val code: Int,
    val ints: List<Int>,
    val strs: List<String?>,
    val timeMs: Long,
) {
    fun int0(): Int? = ints.firstOrNull()
    fun str0(): String? = strs.firstOrNull { !it.isNullOrBlank() }

    fun toLogLine(): String {
        val s = strs.filterNotNull().joinToString("|") { it.replace('\n', ' ') }
        return "$timeMs,$module,$code,${ints.joinToString(" ")},$s"
    }
}
