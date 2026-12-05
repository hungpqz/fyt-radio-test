package com.fytcan.radiocheck.data

import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.provider.MediaStore
import android.util.Log
import com.fytcan.radiocheck.bridge.ModuleCallbackBinder
import com.fytcan.radiocheck.bridge.ReadOnlySyuModule
import com.fytcan.radiocheck.bridge.SyuIpcSpec
import com.fytcan.radiocore.Answer
import com.fytcan.radiocore.DiagInput
import com.fytcan.radiocore.Diagnosis
import com.fytcan.radiocore.RadioCodes
import com.fytcan.radiocore.RadioEvent
import com.fytcan.radiocore.RadioState
import com.fytcan.radiocore.ScanSession
import com.fytcan.radiocore.ScanSummary
import com.fytcan.radiocore.Verdict
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed interface Conn {
    data object Idle : Conn
    data object Connecting : Conn
    data class Connected(val radioModule: Boolean) : Conn
    data class Failed(val why: String) : Conn
}

/**
 * Một nơi duy nhất giữ kết nối CHỈ ĐỌC tới com.syu.ms và trạng thái radio.
 * Nghe module radio (mã 0..99) và module main mã 0 (nguồn âm thanh đang chạy).
 */
object RadioRepository {
    private const val TAG = "RadioCheck"
    private const val MAX_LOG = 400

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val inbox = Channel<RadioEvent>(capacity = 4096)

    private val _conn = MutableStateFlow<Conn>(Conn.Idle)
    val conn: StateFlow<Conn> = _conn
    private val _state = MutableStateFlow(RadioState())
    val state: StateFlow<RadioState> = _state
    private val _log = MutableStateFlow<List<RadioEvent>>(emptyList())
    val log: StateFlow<List<RadioEvent>> = _log
    private val _scanRunning = MutableStateFlow(false)
    val scanRunning: StateFlow<Boolean> = _scanRunning
    private val _scanLive = MutableStateFlow<ScanSummary?>(null)
    val scanLive: StateFlow<ScanSummary?> = _scanLive
    private val _lastScan = MutableStateFlow<ScanSummary?>(null)
    val lastScan: StateFlow<ScanSummary?> = _lastScan
    private val _answers = MutableStateFlow<Map<String, Answer>>(emptyMap())
    val answers: StateFlow<Map<String, Answer>> = _answers

    private var session: ScanSession? = null
    private lateinit var app: Context
    private var logFile: File? = null
    @Volatile private var toolkit: IBinder? = null
    private var bound = false
    private var users = 0
    private val callbacks = HashMap<Int, ModuleCallbackBinder>()
    private val modules = HashMap<Int, ReadOnlySyuModule>()

    fun init(c: Context) {
        if (::app.isInitialized) return
        app = c.applicationContext
        val sp = app.getSharedPreferences("answers", Context.MODE_PRIVATE)
        _answers.value = sp.all.mapNotNull { (k, v) ->
            runCatching { k to Answer.valueOf(v as String) }.getOrNull()
        }.toMap()
        scope.launch { for (e in inbox) handle(e) }
    }

    // ---------- kết nối ----------

    /** Màn hình hoặc service gọi khi cần nghe. Đếm người dùng để thả kết nối khi không ai cần. */
    @Synchronized fun acquire() {
        users++
        if (users == 1) bind()
    }

