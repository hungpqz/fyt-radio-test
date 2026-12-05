package com.fytcan.radiocheck.update

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import com.fytcan.radiocheck.BuildConfig
import com.fytcan.radiocheck.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Tự cập nhật từ release công khai (BuildConfig.UPDATE_BASE): version.json + RadioCheck-debug.apk.
 * Không cần tài khoản/token. Không cài ngầm được (cần root/quyền hệ thống): app tải về, kiểm
 * đúng gói + chữ ký cùng khóa, rồi mở trình cài của Android, người dùng bấm "Cập nhật" một lần.
 */
object Updater {
    private const val TAG = "RadioCheck"
    private const val CHANNEL = "update"
    private const val NOTIF_ID = 5
    private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L

    data class Info(val versionCode: Long, val versionName: String, val notes: String, val apk: String)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data class UpToDate(val current: String) : State
        data class Available(val info: Info) : State
        data class Downloading(val percent: Int) : State
        data object WaitingUser : State
        data class Error(val message: String) : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state

    fun currentCode(c: Context): Long = c.packageManager.getPackageInfo(c.packageName, 0).longVersionCode
    fun currentName(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"

    /** Kiểm bản mới (gọi từ UI). */
    fun check(c: Context) = scope.launch { checkNow(c.applicationContext) }

    /** Gọi định kỳ từ job canh chừng: tối đa 6 giờ/lần, có bản mới thì hiện thông báo. */
    fun checkInBackground(c: Context) {
        val app = c.applicationContext
        val sp = app.getSharedPreferences("update", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (now - sp.getLong("last_check", 0) < CHECK_EVERY_MS) return
        sp.edit().putLong("last_check", now).apply()
        scope.launch {
            val info = checkNow(app) ?: return@launch
            if (sp.getLong("notified", 0) == info.versionCode) return@launch
            sp.edit().putLong("notified", info.versionCode).apply()
            notifyAvailable(app, info)
        }
    }

    private suspend fun checkNow(c: Context): Info? {
        _state.value = State.Checking
        return runCatching {
            val o = JSONObject(httpText(BuildConfig.UPDATE_BASE + "version.json"))
            val info = Info(
                versionCode = o.getLong("versionCode"),
                versionName = o.optString("versionName"),
                notes = o.optString("notes"),
                apk = o.optString("apk", "RadioCheck-debug.apk"),
            )
            if (info.versionCode > currentCode(c)) {
                _state.value = State.Available(info); info
            } else {
                _state.value = State.UpToDate(currentName(c)); null
            }
        }.getOrElse {
            Log.w(TAG, "Kiểm bản mới lỗi", it)
            _state.value = State.Error("Không kiểm được bản mới: ${it.message}")
            null
        }
    }

    /** Tải APK rồi mở trình cài. Lần đầu Android bắt cho phép "Cài app không rõ nguồn" cho RadioCheck. */
    fun install(c: Context, info: Info) {
        val app = c.applicationContext
        if (!app.packageManager.canRequestPackageInstalls()) {
            _state.value = State.Error("Cần cho phép RadioCheck cài ứng dụng: bật lên rồi quay lại bấm Cập nhật.")
            app.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return
        }
        scope.launch {
            runCatching {
                val f = File(app.cacheDir, "update.apk")
                download(BuildConfig.UPDATE_BASE + info.apk, f)
                verify(app, f, info)
                _state.value = State.WaitingUser
                startSession(app, f)
            }.onFailure {
                Log.e(TAG, "Cập nhật lỗi", it)
                _state.value = State.Error("Cập nhật lỗi: ${it.message}")
            }
        }
    }

    /** APK tải về phải đúng gói này và không cũ hơn bản đang chạy (chữ ký do Android kiểm khi cài). */
    private fun verify(c: Context, f: File, info: Info) {
        val pi = c.packageManager.getPackageArchiveInfo(f.path, 0) ?: error("File tải về không phải APK")
        check(pi.packageName == c.packageName) { "APK sai gói: ${pi.packageName}" }
        check(pi.longVersionCode >= info.versionCode && pi.longVersionCode > currentCode(c)) { "APK không mới hơn bản đang chạy" }
    }

    private suspend fun startSession(c: Context, f: File) = withContext(Dispatchers.IO) {
        val pi = c.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            .apply { setAppPackageName(c.packageName) }
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            s.openWrite("RadioCheck.apk", 0, f.length()).use { out ->
                f.inputStream().use { it.copyTo(out) }
                s.fsync(out)
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val cb = PendingIntent.getBroadcast(c, id, Intent(c, InstallResultReceiver::class.java), flags)
            s.commit(cb.intentSender)
        }
    }

    private fun httpText(url: String): String = open(url).inputStream.bufferedReader().use { it.readText() }

    private fun download(url: String, dst: File) {
        val conn = open(url)
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            dst.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                var lastPct = -1
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    val pct = if (total > 0) (done * 100 / total).toInt() else 0
                    if (pct != lastPct) { lastPct = pct; _state.value = State.Downloading(pct) }
                }
            }
        }
    }

    /** GitHub chuyển hướng tải file sang máy chủ khác: tự theo tối đa 5 lần. */
    private fun open(url: String): HttpURLConnection {
        var u = url
        repeat(5) {
            val c = (URL(u).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "RadioCheck-updater")
            }
            val code = c.responseCode
            if (code in 300..399) {
                u = c.getHeaderField("Location") ?: error("Chuyển hướng không có địa chỉ")
                c.disconnect()
            } else {
                check(code == 200) { "HTTP $code" }
                return c
            }
        }
        error("Chuyển hướng quá nhiều")
    }

    private fun notifyAvailable(c: Context, info: Info) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Bản cập nhật", NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(c, 5, Intent(c, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        nm.notify(NOTIF_ID, Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("RadioCheck có bản mới ${info.versionName}")
            .setContentText("Mở app → Cập nhật")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build())
    }

    internal fun onInstallStatus(status: Int, msg: String?) {
        _state.value = when (status) {
            PackageInstaller.STATUS_SUCCESS -> State.Idle
            PackageInstaller.STATUS_PENDING_USER_ACTION -> State.WaitingUser
            PackageInstaller.STATUS_FAILURE_ABORTED -> State.Error("Đã hủy cài đặt")
            else -> State.Error("Cài không được (mã $status): ${msg ?: ""}")
        }
    }
}

/** Kết quả phiên cài: cần người dùng xác nhận thì mở màn xác nhận của Android. */
class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            confirm?.let { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
        Updater.onInstallStatus(status, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
