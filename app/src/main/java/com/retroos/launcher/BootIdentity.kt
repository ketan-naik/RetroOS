package com.retroos.launcher
import android.content.Context
import android.provider.Settings
/** Shared process-local fallback; no stable device identifier. */
internal object BootIdentity {
    private val fallback = "process:" + java.util.UUID.randomUUID().toString()
    fun of(context: Context): String {
        val count=try { Settings.Global.getInt(context.contentResolver,Settings.Global.BOOT_COUNT,-1) } catch (_:Exception) { -1 }
        return if(count>=0) "boot:$count" else fallback
    }
}
