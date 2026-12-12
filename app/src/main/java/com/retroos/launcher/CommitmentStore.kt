package com.retroos.launcher

import android.content.Context
import android.os.SystemClock
import java.time.ZonedDateTime
import java.time.Duration

/** Private, local commitment ledger. Separate from erasable UI preferences.
 * Elapsed clock accrues only within a known boot; uncertain time never earns credit.
 * Core reserves full requested time because it cannot observe arbitrary app exits. */
internal class CommitmentStore(context: Context, private val boot: () -> String) {
    private val p = context.getSharedPreferences("commitment_v1", Context.MODE_PRIVATE)
    data class State(val now: Long, val spent: Long, val count: Int, val cooldown: Long, val active: Boolean, val enabled: Boolean, val pending: Long, val boundary: Long, val healthy: Boolean)
    fun state(): State {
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
        return State(logical,spent,count,cooldown,active,enabled,if(disable) -1 else pending,boundary,healthy)
    }
    fun extra() = p.getStringSet("extra",emptySet())?.toSet() ?: emptySet()
    fun add(pkg: String): Boolean = if(pkg in StrictPolicy.exempt) false else p.edit().putStringSet("extra",extra()+pkg).commit()
    fun requestDisable(): Boolean { val s=state(); return s.healthy && s.enabled && (s.pending >= 0 || p.edit().putLong("pending",s.now+StrictPolicy.DAY).commit()) }
    fun cancelDisable() = p.edit().putLong("pending",-1).commit()
    fun enable() = p.edit().putBoolean("enabled",true).putLong("pending",-1).commit()
    fun reserve(duration: Long): State? {
        val s=state()
        if (!s.healthy || !s.enabled || s.active || !StrictPolicy.permitted(s.spent,s.count,s.cooldown,s.now,duration)) return null
        return if(p.edit().putLong("spent",s.spent+duration).putInt("count",s.count+1).putBoolean("active",true).commit()) s else null
    }
    fun failedLaunch(before: State) { p.edit().putLong("spent",before.spent).putInt("count",before.count).putBoolean("active",false).commit() }
    fun finishOnReturn() { val s=state(); if(s.active) p.edit().putBoolean("active",false).putLong("cooldown",maxOf(s.cooldown,s.now+StrictPolicy.COOLDOWN)).commit() }
}
