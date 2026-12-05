package com.fytcan.radiocore

/** Trạng thái radio hiện tại, ghép từ các update của com.syu.ms. Bất biến: mỗi update tạo bản mới. */
data class RadioState(
    val appId: Int? = null,
    val bandRaw: Int? = null,
    val freqKhz: Int? = null,
    val area: Int? = null,
    val plan: BandPlan? = null,
    /** Dải tần đã thấy cho từng băng (FM/AM), vì mã 16 chỉ gửi băng đang chọn. */
    val fmPlan: BandPlan? = null,
    val amPlan: BandPlan? = null,
    val stereo: Boolean? = null,
    val searchState: Int? = null,
    val scanning: Int? = null,
    val loc: Int? = null,
    val airLine: List<Int>? = null,
    val presetsKhz: List<Int>? = null,
    val rdsName: String? = null,
    val rdsText: String? = null,
    val freqUpdates: Int = 0,
    val totalUpdates: Int = 0,
    val lastUpdateMs: Long? = null,
) {
    val radioIsSource: Boolean? get() = appId?.let { it in RadioCodes.APP_ID_RADIO }
    val searching: Boolean get() = (searchState ?: 0) != 0 || (scanning ?: 0) != 0

    fun apply(e: RadioEvent): RadioState {
        val base = copy(totalUpdates = totalUpdates + 1, lastUpdateMs = e.timeMs)
        if (e.module == RadioCodes.MODULE_MAIN) {
            return if (e.code == RadioCodes.MAIN_APP_ID && e.ints.isNotEmpty()) base.copy(appId = e.ints[0]) else base
        }
        if (e.module != RadioCodes.MODULE_RADIO) return base
        val i0 = e.int0()
        return when (e.code) {
            RadioCodes.U_BAND -> base.copy(bandRaw = i0)
            RadioCodes.U_FREQ -> {
                val k = i0?.let(Freq::toKhz)
                if (k == null) base else base.copy(freqKhz = k, freqUpdates = freqUpdates + 1)
            }
            RadioCodes.U_AREA -> base.copy(area = i0)
            RadioCodes.U_EXTRA_FREQ_INFO -> {
                val p = BandPlan.fromExtra(e.ints) ?: return base
                if (p.isFm) base.copy(plan = p, fmPlan = p) else base.copy(plan = p, amPlan = p)
            }
            RadioCodes.U_STEREO -> base.copy(stereo = i0?.let { it != 0 })
            RadioCodes.U_SEARCH_STATE -> base.copy(searchState = i0)
            RadioCodes.U_SCAN -> base.copy(scanning = i0)
            RadioCodes.U_LOC -> base.copy(loc = i0)
            RadioCodes.U_AIR_LINE -> base.copy(airLine = e.ints)
            RadioCodes.U_CHANNEL_FREQ -> base.copy(presetsKhz = e.ints.mapNotNull(Freq::toKhz))
            RadioCodes.U_RDS_CHANNEL_TEXT, RadioCodes.U_PS_TEXT -> base.copy(rdsName = e.str0()?.trim())
            RadioCodes.U_RDS_TEXT -> base.copy(rdsText = e.str0()?.trim())
            else -> base
        }
    }
}

/**
 * Một lần "Quét đài": người dùng bấm Quét / Tìm đài trong app radio gốc, app này chỉ NGHE.
 * Đếm đài theo hai cách rồi lấy cái lớn hơn:
 *  - mỗi lần dò dừng lại (trạng thái dò về 0) ở một tần số không phải mép băng = một đài
 *  - danh sách đài nhớ mới (mã 4) nếu nó đổi trong lúc quét
 */
class ScanSession(startState: RadioState, val startMs: Long) {
    private val presetsBefore = startState.presetsKhz
    private var prev = startState
    private val stops = LinkedHashSet<Int>()
    private val stereoAt = LinkedHashSet<Int>()
    private val visited = LinkedHashSet<Int>()
    private var presetsAfter: List<Int>? = null
    // Dự phòng khi MCU không báo trạng thái dò: một loạt tần số đổi nhanh rồi đứng yên = dò dừng ở một đài.
    private val settleStops = LinkedHashSet<Int>()
    private var lastFreqMs: Long? = null
    private var lastFreq: Int? = null
    private var runLen = 0
    var freqUpdates = 0; private set
    var searchSeen = false; private set
    var rdsSeen = false; private set
    var radioSourceSeen = startState.radioIsSource == true; private set
    var lastState: RadioState = startState; private set

