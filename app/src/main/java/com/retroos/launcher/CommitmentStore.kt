package com.retroos.launcher

import android.content.Context
import android.os.SystemClock
import java.time.ZonedDateTime
import java.time.Duration

/** Private, local commitment ledger. Separate from erasable UI preferences.
 * Elapsed clock accrues only within a known boot; uncertain time never earns credit.
 * Core reserves full requested time because it cannot observe arbitrary app exits. */
internal class CommitmentStore(context: Context, private val boot: () -> String) {
    private companion object { val lock = Any() }
    private val p = context.getSharedPreferences("commitment_v1", Context.MODE_PRIVATE)
    data class State(val now: Long, val spent: Long, val count: Int, val cooldown: Long, val active: Boolean, val enabled: Boolean, val pending: Long, val boundary: Long, val healthy: Boolean)
    fun state(): State = synchronized(lock) {
        val elapsed = SystemClock.elapsedRealtime()
        val token = boot()
        val logical = StrictPolicy.advance(p.getLong("logical",0),p.getLong("elapsed",elapsed),elapsed,p.getString("boot","")==token)
        val first = ZonedDateTime.now()
        val initial = Duration.between(first,first.toLocalDate().plusDays(1).atStartOfDay(first.zone)).toMillis().coerceAtLeast(1)
        val oldBoundary = p.getLong("boundary",logical+initial)
        val boundary = StrictPolicy.nextBoundary(oldBoundary,logical)
        val rollover = boundary != oldBoundary
        val pending = p.getLong("pending",-1)
        val disable = pending >= 0 && logical >= pending
        val enabled = p.getBoolean("enabled",true) && !disable
        val spent = if (rollover) 0L else p.getLong("spent",0).coerceIn(0,StrictPolicy.BUDGET)
        val count = if (rollover) 0 else p.getInt("count",0).coerceIn(0,5)
        val cooldown = p.getLong("cooldown",0)
        val active = p.getBoolean("active",false)
        val healthy = p.edit().putLong("logical",logical).putLong("elapsed",elapsed).putString("boot",token).putLong("boundary",boundary).putLong("spent",spent).putInt("count",count).putBoolean("enabled",enabled).putLong("pending",if(disable) -1 else pending).commit()
        State(logical,spent,count,cooldown,active,enabled,if(disable) -1 else pending,boundary,healthy)
    }
    fun extra() = synchronized(lock) { p.getStringSet("extra",emptySet())?.toSet() ?: emptySet() }
    fun add(pkg: String): Boolean = synchronized(lock) { if(pkg in StrictPolicy.exempt || pkg == "com.retroos.launcher" || pkg == "com.retroos.guard" || pkg == "com.android.settings" || pkg == "com.android.systemui") false else p.edit().putStringSet("extra",extra()+pkg).commit() }
    fun requestDisable(): Boolean = synchronized(lock) { val s=state(); s.healthy && s.enabled && (s.pending >= 0 || p.edit().putLong("pending",s.now+StrictPolicy.DAY).commit()) }
    fun cancelDisable() = synchronized(lock) { p.edit().putLong("pending",-1).commit() }
    fun enable() = synchronized(lock) { p.edit().putBoolean("enabled",true).putLong("pending",-1).commit() }
    fun reserve(pkg: String, duration: Long): State? = synchronized(lock) {
        val s=state()
        if (!s.healthy || !s.enabled || s.active || !StrictPolicy.restricted(pkg,extra()) || !StrictPolicy.permitted(s.spent,s.count,s.cooldown,s.now,duration)) return@synchronized null
        if(p.edit().putLong("spent",s.spent+duration).putInt("count",s.count+1).putBoolean("active",true).putString("target",pkg).putLong("expires",s.now+duration).putBoolean("seen",false).commit()) s else null
    }
    fun failedLaunch(before: State) = synchronized(lock) { p.edit().putLong("spent",before.spent).putInt("count",before.count).putBoolean("active",false).remove("target").remove("expires").remove("seen").commit() }
    private fun finish(s: State) { if(s.active) p.edit().putBoolean("active",false).remove("target").remove("expires").remove("seen").putLong("cooldown",maxOf(s.cooldown,s.now+StrictPolicy.COOLDOWN)).commit() }
    fun finishOnReturn() = synchronized(lock) { if(p.getBoolean("active",false)) finish(state()) }
    data class Decision(val block: Boolean, val remaining: Long)
    // Only a matched package can receive a blocking decision; unrelated apps are never redirected.
    fun observe(pkg: String): Decision = synchronized(lock) {
        val restricted=StrictPolicy.restricted(pkg,extra())
        if(!restricted && !p.getBoolean("active",false)) return@synchronized Decision(false,0)
        val s=state()
        if(!s.enabled) return@synchronized Decision(false,0)
        val target=p.getString("target","")
        val expiry=p.getLong("expires",0)
        val seen=p.getBoolean("seen",false)
        if(!restricted) {
            if(s.active && (seen || s.now>=expiry)) finish(s)
            return@synchronized Decision(false,0)
        }
        if(!s.healthy) return@synchronized Decision(true,0)
        if(s.active && pkg==target && s.now<expiry) {
            if(!seen && !p.edit().putBoolean("seen",true).commit()) return@synchronized Decision(true,0)
            return@synchronized Decision(false,expiry-s.now)
        }
        if(s.active && (seen || s.now>=expiry)) finish(s)
        Decision(true,0)
    }
}
