package com.retroos.guard

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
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
    private var receiverRegistered=false
    private var gestureRegistered=false
    private val gestureReceiver=object:BroadcastReceiver() {
        override fun onReceive(context:Context?,intent:Intent?) {
            if(intent?.action!="com.retroos.guard.HOME_GESTURE") return
            // Registration requires the signature permission. Core sends only from a
            // focused, resumed home Activity after a real gesture; window events may
            // lag or report an overlay, so don't use the enforcement cache as UI focus.
            val power=getSystemService(PowerManager::class.java)
            val keyguard=getSystemService(KeyguardManager::class.java)
            if(power?.isInteractive!=true || keyguard?.isKeyguardLocked!=false) return
            when(intent.getStringExtra("action")) {
                "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
                "lock" -> performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
            }
        }
    }
    private val screenReceiver=object: BroadcastReceiver() { override fun onReceive(context: Context?, intent: Intent?) { if(intent?.action==Intent.ACTION_SCREEN_OFF) onInterrupt() } }
    private val bridgePermission="com.retroos.launcher.permission.GUARD_BRIDGE"
    // Only called on API 28–32, where the explicit exported flag is not required.
    // Sender must still hold the signature-level permission on these versions.
    @android.annotation.SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerLegacyGesture(filter: IntentFilter) {
        check(android.os.Build.VERSION.SDK_INT < 33)
        registerReceiver(gestureReceiver,filter,bridgePermission,null)
    }
    override fun onServiceConnected() {
        super.onServiceConnected()
        if(!receiverRegistered) {
            if(android.os.Build.VERSION.SDK_INT>=33) registerReceiver(screenReceiver,IntentFilter(Intent.ACTION_SCREEN_OFF),Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(screenReceiver,IntentFilter(Intent.ACTION_SCREEN_OFF))
            receiverRegistered=true
        }
        if(!gestureRegistered) {
            val filter=IntentFilter("com.retroos.guard.HOME_GESTURE")
            if(android.os.Build.VERSION.SDK_INT>=33) registerReceiver(gestureReceiver,filter,bridgePermission,null,Context.RECEIVER_EXPORTED)
            else registerLegacyGesture(filter)
            gestureRegistered=true
        }
    }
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
    override fun onDestroy() { onInterrupt(); if(receiverRegistered) { unregisterReceiver(screenReceiver); receiverRegistered=false }; if(gestureRegistered) { unregisterReceiver(gestureReceiver); gestureRegistered=false }; super.onDestroy() }
}