    fun onEvent(e: RadioEvent, s: RadioState) {
        if (e.module == RadioCodes.MODULE_MAIN && s.radioIsSource == true) radioSourceSeen = true
        if (e.module == RadioCodes.MODULE_RADIO) when (e.code) {
            RadioCodes.U_FREQ -> {
                freqUpdates++
                s.freqKhz?.let { visited += it }
                val last = lastFreqMs
                if (last != null && e.timeMs - last < RAPID_MS) runLen++ else {
                    closeRun()
                    runLen = 1
                }
                lastFreqMs = e.timeMs
                lastFreq = s.freqKhz
            }
            RadioCodes.U_SEARCH_STATE, RadioCodes.U_SCAN -> {
                if (s.searching) searchSeen = true
                if (prev.searching && !s.searching) s.freqKhz?.let { if (!atEdge(it, s)) stops += it }
            }
            RadioCodes.U_STEREO -> if (s.stereo == true) s.freqKhz?.let { stereoAt += it }
            RadioCodes.U_CHANNEL_FREQ -> {
                val now = s.presetsKhz.orEmpty()
                if (now != presetsBefore) presetsAfter = now
            }
            RadioCodes.U_RDS_CHANNEL_TEXT, RadioCodes.U_PS_TEXT -> if (!s.rdsName.isNullOrBlank()) rdsSeen = true
        }
        prev = s
        lastState = s
    }

    private fun closeRun() {
        val f = lastFreq
        if (runLen >= MIN_RUN && f != null && !atEdge(f, lastState)) settleStops += f
    }

    private fun atEdge(khz: Int, s: RadioState): Boolean {
        val p = if (Freq.isFm(khz)) s.fmPlan else s.amPlan
        return p != null && (khz == p.minKhz || khz == p.maxKhz)
    }

    fun summary(endMs: Long): ScanSummary {
        val last = lastFreqMs
        val settled = LinkedHashSet(settleStops)
        val f = lastFreq
        if (last != null && endMs - last >= SETTLE_MS && runLen >= MIN_RUN && f != null && !atEdge(f, lastState)) settled += f
        val presetStations = presetsAfter.orEmpty().filter { it > 0 }.distinct()
        // Có trạng thái dò thì tin nó; không có thì dùng cách đoán theo nhịp đổi tần số.
        val seekStops = if (searchSeen) stops else settled
        val stations = (seekStops + presetStations).distinct().sorted()
        return ScanSummary(
            durationMs = endMs - startMs,
            freqUpdates = freqUpdates,
            searchSeen = searchSeen,
            stationsKhz = stations,
            fmStations = stations.count(Freq::isFm),
            amStations = stations.count { !Freq.isFm(it) },
            stereoKhz = stereoAt.toList().sorted(),
            visitedCount = visited.size,
            rdsSeen = rdsSeen,
            radioSourceSeen = radioSourceSeen,
            presetsChanged = presetsAfter != null,
        )
    }

    companion object {
        const val RAPID_MS = 400L
        const val SETTLE_MS = 1_500L
        const val MIN_RUN = 3
    }
}

data class ScanSummary(
    val durationMs: Long,
    val freqUpdates: Int,
    val searchSeen: Boolean,
    val stationsKhz: List<Int>,
    val fmStations: Int,
    val amStations: Int,
    val stereoKhz: List<Int>,
    val visitedCount: Int,
    val rdsSeen: Boolean,
    val radioSourceSeen: Boolean,
    val presetsChanged: Boolean,
) {
    val stations: Int get() = stationsKhz.size
    /** Đài FM bắt được ở stereo: chắc chắn là sóng khá mạnh. */
    val strongFm: Int get() = stereoKhz.count(Freq::isFm)

    fun describe(): String = buildString {
        append("Bắt được ${stations} đài (FM $fmStations, AM $amStations)")
        if (stereoKhz.isNotEmpty()) append(", stereo ở ${stereoKhz.size} tần số")
        append(". Tần số đã đi qua: $visitedCount.")
        if (!searchSeen) append(" Chưa thấy MCU báo đang dò.")
    }
}
