package com.fytcan.radiocheck.bridge

import android.os.Binder
import android.os.Parcel

/**
 * Bản cài đặt tay của IModuleCallback (oneway). com.syu.ms gọi update(code, ints, flts, strs).
 * Chạy trên luồng Binder: chỉ chuyển tiếp nhanh, không xử lý nặng ở đây.
 */
class ModuleCallbackBinder(
    private val moduleId: Int,
    private val onUpdate: (module: Int, code: Int, ints: IntArray, flts: FloatArray, strs: Array<String?>) -> Unit,
) : Binder() {

    init {
        attachInterface(null, SyuIpcSpec.DESCRIPTOR_CALLBACK)
    }

    override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
        if (code == SyuIpcSpec.TX_CALLBACK_UPDATE) {
            data.enforceInterface(SyuIpcSpec.DESCRIPTOR_CALLBACK)
            val updateCode = data.readInt()
            val ints = data.createIntArray() ?: IntArray(0)
            val flts = data.createFloatArray() ?: FloatArray(0)
            val strs: Array<String?> = data.createStringArray() ?: emptyArray()
            onUpdate(moduleId, updateCode, ints, flts, strs)
            return true
        }
        return super.onTransact(code, data, reply, flags)
    }
}
