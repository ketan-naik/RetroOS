package com.retroos.launcher

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.Settings

/** Only the same-signed, explicitly named Guard can ask for a package decision.
 * No database, notes, history, identifiers or screen content is exposed. */
class GuardBridge : ContentProvider() {
    private lateinit var store: CommitmentStore
    override fun onCreate(): Boolean {
        val ctx=context ?: return false
        store=CommitmentStore(ctx) {
            val count=try { Settings.Global.getInt(ctx.contentResolver,Settings.Global.BOOT_COUNT,-1) } catch (_:Exception) { -1 }
            if(count>=0) "boot:$count" else "bridge:unknown"
        }
        return true
    }
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val ctx=context ?: throw SecurityException("Unavailable")
        ctx.enforceCallingPermission("com.retroos.launcher.permission.GUARD_BRIDGE","Guard signature permission required")
        if(callingPackage!="com.retroos.guard" || ctx.packageManager.checkSignatures(ctx.packageName,"com.retroos.guard")!=PackageManager.SIGNATURE_MATCH) throw SecurityException("Untrusted caller")
        if(method!="observe" || arg.isNullOrBlank() || arg.length>255) throw IllegalArgumentException("Invalid request")
        val d=store.observe(arg)
        return Bundle().apply { putBoolean("block",d.block); putLong("remaining",d.remaining) }
    }
    override fun query(uri:Uri, projection:Array<out String>?, selection:String?, selectionArgs:Array<out String>?, sortOrder:String?):Cursor? = null
    override fun getType(uri:Uri):String? = null
    override fun insert(uri:Uri, values:ContentValues?):Uri? = throw UnsupportedOperationException()
    override fun delete(uri:Uri, selection:String?, selectionArgs:Array<out String>?):Int = throw UnsupportedOperationException()
    override fun update(uri:Uri, values:ContentValues?, selection:String?, selectionArgs:Array<out String>?):Int = throw UnsupportedOperationException()
}
