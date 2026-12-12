import pathlib, sys, zipfile, tempfile, subprocess, re
from xml.etree import ElementTree as ET
source=pathlib.Path(sys.argv[1] if len(sys.argv)>1 else pathlib.Path(__file__).parent.parent)
if source.is_dir():
 def read(s): return next(p for p in source.rglob(pathlib.Path(s).name) if p.resolve().as_posix().endswith(s)).read_text()
 for p in source.glob('app/src/main/**/*.xml'): ET.parse(p)
else:
 with zipfile.ZipFile(source) as z:
  assert z.testzip() is None
  for n in z.namelist():
   if n.endswith('.xml'): ET.fromstring(z.read(n))
 def read(s):
  with zipfile.ZipFile(source) as z: return z.read(next(n for n in z.namelist() if n.endswith(s))).decode()
main=read('/MainActivity.kt'); kb=read('/RetroKeyboard.kt'); manifest=read('/AndroidManifest.xml'); gradle=read('/app/build.gradle.kts')
print('STATIC PASS | XML parsing and input integrity',flush=True)
root=ET.fromstring(manifest); ns='{http://schemas.android.com/apk/res/android}'; tools='{http://schemas.android.com/tools}'
assert [n.get(ns+'name') for n in root.findall('uses-permission') if n.get(tools+'node')!='remove']==['android.permission.PACKAGE_USAGE_STATS','com.retroos.launcher.permission.GUARD_BRIDGE']; assert 'dependencies' not in gradle
print('STATIC PASS | only usage-stats and signature bridge permissions requested; no declared app dependencies',flush=True)
assert root.find('application').get(ns+'allowBackup')=='false' and 'tools:node="remove"' in manifest
print('STATIC PASS | backup disabled; INTERNET removal marker',flush=True)
assert not re.search(r'\b(Log\.|println\(|getTextBeforeCursor\(|getTextAfterCursor\(|SharedPreferences|RetroTheme\.prefs)',kb)
print('STATIC PASS | no obvious keyboard logging or text storage calls',flush=True)
# Original method bodies, with only wall clock replaced for deterministic tests.
methods=main[main.index('    private fun localDay()'):main.index('    private fun sharedCount(')].replace('System.currentTimeMillis()', 'FakeTime.wall')
core=read('/OfflineCore.kt')
methods += main[main.index('    private fun sharedCount('):main.index('    private fun scheduleActive(')] + main[main.index('    private fun scheduledRestriction('):main.index('    private fun schedule()')]
pre=r'''
package com.retroos.launcher
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.ceil
object FakeTime { var wall=1704067200000L; var elapsed=100000L }
object SystemClock { fun elapsedRealtime()=FakeTime.elapsed }
class Prefs { val data=mutableMapOf<String,Any>(); fun getString(k:String,d:String)=data[k] as? String?:d; fun getInt(k:String,d:Int)=data[k] as? Int?:d; fun getLong(k:String,d:Long)=data[k] as? Long?:d; fun getBoolean(k:String,d:Boolean)=data[k] as? Boolean?:d; fun putBoolean(k:String,v:Boolean)=apply{data[k]=v}; fun remove(k:String)=apply{data.remove(k)}; fun edit()=this; fun putString(k:String,v:String)=apply{data[k]=v}; fun putInt(k:String,v:Int)=apply{data[k]=v}; fun putLong(k:String,v:Long)=apply{data[k]=v}; fun apply(){} }
class Handler { val tasks=mutableListOf<Runnable>(); fun post(r:Runnable){tasks.add(r)}; fun postDelayed(r:Runnable,ms:Long){tasks.add(r)}; fun removeCallbacks(r:Runnable){tasks.removeAll{it===r}}; fun step(){val batch=tasks.toList();tasks.clear();batch.forEach{it.run()}} }
class Button { var isEnabled=true; var text=""; private var click:(()->Unit)?=null; fun setOnClickListener(cb:()->Unit){click=cb}; fun tap(){if(isEnabled)click?.invoke()} }
class ListView {var checkedItemPosition=-1}
class AlertDialog { var isShowing=false; val button=Button(); val listView=ListView(); var dismissListener:(()->Unit)?=null; fun show(){isShowing=true}; fun dismiss(){isShowing=false;dismissListener?.invoke()}; fun getButton(i:Int)=button; fun setOnDismissListener(cb:()->Unit){dismissListener=cb}; companion object { const val BUTTON_POSITIVE=-1 }; class Builder(ctx:Any){fun setTitle(s:String)=this; fun setSingleChoiceItems(a:Array<String>,i:Int,l:Any?)=this; fun setNegativeButton(s:String,l:Any?)=this; fun setPositiveButton(s:String,l:Any?)=this; fun create()=AlertDialog()} }
data class App(val pkg:String,val label:String)
class Harness { val prefs=Prefs(); val handler=Handler(); var active=true; var delayDialog:AlertDialog?=null; val sets=mutableMapOf<String,Set<String>>(); var usagePermission=false; var boot="boot:1"; var launchSucceeds=true; var scheduled=false; fun scheduleActive()=scheduled; fun bootId()=boot; fun start(ms:Long)=startFocus(ms); fun stop()=endFocus(); var usage:Map<String,Long>?=null; var message=""; var launches=0; fun selected(k:String)=sets[k]?:emptySet(); fun toast(s:String){message=s}; fun todayUsage()=if(usagePermission)usage else null; fun hasUsage()=usagePermission; fun launch(app:App):Boolean{if(!launchSucceeds)return false; launches++;return true}; fun invoke(a:App){message="";open(a)}; fun remaining()=zenRemaining(); fun format(ms:Long)=formatTime(ms)
'''
post=r'''
}
val app=App("example.social","Social")
fun fresh():Harness {FakeTime.wall=1704067200000L;FakeTime.elapsed=100000L;return Harness().apply{sets["distracting"]=setOf(app.pkg)}}
fun advance(ms:Long){FakeTime.wall+=ms;FakeTime.elapsed+=ms}
fun Harness.complete(){val d=delayDialog!!;d.listView.checkedItemPosition=0;advance(10000);handler.step();d.button.tap()}
var pass=0;var fail=0
fun test(name:String, f:()->Boolean){try{if(f()){pass++;println("PASS | $name")}else{fail++;println("FAIL | $name")}}catch(e:Throwable){fail++;println("FAIL | $name | ${e.message}")}}
fun main(){ TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
 test("Ordinary app launches directly") { val h=fresh();h.sets.clear();h.invoke(app);h.launches==1 }
 test("Focus blocks non-allowlisted launch") {val h=fresh();h.start(60000);h.invoke(app);h.launches==0 && h.delayDialog==null && h.message.contains("Blocked")}
 test("Focus allows allowlisted ordinary app") {val h=fresh();h.sets.clear();h.sets["allowed"]=setOf(app.pkg);h.start(60000);h.invoke(app);h.launches==1}
 test("Delay blocks early opening") {val h=fresh();h.invoke(app);val d=h.delayDialog!!;d.listView.checkedItemPosition=0;advance(9999);h.handler.step();d.button.tap();h.launches==0 && !d.button.isEnabled}
 test("Intention required after delay") {val h=fresh();h.invoke(app);advance(10000);h.handler.step();val d=h.delayDialog!!;d.button.tap();h.launches==0 && !d.button.isEnabled}
 test("Delay plus intention opens and counts") {val h=fresh();h.invoke(app);h.complete();h.launches==1 && h.prefs.getInt("opens_${app.pkg}",0)==1}
 test("Cancel does not consume allowance") {val h=fresh();h.invoke(app);h.delayDialog!!.dismiss();advance(10000);h.handler.step();h.launches==0 && h.prefs.getInt("opens_${app.pkg}",0)==0}
 test("Daily opening limit blocks sixth opening") {val h=fresh();repeat(5){h.invoke(app);h.complete()};h.invoke(app);h.launches==5 && h.message.contains("limit")}
 test("New day resets opening count") {val h=fresh();repeat(5){h.invoke(app);h.complete()};advance(86400000);h.invoke(app);h.complete();h.launches==6 && h.prefs.getInt("opens_${app.pkg}",0)==1}
 test("Usage opt-out ignores Android stats") {val h=fresh();h.usage=mapOf(app.pkg to 3600000L);h.invoke(app);h.delayDialog!=null}
 test("Usage budget blocks at 30 minutes") {val h=fresh();h.usagePermission=true;h.prefs.putBoolean("usageOptIn",true);h.usage=mapOf(app.pkg to 1800000L);h.invoke(app);h.message.contains("budget") && h.delayDialog==null}
 test("Cooldown blocks immediate reopening and permits expiry") {val h=fresh();h.prefs.putInt("cooldown",5);h.invoke(app);h.complete();h.invoke(app);val blocked=h.message.contains("Cooldown");advance(300000);h.invoke(app);blocked && h.delayDialog!=null}
 test("Focus expires at deadline") {val h=fresh();h.start(60000);advance(59999);val before=h.remaining()==1L;advance(1);before && h.remaining()==0L}
 test("Countdown rounding and hour formatting") {val h=fresh();h.format(1)=="00:00:01" && h.format(3661000)=="01:01:01"}
 test("Midnight during delay counts toward new day") {val h=fresh();advance(86395000);h.invoke(app);h.complete();h.prefs.getString("day_${app.pkg}","")=="2024-01-02"}
 test("Budget query failure does not silently allow access") {val h=fresh();h.usagePermission=true;h.prefs.putBoolean("usageOptIn",true);h.usage=null;h.invoke(app);h.delayDialog==null && h.launches==0}
 test("Budget rechecked after waiting") {val h=fresh();h.usagePermission=true;h.prefs.putBoolean("usageOptIn",true);h.usage=mapOf(app.pkg to 1799000L);h.invoke(app);h.usage=mapOf(app.pkg to 1801000L);h.complete();h.launches==0}
 test("Wall clock jump cannot prematurely end active focus") {val h=fresh();h.start(60000);FakeTime.wall+=120000;h.remaining()>0}
 test("Clock rollback cannot bypass active cooldown") {val h=fresh();h.prefs.putInt("cooldown",5);h.invoke(app);h.complete();FakeTime.wall-=1000;h.invoke(app);h.delayDialog==null && h.message.contains("Cooldown")}
 test("Clock rollback leaves focus unchanged") {val h=fresh();h.start(60000);FakeTime.wall-=86400000;h.remaining()==60000L}
 test("Reboot safely ends focus") {val h=fresh();h.start(60000);h.boot="boot:2";FakeTime.elapsed=10;h.remaining()==0L}
 test("Focus cancel clears timer") {val h=fresh();h.start(60000);h.stop();h.remaining()==0L}
 test("Focus allowlist bypasses mindful rules") {val h=fresh();h.sets["allowed"]=setOf(app.pkg);h.prefs.putBoolean("usageOptIn",true);h.start(60000);h.invoke(app);h.launches==1 && h.delayDialog==null}
 test("Reboot clears cooldown") {val h=fresh();h.prefs.putInt("cooldown",5);h.invoke(app);h.complete();h.boot="boot:2";FakeTime.elapsed=10;h.invoke(app);h.delayDialog!=null}
 test("Clock forward cannot bypass cooldown") {val h=fresh();h.prefs.putInt("cooldown",5);h.invoke(app);h.complete();FakeTime.wall+=86400000;h.invoke(app);h.delayDialog==null && h.message.contains("Cooldown")}
 test("Usage permission revoked after opt-in blocks") {val h=fresh();h.prefs.putBoolean("usageOptIn",true);h.invoke(app);h.delayDialog==null && h.message.contains("unavailable")}
 test("Empty usage map blocks") {val h=fresh();h.usagePermission=true;h.prefs.putBoolean("usageOptIn",true);h.usage=emptyMap();h.invoke(app);h.delayDialog==null && h.message.contains("unavailable")}
 test("Explicit allow fallback permits opening") {val h=fresh();h.prefs.putBoolean("usageOptIn",true).putBoolean("allowUnavailableUsage",true);h.invoke(app);h.complete();h.launches==1}
 test("Allow fallback respects opening limit") {val h=fresh();h.prefs.putBoolean("usageOptIn",true).putBoolean("allowUnavailableUsage",true).putInt("openingLimit",1);h.invoke(app);h.complete();h.invoke(app);h.launches==1 && h.message.contains("limit")}
 test("Disabled budget skips unavailable data") {val h=fresh();h.prefs.putBoolean("usageOptIn",true).putInt("minuteLimit",0);h.invoke(app);h.complete();h.launches==1}
 test("Failed launch consumes no opening or cooldown") {val h=fresh();h.prefs.putInt("cooldown",5);h.launchSucceeds=false;h.invoke(app);h.complete();h.launches==0 && h.prefs.getInt("opens_${app.pkg}",0)==0 && h.prefs.getLong("lastElapsed_${app.pkg}",-1)==-1L}
 test("No counters when both rules disabled") {val h=fresh();h.prefs.putInt("openingLimit",0).putInt("cooldown",0);h.invoke(app);h.complete();h.launches==1 && h.prefs.data.keys.none{it.startsWith("opens_")||it.startsWith("lastElapsed_")||it.startsWith("day_")}}
 test("Opening limit rechecked at confirmation") {val h=fresh();h.prefs.putInt("openingLimit",1);h.invoke(app);h.prefs.putString("day_${app.pkg}","2024-01-01").putInt("opens_${app.pkg}",1);h.complete();h.launches==0 && h.message.contains("limit")}
 test("Focus started during delay blocks confirmation") {val h=fresh();h.invoke(app);h.start(60000);h.complete();h.launches==0 && h.message.contains("Blocked")}
 test("Inactive activity cannot confirm") {val h=fresh();h.invoke(app);val d=h.delayDialog!!;d.listView.checkedItemPosition=0;advance(10000);h.handler.step();h.active=false;d.button.tap();h.launches==0}
 test("Duplicate open does not create second dialog") {val h=fresh();h.invoke(app);val d=h.delayDialog;h.invoke(app);h.delayDialog===d}
 test("Zero delay still requires intention") {val h=fresh();h.prefs.putInt("delay",0);h.invoke(app);h.handler.step();val d=h.delayDialog!!;d.button.tap();val blocked=h.launches==0;d.listView.checkedItemPosition=0;h.handler.step();d.button.tap();blocked && h.launches==1}
 test("Permission lost during delay blocks") {val h=fresh();h.usagePermission=true;h.prefs.putBoolean("usageOptIn",true);h.usage=mapOf(app.pkg to 0L);h.invoke(app);h.usagePermission=false;h.complete();h.launches==0 && h.message.contains("unavailable")}
 test("Repeated click after dismissal does not launch again") {val h=fresh();h.invoke(app);val d=h.delayDialog!!;h.complete();d.button.tap();h.launches==1}
 test("Schedule blocks distracting launch") {val h=fresh();h.scheduled=true;h.invoke(app);h.launches==0 && h.delayDialog==null && h.message.contains("scheduled")}
 test("Schedule does not block ordinary app by default") {val h=fresh();h.scheduled=true;h.sets.clear();h.invoke(app);h.launches==1}
 test("Allowlist-only schedule blocks ordinary app") {val h=fresh();h.scheduled=true;h.sets.clear();h.prefs.putBoolean("scheduleAllowOnly",true);h.invoke(app);h.launches==0}
 test("Allowlisted app exempt from schedule but still mindful") {val h=fresh();h.scheduled=true;h.sets["allowed"]=setOf(app.pkg);h.invoke(app);h.delayDialog!=null}
 test("Schedule begins while waiting") {val h=fresh();h.invoke(app);h.scheduled=true;h.complete();h.launches==0 && h.message.contains("scheduled")}
 test("Shared limit across two apps") {val h=fresh();val other=App("other.social","Other");h.sets["distracting"]=setOf(app.pkg,other.pkg);h.prefs.putInt("sharedOpenLimit",2).putInt("openingLimit",0);h.invoke(app);h.complete();h.invoke(other);h.complete();h.invoke(app);h.launches==2 && h.message.contains("Shared")}
 test("Shared opening limit resets next day") {val h=fresh();h.prefs.putInt("sharedOpenLimit",1).putInt("openingLimit",0);h.invoke(app);h.complete();advance(86400000);h.invoke(app);h.complete();h.launches==2}
 test("Shared usage budget counts marked apps only") {val h=fresh();h.sets["distracting"]=setOf(app.pkg,"other");h.usagePermission=true;h.prefs.putBoolean("usageOptIn",true).putInt("minuteLimit",0).putInt("sharedMinuteLimit",30);h.usage=mapOf(app.pkg to 900000L,"other" to 899999L,"unmarked" to 9999999L);h.invoke(app);val permitted=h.delayDialog!=null;h.usage=mapOf(app.pkg to 900000L,"other" to 900000L);h.complete();permitted && h.launches==0 && h.message.contains("Shared")}
 test("Shared usage fallback blocks when data unavailable") {val h=fresh();h.prefs.putBoolean("usageOptIn",true).putInt("minuteLimit",0).putInt("sharedMinuteLimit",30);h.invoke(app);h.launches==0 && h.message.contains("unavailable")}
 println("TOTAL | $pass pass | $fail fail | ${pass+fail} executed logic tests")
 if(fail>0) kotlin.system.exitProcess(1)
}
'''
with tempfile.TemporaryDirectory() as d:
 p=pathlib.Path(d); (p/'Mock.kt').write_text(pre+methods+post); (p/'OfflineCore.kt').write_text(core)
 r=subprocess.run(['kotlinc',str(p/'Mock.kt'),str(p/'OfflineCore.kt'),'-nowarn','-include-runtime','-d',str(p/'mock.jar')]);
 if r.returncode: sys.exit(r.returncode)
 sys.exit(subprocess.run(['java','-jar',str(p/'mock.jar')]).returncode)