    @Synchronized fun release() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0 && !_scanRunning.value) disconnect()
    }

    fun reconnect() { disconnect(); bind() }

    private val serviceConn = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service == null) return fail("com.syu.ms trả về binder rỗng")
            val desc = runCatching { service.interfaceDescriptor }.getOrNull()
            if (desc != SyuIpcSpec.DESCRIPTOR_TOOLKIT) {
                fail("com.syu.ms trả về interface lạ ($desc). Dừng để an toàn.")
                return
            }
            toolkit = service
            runCatching { service.linkToDeath({ fail("com.syu.ms bị tắt; bấm Kết nối lại") }, 0) }
            scope.launch { registerAll() }
        }

        override fun onServiceDisconnected(name: ComponentName?) = fail("Mất kết nối com.syu.ms")
    }

    private fun bind() {
        if (bound) return
        val intent = Intent(SyuIpcSpec.BIND_ACTION)
            .setComponent(ComponentName(SyuIpcSpec.SERVICE_PACKAGE, SyuIpcSpec.SERVICE_CLASS))
        if (app.packageManager.resolveService(intent, 0) == null) {
            _conn.value = Conn.Failed("Không thấy com.syu.ms trên máy (không phải màn FYT?).")
            return
        }
        _conn.value = Conn.Connecting
        bound = runCatching { app.bindService(intent, serviceConn, Context.BIND_AUTO_CREATE) }.getOrDefault(false)
        if (!bound) _conn.value = Conn.Failed("bindService tới com.syu.ms thất bại")
    }

    private fun fail(why: String) {
        Log.w(TAG, why)
        toolkit = null
        _conn.value = Conn.Failed(why)
    }

    private fun disconnect() {
        val tk = toolkit
        if (tk != null) {
            synchronized(modules) {
                for ((id, m) in modules) {
                    val cb = callbacks[id] ?: continue
                    val codes = if (id == RadioCodes.MODULE_RADIO) RadioCodes.ALL_RADIO_CODES else listOf(RadioCodes.MAIN_APP_ID)
                    for (c in codes) runCatching { m.unregister(cb, c) }
                }
            }
        }
        if (bound) runCatching { app.unbindService(serviceConn) }
        bound = false
        toolkit = null
        synchronized(modules) { modules.clear(); callbacks.clear() }
        _conn.value = Conn.Idle
    }

    private suspend fun registerAll() {
        val tk = toolkit ?: return
        val radio = runCatching { ReadOnlySyuModule.fromToolkit(tk, RadioCodes.MODULE_RADIO) }.getOrNull()
        val main = runCatching { ReadOnlySyuModule.fromToolkit(tk, RadioCodes.MODULE_MAIN) }.getOrNull()
        synchronized(modules) {
            radio?.let { modules[RadioCodes.MODULE_RADIO] = it }
            main?.let { modules[RadioCodes.MODULE_MAIN] = it }
        }
        _conn.value = Conn.Connected(radioModule = radio != null)
        main?.let { m -> runCatching { m.register(callback(RadioCodes.MODULE_MAIN), RadioCodes.MAIN_APP_ID) } }
        if (radio != null) {
            for (c in RadioCodes.ALL_RADIO_CODES) {
                runCatching { radio.register(callback(RadioCodes.MODULE_RADIO), c) }
                    .onFailure { Log.w(TAG, "register radio:$c", it) }
                if (c % 20 == 19) delay(100) // không dồn com.syu.ms
            }
        }
    }

    private fun callback(module: Int): ModuleCallbackBinder = synchronized(modules) {
        callbacks.getOrPut(module) {
            ModuleCallbackBinder(module) { m, code, ints, _, strs ->
                // Luồng Binder: chỉ đẩy vào hàng đợi.
                inbox.trySend(RadioEvent(m, code, ints.toList(), strs.toList(), System.currentTimeMillis()))
            }
        }
    }

    // ---------- xử lý ----------

    private fun handle(e: RadioEvent) {
        val s = _state.value.apply(e)
        _state.value = s
        _log.value = (_log.value + e).takeLast(MAX_LOG)
        session?.let { it.onEvent(e, s); _scanLive.value = it.summary(System.currentTimeMillis()) }
        writeLine(e.toLogLine())
    }

    fun startScan() {
        session = ScanSession(_state.value, System.currentTimeMillis())
        _scanLive.value = session!!.summary(System.currentTimeMillis())
        _scanRunning.value = true
        writeLine("# bắt đầu quét ${stamp()}")
    }

    fun stopScan() {
        val s = session ?: return
        val sum = s.summary(System.currentTimeMillis())
        session = null
        _lastScan.value = sum
        _scanLive.value = null
        _scanRunning.value = false
        writeLine("# kết thúc quét: ${sum.describe()} đài=${sum.stationsKhz}")
        if (users == 0) disconnect()
    }

    fun setAnswer(id: String, a: Answer) {
        _answers.value = _answers.value + (id to a)
        app.getSharedPreferences("answers", Context.MODE_PRIVATE).edit().putString(id, a.name).apply()
    }

    fun clearAnswers() {
        _answers.value = emptyMap()
        app.getSharedPreferences("answers", Context.MODE_PRIVATE).edit().clear().apply()
    }

    fun verdict(): Verdict {
        val c = _conn.value
        return Diagnosis.run(
            DiagInput(
                connected = when (c) { is Conn.Connected -> true; is Conn.Failed -> false; else -> null },
                radioModule = (c as? Conn.Connected)?.radioModule ?: false,
                state = _state.value,
                scan = _lastScan.value,
                answers = _answers.value,
            ),
        )
    }

    // ---------- log ----------

    private fun stamp(): String = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun writeLine(line: String) {
        val f = logFile ?: run {
            val dir = app.getExternalFilesDir("logs") ?: app.filesDir
            dir.mkdirs()
            val name = "radio_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".csv"
            File(dir, name).also {
                it.writeText("# RadioCheck log ${stamp()}\n# thời_gian_ms,module,mã,ints,strs\n")
                logFile = it
            }
        }
        runCatching { f.appendText(line + "\n") }
    }

    /** Ghi báo cáo + log thô vào Download/RadioCheck (xem được từ máy tính/USB). Trả về tên file. */
    fun export(): String {
        val name = "RadioCheck_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".txt"
        val text = buildString {
            append(Report.build(_state.value, _conn.value, _lastScan.value, _answers.value, verdict()))
            append("\n\n===== LOG THÔ =====\n")
            logFile?.takeIf { it.exists() }?.let { append(it.readText()) }
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, "Download/RadioCheck")
        }
        val uri = app.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("Không tạo được file trong Download")
        app.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) }
        return "Download/RadioCheck/$name"
    }
}
