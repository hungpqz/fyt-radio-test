package com.fytcan.radiocheck.bridge

import android.os.IBinder

/**
 * Mọi thông số Binder với com.syu.ms nằm ở ĐÂY và CHỈ ở đây.
 * Khớp FYTCanbusMonitor, FYT-Launcher-Mod và FytRadio (cả ba kiểm trên máy FYT thật).
 *
 * CHỈ ĐỌC: app chỉ gọi getRemoteModule, register, unregister (và get).
 * Số của cmd (gửi lệnh: đổi đài, quét, đổi vùng…) cố ý không có trong code.
 */
object SyuIpcSpec {
    const val SERVICE_PACKAGE = "com.syu.ms"
    const val SERVICE_CLASS = "app.ToolkitService"
    const val BIND_ACTION = "com.syu.ms.toolkit"

    const val DESCRIPTOR_TOOLKIT = "com.syu.ipc.IRemoteToolkit"
    const val DESCRIPTOR_MODULE = "com.syu.ipc.IRemoteModule"
    const val DESCRIPTOR_CALLBACK = "com.syu.ipc.IModuleCallback"

    const val TX_GET_REMOTE_MODULE = IBinder.FIRST_CALL_TRANSACTION + 0 // = 1
    // IRemoteModule: cmd = 1 (KHÔNG BAO GIỜ GỌI, cố ý không khai báo), get = 2, register = 3, unregister = 4.
    const val TX_GET = IBinder.FIRST_CALL_TRANSACTION + 1
    const val TX_REGISTER = IBinder.FIRST_CALL_TRANSACTION + 2
    const val TX_UNREGISTER = IBinder.FIRST_CALL_TRANSACTION + 3
    const val TX_CALLBACK_UPDATE = IBinder.FIRST_CALL_TRANSACTION + 0

    /** register(cb, code, 1): com.syu.ms gửi ngay giá trị hiện tại. */
    const val REGISTER_UPDATE_FLAG = 1
}
