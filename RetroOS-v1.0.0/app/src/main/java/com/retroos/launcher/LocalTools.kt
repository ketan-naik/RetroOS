package com.retroos.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.text.InputType
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

/** Local utilities share the launcher palette. External tools are explicitly labelled. */
internal class LocalTools(private val activity: Activity, private val prefs: SharedPreferences) {
    private val handler = Handler(Looper.getMainLooper())
    private var ticker: Runnable? = null
    private var timerEnd = 0L
    private var stopwatchStart: Long? = null
    private var stopwatchAccumulated = 0L
    private var month = YearMonth.now()
    private var date = LocalDate.now()
    private var dial = ""
    private var board = MutableList(9) { "" }
    private var turn = "X"
    fun pause() { ticker?.let { handler.removeCallbacks(it) }; ticker = null }
    fun reset() { pause(); timerEnd=0; stopwatchStart=null; stopwatchAccumulated=0; month=YearMonth.now(); date=LocalDate.now(); dial=""; board=MutableList(9){""}; turn="X" }
    private fun toast(s: String) = Toast.makeText(activity,s,Toast.LENGTH_SHORT).show()
    private fun text(parent: LinearLayout,p: Palette,s: String,size: Float=14f): TextView = RetroTheme.label(activity,p,s,size).also { parent.addView(it) }
    private fun item(parent: LinearLayout,p: Palette,s: String,action:()->Unit) {
        val view=RetroTheme.label(activity,p,s).apply { background=RetroTheme.border(activity,p); minHeight=RetroTheme.dp(activity,48); isFocusable=true; isClickable=true; setOnClickListener { action() } }
        parent.addView(view,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=RetroTheme.dp(activity,6) })
    }
    private fun input(hint: String, value: String="", numeric: Boolean=false) = EditText(activity).apply { this.hint=hint; setText(value); setSingleLine(true); if(numeric) inputType=InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL }
    private fun edit(title: String, hint: String, initial: String="", max: Int=240, save:(String)->Unit) {
        val field=input(hint,initial); field.filters=arrayOf(android.text.InputFilter.LengthFilter(max)); val dialog=AlertDialog.Builder(activity).setTitle(title).setView(field).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create()
        dialog.show(); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { val value=field.text.toString().trim(); if(value.isEmpty()) toast("Enter a value.") else { dialog.dismiss(); save(value) } }
    }
    private fun array(key: String): JSONArray = try { JSONArray(prefs.getString(key,"[]") ?: "[]") } catch (_: Exception) { JSONArray() }
    private fun put(key: String, value: JSONArray) { prefs.edit().putString(key,value.toString()).apply() }
    private fun delete(key: String,index: Int) { val list=array(key); if(index in 0 until list.length()) { list.remove(index); put(key,list) } }
    private fun add(key: String,obj: JSONObject): Boolean { val list=array(key); if(list.length()>=500) { toast("Local list is full. Remove an entry first."); return false }; list.put(obj); put(key,list); return true }
    private fun confirm(title: String, action:()->Unit) { AlertDialog.Builder(activity).setTitle(title).setNegativeButton("Cancel",null).setPositiveButton("Delete") { _,_ -> action() }.show() }
    private fun external(intent: Intent) { try { activity.startActivity(intent) } catch (_: Exception) { toast("No compatible Android app is available.") } }
    fun menu(body: LinearLayout,p: Palette,show:(String)->Unit) {
        text(body,p,"ESSENTIAL TOOLS",24f)
        for ((label,page) in listOf("PHONE / KEYPAD" to "dial","NOTES" to "notes","TASKS / CHECKLIST" to "tasks","CALENDAR / LOCAL EVENTS" to "calendar","CLOCK / TIMER / STOPWATCH" to "timer","CALCULATOR" to "calc","EXPENSE LOG" to "expenses","DAILY INTENTION" to "intentions","TIC-TAC-TOE / 2 PLAYERS" to "game")) item(body,p,label) { show(page) }
        text(body,p,"ANDROID SHORTCUTS / Opens other apps, which have their own privacy policies and layouts. These routes are not blocked by RetroOS.",12f)
        item(body,p,"CONTACTS / ANDROID") { external(Intent(Intent.ACTION_VIEW,ContactsContract.Contacts.CONTENT_URI)) }
        item(body,p,"SMS / ANDROID") { external(Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"))) }
        item(body,p,"CAMERA / ANDROID") { external(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }
        item(body,p,"FILES / ANDROID") { external(Intent(Intent.ACTION_MAIN).addCategory("android.intent.category.APP_FILES")) }
        item(body,p,"PHOTOS / ANDROID") { external(Intent(Intent.ACTION_VIEW,MediaStore.Images.Media.EXTERNAL_CONTENT_URI)) }
        item(body,p,"MUSIC / ANDROID") { external(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)) }
        item(body,p,"BROWSER / ANDROID") { external(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_BROWSER)) }
    }
    fun render(page: String,body: LinearLayout,p: Palette,show:(String)->Unit) {
        when(page) { "dial" -> dialer(body,p,show); "tasks" -> tasks(body,p,show); "calendar" -> calendar(body,p,show); "timer" -> clock(body,p,show); "expenses" -> expenses(body,p,show); "intentions" -> intentions(body,p,show); "game" -> game(body,p,show) }
        item(body,p,"← TOOLS") { show("tools") }
    }
    private fun dialer(body: LinearLayout,p: Palette,show:(String)->Unit) {
        text(body,p,"PHONE",24f); val display=text(body,p,dial.ifEmpty { "Enter number" },26f).apply { gravity=Gravity.CENTER }
        fun redraw() { display.text=dial.ifEmpty { "Enter number" } }
        for (keys in listOf(listOf("1","2","3"),listOf("4","5","6"),listOf("7","8","9"),listOf("*","0","#"),listOf("+","⌫","CLEAR"))) {
            val row=LinearLayout(activity); body.addView(row)
            keys.forEach { k -> val v=RetroTheme.label(activity,p,k,20f).apply { gravity=Gravity.CENTER; background=RetroTheme.border(activity,p); isClickable=true; isFocusable=true; setOnClickListener { when(k) { "⌫" -> dial=dial.dropLast(1); "CLEAR" -> dial=""; "+" -> if(dial.isEmpty()) dial="+"; else -> if(dial.length<40) dial+=k }; redraw() } }; row.addView(v,LinearLayout.LayoutParams(0,RetroTheme.dp(activity,52),1f).apply { setMargins(2,2,2,2) }) }
        }
        item(body,p,"OPEN SYSTEM DIALER") { external(if(dial.isEmpty()) Intent(Intent.ACTION_DIAL) else Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",dial,null))) }
        item(body,p,"COMPOSE SMS IN ANDROID") { external(Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",dial,null))) }
        text(body,p,"Calls and messages are confirmed in your existing Android apps. No call or SMS permission requested. Use the system Phone app for emergencies.",12f)
    }
    private fun tasks(body: LinearLayout,p: Palette,show:(String)->Unit) {
        text(body,p,"CHECKLIST",24f); val key="local_tasks"; item(body,p,"+ NEW TASK") { edit("New task","Task") { if(add(key,JSONObject().put("text",it).put("done",false))) show("tasks") } }
        val list=array(key); for(i in 0 until list.length()) { val entry=list.optJSONObject(i) ?: continue; val done=entry.optBoolean("done"); item(body,p,"${if(done) "[x]" else "[ ]"} ${entry.optString("text")}") { val current=array(key); current.optJSONObject(i)?.put("done",!done); put(key,current); show("tasks") }; item(body,p,"Delete task ${i+1}") { confirm("Delete task?") { delete(key,i); show("tasks") } } }
    }
    private fun calendar(body: LinearLayout,p: Palette,show:(String)->Unit) {
        text(body,p,"CALENDAR / $month",24f); item(body,p,"← PREVIOUS MONTH") { month=month.minusMonths(1); date=month.atDay(1); show("calendar") }; item(body,p,"NEXT MONTH →") { month=month.plusMonths(1); date=month.atDay(1); show("calendar") }; item(body,p,"TODAY") { month=YearMonth.now(); date=LocalDate.now(); show("calendar") }
        val grid=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }; body.addView(grid); val days=OfflineCore.monthDays(month); val blanks=days.first().dayOfWeek.value-1; val cells=List<LocalDate?>(blanks){null}+days
        text(grid,p,"MON TUE WED THU FRI SAT SUN",12f)
        for (week in cells.chunked(7)) { val row=LinearLayout(activity); grid.addView(row); for(i in 0..6) { val day=week.getOrNull(i); val v=RetroTheme.label(activity,p,day?.dayOfMonth?.toString() ?: "",15f).apply { gravity=Gravity.CENTER; setPadding(0,0,0,0); if(day!=null) { background=RetroTheme.border(activity,p,day==date); if(day==date) setTextColor(p.bg); isFocusable=true; isClickable=true; contentDescription=day.toString(); setOnClickListener { date=day; show("calendar") } } }; row.addView(v,LinearLayout.LayoutParams(0,RetroTheme.dp(activity,44),1f).apply { setMargins(1,1,1,1) }) } }
        val key="local_events"; text(body,p,"EVENTS / $date",18f); item(body,p,"+ ADD LOCAL EVENT") { edit("Event for $date","Event") { if(add(key,JSONObject().put("date",date.toString()).put("text",it))) show("calendar") } }
        val list=array(key); for(i in 0 until list.length()) { val event=list.optJSONObject(i) ?: continue; if(event.optString("date")==date.toString()) item(body,p,event.optString("text")+" / tap to delete") { confirm("Delete event?") { delete(key,i); show("calendar") } } }
        text(body,p,"Local calendar only; no sync or event notifications.",12f)
    }
    private fun clock(body: LinearLayout,p: Palette,show:(String)->Unit) {
        text(body,p,"CLOCK",24f); val timer=text(body,p,"",30f); val stopwatch=text(body,p,"",30f)
        fun fmt(ms:Long):String { val sec=ms.coerceAtLeast(0L)/1000; return String.format(Locale.ROOT,"%02d:%02d:%02d",sec/3600,sec/60%60,sec%60) }
        val tick=object:Runnable { override fun run() { val now=SystemClock.elapsedRealtime(); val left=OfflineCore.remaining(timerEnd,now); timer.text="TIMER / ${if(timerEnd!=0L && left==0L) "DONE" else fmt((left+999)/1000*1000)}"; stopwatch.text="WATCH / ${fmt(OfflineCore.stopwatch(stopwatchAccumulated,stopwatchStart,now))}"; handler.postDelayed(this,250) } }; ticker=tick; handler.post(tick)
        for(min in listOf(1,5,15,25,50)) item(body,p,"START $min MIN TIMER") { timerEnd=SystemClock.elapsedRealtime()+min*60000L; show("timer") }
        item(body,p,"CLEAR TIMER") { timerEnd=0; show("timer") }; item(body,p,if(stopwatchStart==null) "START STOPWATCH" else "PAUSE STOPWATCH") { val now=SystemClock.elapsedRealtime(); if(stopwatchStart==null) stopwatchStart=now else { stopwatchAccumulated=OfflineCore.stopwatch(stopwatchAccumulated,stopwatchStart,now); stopwatchStart=null }; show("timer") }; item(body,p,"RESET STOPWATCH") { stopwatchStart=null; stopwatchAccumulated=0; show("timer") }; text(body,p,"Visual timer only, not an alarm. No background service; survives navigation while activity lives, but may reset on process death or rotation.",12f)
    }
    private fun expenses(body: LinearLayout,p: Palette,show:(String)->Unit) {
        text(body,p,"EXPENSE LOG / CAD",24f); val key="local_expenses"; val list=array(key); var sum=0L; for(i in 0 until list.length()) sum+=list.optJSONObject(i)?.optLong("cents",0L) ?: 0L; text(body,p,"TOTAL / \$${OfflineCore.money(sum)}",22f)
        item(body,p,"+ ADD EXPENSE") { val fields=LinearLayout(activity).apply { orientation=LinearLayout.VERTICAL }; val label=input("Description"); val amount=input("CAD amount",numeric=true); label.filters=arrayOf(android.text.InputFilter.LengthFilter(120)); fields.addView(label); fields.addView(amount); val dialog=AlertDialog.Builder(activity).setTitle("New expense").setView(fields).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create(); dialog.show(); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { val cents=OfflineCore.amountCents(amount.text.toString()); val desc=label.text.toString().trim(); if(cents==null || desc.isEmpty()) toast("Enter a description and positive amount (up to two decimals).") else if(add(key,JSONObject().put("text",desc).put("cents",cents).put("date",LocalDate.now().toString()))) { dialog.dismiss(); show("expenses") } } }
        for(i in list.length()-1 downTo 0) { val e=list.optJSONObject(i) ?: continue; item(body,p,"${e.optString("date")} / ${e.optString("text")} / \$${OfflineCore.money(e.optLong("cents"))}") { confirm("Delete expense?") { delete(key,i); show("expenses") } } }; text(body,p,"Manual local log; no bank connection or transaction imports.",12f)
    }
    private fun intentions(body: LinearLayout,p: Palette,show:(String)->Unit) {
        text(body,p,"DAILY INTENTION",24f); text(body,p,prefs.getString("intention","")?.ifBlank { "What matters today?" } ?: "What matters today?",20f); item(body,p,"SET INTENTION") { edit("Your intention","What matters today?",prefs.getString("intention","") ?: "",180) { prefs.edit().putString("intention",it).apply(); show("intentions") } }; item(body,p,"CLEAR INTENTION") { prefs.edit().remove("intention").apply(); show("intentions") }; text(body,p,"Instead of scrolling: read, walk, stretch, journal, or talk to someone."); text(body,p,"Shown on Home until you change or clear it. No habit data is collected.",12f)
    }
    private fun game(body: LinearLayout,p: Palette,show:(String)->Unit) {
        text(body,p,"TIC-TAC-TOE",24f); val winner=OfflineCore.winner(board); val done=winner!=null || board.none { it.isEmpty() }; text(body,p,if(winner!=null) "$winner WINS" else if(done) "DRAW" else "$turn TO PLAY",20f)
        for(r in 0..2) { val row=LinearLayout(activity); body.addView(row); for(c in 0..2) { val i=r*3+c; val v=RetroTheme.label(activity,p,board[i].ifEmpty { "·" },28f).apply { gravity=Gravity.CENTER; background=RetroTheme.border(activity,p); isClickable=true; isFocusable=true; setOnClickListener { if(!done && board[i].isEmpty()) { board[i]=turn; turn=if(turn=="X") "O" else "X"; show("game") } } }; row.addView(v,LinearLayout.LayoutParams(0,RetroTheme.dp(activity,76),1f).apply { setMargins(2,2,2,2) }) } }; item(body,p,"NEW GAME") { board=MutableList(9){""}; turn="X"; show("game") }
    }
}
