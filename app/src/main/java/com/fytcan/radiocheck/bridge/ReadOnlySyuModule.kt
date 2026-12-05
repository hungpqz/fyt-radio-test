package com.fytcan.radiocheck.bridge

import android.os.IBinder
import android.os.Parcel

/**
 * Bọc IRemoteModule của com.syu.ms, CHỈ cho phép nghe.
 * Không có hàm cmd và không được thêm. Đây là chỗ DUY NHẤT gọi transact vào module.
 *
 * Gọi transact tay (thay vì AIDL sinh code) để số transaction nằm hết trong SyuIpcSpec,
 * và để số của cmd không hề xuất hiện trong code.
 * Nếu bạn muốn dùng AIDL thật từ jadx thì đặt file vào app/src/main/aidl/com/syu/ipc/
 * và vẫn giữ lớp bọc này làm cửa duy nhất.
 */
class ReadOnlySyuModule(val moduleId: Int, private val binder: IBinder) {

    /** Giá trị trả về của get(): ints/flts/strs, giống ModuleObject của com.syu.ms. */
    data class Value(val ints: IntArray?, val flts: FloatArray?, val strs: Array<String?>?)

    // register/unregister gọi kiểu oneway, giống app gốc của FYT.
    fun register(callback: ModuleCallbackBinder, code: Int) {
        oneway(SyuIpcSpec.TX_REGISTER) {
            writeStrongBinder(callback)
            writeInt(code)
            writeInt(SyuIpcSpec.REGISTER_UPDATE_FLAG)
        }
    }

    fun unregister(callback: ModuleCallbackBinder, code: Int) {
        oneway(SyuIpcSpec.TX_UNREGISTER) {
            writeStrongBinder(callback)
            writeInt(code)
        }
    }

    /**
     * Đọc giá trị hiện tại. Định dạng reply: exception, int (0 = null), int[], float[], String[].
     * Chưa dùng ở tính năng nào; để dành cho dashboard sau này.
     */
    fun get(code: Int, args: IntArray? = null): Value? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(SyuIpcSpec.DESCRIPTOR_MODULE)
            data.writeInt(code)
            data.writeIntArray(args)
            data.writeFloatArray(null)
            data.writeStringArray(null)
            binder.transact(SyuIpcSpec.TX_GET, data, reply, 0)
            reply.readException()
            if (reply.readInt() == 0) return null
            return Value(reply.createIntArray(), reply.createFloatArray(), reply.createStringArray())
        } finally {
            reply.recycle()
            data.recycle()
        }
    }

    private inline fun oneway(tx: Int, write: Parcel.() -> Unit) {
        val data = Parcel.obtain()
        try {
            data.writeInterfaceToken(SyuIpcSpec.DESCRIPTOR_MODULE)
            data.write()
            binder.transact(tx, data, null, IBinder.FLAG_ONEWAY)
        } finally {
            data.recycle()
        }
    }

    companion object {
        /** IRemoteToolkit.getRemoteModule(id). Trả về null nếu module không tồn tại. */
        fun fromToolkit(toolkit: IBinder, moduleId: Int): ReadOnlySyuModule? {
            check(toolkit.interfaceDescriptor == SyuIpcSpec.DESCRIPTOR_TOOLKIT) {
                "Toolkit descriptor khác: ${toolkit.interfaceDescriptor}"
            }
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            try {
                data.writeInterfaceToken(SyuIpcSpec.DESCRIPTOR_TOOLKIT)
                data.writeInt(moduleId)
                toolkit.transact(SyuIpcSpec.TX_GET_REMOTE_MODULE, data, reply, 0)
                reply.readException()
                val b = reply.readStrongBinder() ?: return null
                // An toàn: chỉ dùng binder nếu nó đúng là IRemoteModule.
                if (b.interfaceDescriptor != SyuIpcSpec.DESCRIPTOR_MODULE) return null
                return ReadOnlySyuModule(moduleId, b)
            } finally {
                reply.recycle()
                data.recycle()
            }
        }
    }
}
