package com.fytcan.radiocore

/**
 * Đổi tần số MCU gửi ra sang kHz.
 *
 * Firmware khác nhau mã hóa FM khác nhau (theo FytRadio, đã kiểm trên máy thật):
 *  - kiểu PX5/PX6: FM theo kHz (87500..108000)
 *  - kiểu UNISOC (UIS7862/7870): FM theo đơn vị 10 kHz (8750..10800)
 *  - AM luôn là kHz (522..1720)
 */
object Freq {
    fun toKhz(raw: Int): Int? = when {
        raw >= 50_000 -> raw              // FM, kHz
        raw > 5_000 -> raw * 10           // FM, 10 kHz
        raw in 100..5_000 -> raw          // AM, kHz
        else -> null
    }

    fun isFm(khz: Int) = khz >= 50_000

    /** "FM 91.00 MHz" / "AM 675 kHz". */
    fun label(khz: Int?): String {
        if (khz == null) return "—"
        return if (isFm(khz)) {
            val mhz100 = khz / 10
            "FM %d.%02d MHz".format(mhz100 / 100, mhz100 % 100)
        } else "AM $khz kHz"
    }

    fun mhz(khz: Int): String = "%.1f".format(java.util.Locale.US, khz / 1000.0)
}

/** Dải tần của băng đang chọn, từ mã 16 (EXTRA_FREQ_INFO = [min, max, bước, số bước]). */
data class BandPlan(val isFm: Boolean, val minKhz: Int, val maxKhz: Int, val stepKhz: Int) {
    fun reachable(khz: Int): Boolean =
        khz in minKhz..maxKhz && stepKhz > 0 && (khz - minKhz) % stepKhz == 0

    fun describe(): String =
        if (isFm) "FM ${Freq.mhz(minKhz)}–${Freq.mhz(maxKhz)} MHz, bước ${stepKhz} kHz"
        else "AM $minKhz–$maxKhz kHz, bước $stepKhz kHz"

    companion object {
        fun fromExtra(ints: List<Int>): BandPlan? {
            if (ints.size < 3) return null
            val (min, max, step) = ints
            if (min <= 0 || max <= min || step <= 0) return null
            val mult = when {
                max >= 50_000 -> 1      // FM kHz
                max >= 2_000 -> 10      // FM 10 kHz
                else -> 1               // AM kHz
            }
            val fm = max * mult >= 50_000
            return BandPlan(fm, min * mult, max * mult, step * mult)
        }
    }
}

/** Kiểm dải tần có hợp với Việt Nam không (FM 87,5–108 MHz bước 100 kHz; AM bước 9 kHz). */
object VietnamPlan {
    /** Một số tần số FM đang dùng ở VN, phần lớn lẻ 0,1 MHz chẵn (91.0, 100.0…). */
    val FM_SAMPLES_KHZ = listOf(89_000, 90_000, 91_000, 94_000, 95_600, 96_500, 99_900, 100_000, 102_700, 104_500)

    data class Check(val ok: Boolean, val problems: List<String>, val unreachable: List<Int>)

    fun check(plan: BandPlan): Check {
        val problems = ArrayList<String>()
        if (plan.isFm) {
            if (plan.minKhz > 88_000) problems += "FM bắt đầu từ ${Freq.mhz(plan.minKhz)} MHz (VN cần từ 87,5)."
            if (plan.maxKhz < 107_000) problems += "FM chỉ tới ${Freq.mhz(plan.maxKhz)} MHz (VN cần tới 108)."
            if (plan.stepKhz > 100) problems += "Bước dò FM ${plan.stepKhz} kHz (kiểu Mỹ): bỏ sót các đài như 91.0, 100.0."
            val miss = FM_SAMPLES_KHZ.filter { !plan.reachable(it) }
            if (miss.size >= 3 && plan.stepKhz <= 100) {
                problems += "Không dò tới được ${miss.size}/${FM_SAMPLES_KHZ.size} tần số mẫu của VN."
            }
            return Check(problems.isEmpty(), problems, miss)
        }
        if (plan.stepKhz == 10) problems += "Bước AM 10 kHz (kiểu Mỹ): VN dùng bước 9 kHz, đài AM có thể lệch."
        if (plan.maxKhz < 1_600) problems += "AM chỉ tới ${plan.maxKhz} kHz."
        return Check(problems.isEmpty(), problems, emptyList())
    }

    /** Vùng nên chọn ở VN: Châu Âu/Trung Quốc (2). Mỹ Latinh (1) FM vẫn được, AM lệch bước. */
    fun areaProblem(area: Int?): String? = when (area) {
        null, 2 -> null
        1 -> "Vùng đang là Mỹ Latinh: FM vẫn dò được, AM lệch bước. Nên chọn Châu Âu (hoặc Trung Quốc/Châu Á)."
        else -> "Vùng đang là ${RadioCodes.areaName(area)}: không hợp với Việt Nam. Nên chọn Châu Âu (hoặc Trung Quốc/Châu Á)."
    }
}
