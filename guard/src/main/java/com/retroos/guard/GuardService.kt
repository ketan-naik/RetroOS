package com.retroos.guard

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.accessibility.AccessibilityEvent

/** Opt-in, offline, no content retrieval. Only package name of window events is used.
 * No action on other packages, no persistence or logs, and no settings interception. */
class GuardService : AccessibilityService() {
    private val handler=Handler(Looper.getMainLooper())
    private val bridge=Uri.parse("content://com.retroos.launcher.guard")
    private var observed: String?=null
    private var deadline: Runnable?=null
    private fun cancelDeadline() { deadline?.let { handler.removeCallbacks(it) }; deadline=null }
    private fun evaluate(pkg: String) {
        if(observed!=pkg) return
        cancelDeadline()
        val result=try { contentResolver.call(bridge,"observe",pkg,null) } catch (_: Exception) { null } ?: return
        if(result.getBoolean("block")) {
            val power=getSystemService(PowerManager::class.java)
            val keyguard=getSystemService(KeyguardManager::class.java)
            if(observed==pkg && power?.isInteractive==true && keyguard?.isKeyguardLocked==false) performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }
        val remaining=result.getLong("remaining",0)
        if(remaining>0) {
            val task=Runnable { if(observed==pkg) evaluate(pkg) }
            deadline=task
            handler.postDelayed(task,remaining.coerceAtMost(900000L))
        }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if(event?.eventType!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg=event.packageName?.toString() ?: run { observed=null; cancelDeadline(); return }
        observed=pkg
        evaluate(pkg)
    }
    override fun onInterrupt() { observed=null; cancelDeadline() }
    override fun onDestroy() { onInterrupt(); super.onDestroy() }
}
