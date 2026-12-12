from pathlib import Path
import tempfile, subprocess, sys
root=Path(sys.argv[1] if len(sys.argv)>1 else '.')
base=root/'app/src/main/java/com/retroos/launcher'
context=r'''
package android.content
class Context {
    companion object { const val MODE_PRIVATE=0 }
    private val stores=mutableMapOf<String,Prefs>()
    fun getSharedPreferences(name:String,mode:Int)=stores.getOrPut(name){Prefs()}
}
class Prefs {
    private val data=mutableMapOf<String,Any>()
    fun getLong(k:String,d:Long)=data[k] as? Long ?: d
    fun getInt(k:String,d:Int)=data[k] as? Int ?: d
    fun getString(k:String,d:String)=data[k] as? String ?: d
    fun getBoolean(k:String,d:Boolean)=data[k] as? Boolean ?: d
    @Suppress("UNCHECKED_CAST")
    fun getStringSet(k:String,d:Set<String>)=data[k] as? Set<String> ?: d
    fun edit()=Editor(data)
    class Editor(private val data:MutableMap<String,Any>) {
        val writes=mutableMapOf<String,Any?>()
        fun putLong(k:String,v:Long)=apply{writes[k]=v}
        fun putInt(k:String,v:Int)=apply{writes[k]=v}
        fun putString(k:String,v:String)=apply{writes[k]=v}
        fun putBoolean(k:String,v:Boolean)=apply{writes[k]=v}
        fun putStringSet(k:String,v:Set<String>)=apply{writes[k]=v}
        fun remove(k:String)=apply{writes[k]=null}
        fun commit():Boolean { for((k,v) in writes) if(v==null)data.remove(k) else data[k]=v;return true }
    }
}
'''
clock=r'''
package android.os
object SystemClock { var elapsed=1000L; fun elapsedRealtime()=elapsed }
'''
test=r'''
package com.retroos.launcher
import android.content.Context
import android.os.SystemClock
fun main() {
    val ctx=Context(); var boot="boot:1"
    val store=CommitmentStore(ctx){boot}
    val other=CommitmentStore(ctx){boot}
    val ig="com.instagram.android";val fb="com.facebook.katana"
    val min=StrictPolicy.MINUTE
    fun advance(ms:Long){SystemClock.elapsed+=ms}
    check(!store.observe("com.whatsapp").block)
    check(!store.observe("example.bank").block)
    check(store.observe(ig).block)
    check(store.reserve(ig,5*min)!=null)
    check(!other.observe(ig).block)
    check(other.observe(ig).remaining==5*min)
    check(other.observe(fb).block)
    check(store.state().spent==5*min)
    check(store.state().cooldown>store.state().now)
    check(store.reserve(ig,min)==null)
    advance(15*min)
    check(store.reserve(fb,15*min)!=null)
    check(!other.observe(fb).block)
    advance(15*min)
    check(other.observe(fb).block)
    check(store.state().spent==20*min)
    check(store.reserve(ig,min)==null)
    advance(15*min)
    check(store.reserve(ig,15*min)==null)
    check(store.reserve(ig,10*min)!=null)
    check(!other.observe(ig).block)
    check(!other.observe("com.whatsapp").block)
    check(store.state().spent==30*min)
    check(store.reserve(ig,min)==null)
    check(!store.add("com.whatsapp"))
    check(!store.add("com.android.settings"))
    check(store.add("example.social"))
    check(other.observe("example.social").block)
    check(store.requestDisable())
    val pending=store.state().pending
    check(store.requestDisable() && store.state().pending==pending)
    boot="boot:2";SystemClock.elapsed=10
    check(other.state().enabled)
    check(other.state().pending==pending)
    advance(StrictPolicy.DAY-1)
    check(store.state().enabled)
    advance(1)
    check(!other.state().enabled)
    check(!other.observe(ig).block)
    check(store.enable())
    check(other.observe(ig).block)
    // A cooldown stays active even if the boot token changes, and a new boot
    // cannot credit its wall time. Run with a deterministic future boundary.
    val rebootCtx=Context()
    val rebootPrefs=rebootCtx.getSharedPreferences("commitment_v1",Context.MODE_PRIVATE)
    rebootPrefs.edit().putLong("boundary",StrictPolicy.DAY).commit()
    var rebootBoot="boot:A"
    SystemClock.elapsed=1000L
    val rebootStore=CommitmentStore(rebootCtx){rebootBoot}
    check(rebootStore.reserve(ig,min)!=null)
    check(!rebootStore.observe(ig).block)
    rebootStore.finishOnReturn()
    val beforeReboot=rebootStore.state()
    rebootBoot="boot:B";SystemClock.elapsed=50L
    val afterReboot=rebootStore.state()
    check(afterReboot.now==beforeReboot.now)
    check(afterReboot.cooldown==beforeReboot.cooldown)
    check(afterReboot.spent==min)
    check(rebootStore.reserve(ig,min)==null)
    advance(StrictPolicy.COOLDOWN-1)
    check(rebootStore.reserve(ig,min)==null)
    advance(1)
    check(rebootStore.reserve(ig,min)!=null)
    // Five one-minute sessions consume the session count even with budget left.
    val capCtx=Context()
    capCtx.getSharedPreferences("commitment_v1",Context.MODE_PRIVATE).edit().putLong("boundary",StrictPolicy.DAY).commit()
    val cap=CommitmentStore(capCtx){"stable"}
    repeat(5) {
        check(cap.reserve(ig,min)!=null)
        check(!cap.observe(ig).block)
        cap.finishOnReturn()
        advance(StrictPolicy.COOLDOWN)
    }
    check(cap.state().count==5)
    check(cap.state().spent==5*min)
    check(cap.reserve(ig,min)==null)
    println("PASS | 21 additional reboot and session-count ledger assertions")
    println("PASS | 34 strict ledger and Guard bridge decision assertions (mock storage/clock)")
}
'''
with tempfile.TemporaryDirectory() as d:
    d=Path(d)
    for name,value in [('Context.kt',context),('Clock.kt',clock),('Test.kt',test)]: (d/name).write_text(value)
    subprocess.run(['kotlinc',str(base/'StrictPolicy.kt'),str(base/'CommitmentStore.kt'),str(d/'Context.kt'),str(d/'Clock.kt'),str(d/'Test.kt'),'-include-runtime','-d',str(d/'test.jar')],check=True)
    subprocess.run(['java','-jar',str(d/'test.jar')],check=True)
