package com.retroos.launcher

import android.app.Activity
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.role.RoleManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.GestureDetector
import android.os.BatteryManager
import android.text.TextUtils
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

class MainActivity : Activity() {
    private data class App(val label: String, val component: ComponentName, val user: android.os.UserHandle = android.os.Process.myUserHandle(), val serial: Long = -1L) { val key get() = component.flattenToString() + if(user == android.os.Process.myUserHandle()) "" else "@$serial"; val pkg get() = component.packageName }
    private lateinit var commitment: CommitmentStore
    private lateinit var prefs: SharedPreferences
    private lateinit var palette: Palette
    private lateinit var body: LinearLayout
    private lateinit var clock: TextView
    private lateinit var status: TextView
    private var apps = emptyList<App>()
    private var page = "home"
    private var searchDraft = ""
    private var calcA = ""
    private var calcB = ""
    private var calcResult = "Result: —"
    private fun watch(edit: EditText, onChange: (String) -> Unit) { edit.addTextChangedListener(object : TextWatcher { override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {} ; override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { onChange(s.toString()) }; override fun afterTextChanged(s: Editable?) {} }) }
    private lateinit var tools: LocalTools
    private var active = false
    private val handler = Handler(Looper.getMainLooper())
    private var delayDialog: AlertDialog? = null
    private var lastZen = false
    private var homeScroll: ScrollView? = null
    private var homeDate: TextView? = null
    private var homeBattery: TextView? = null
    private var gestureX=0f
    private var gestureY=0f
    private var trackingSwipe=false
    private var consumedSwipe=false
    private fun redesignedHome() = page=="home" && prefs.getBoolean("ultra",true)
    private fun homeStyle() = HomeDesign.style(prefs.getInt("homeStyle",0))
    private fun homeFont() = HomeDesign.font(prefs.getInt("homeFont",1))
    override fun dispatchTouchEvent(e:MotionEvent):Boolean {
        if(!::prefs.isInitialized || !redesignedHome() || delayDialog?.isShowing==true) return super.dispatchTouchEvent(e)
        when(e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { gestureX=e.x; gestureY=e.y; trackingSwipe=true; consumedSwipe=false }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> trackingSwipe=false
            MotionEvent.ACTION_MOVE -> {
                if(consumedSwipe) return true
                if(trackingSwipe) {
                    val d=HomeDesign.swipe((e.x-gestureX)/resources.displayMetrics.density,(e.y-gestureY)/resources.displayMetrics.density)
                    if(d!=0 && homeScroll?.canScrollVertically(if(d<0) 1 else -1)!=true) {
                        val cancel=MotionEvent.obtain(e); cancel.action=MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel); cancel.recycle()
                        trackingSwipe=false; consumedSwipe=true; return true
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                trackingSwipe=false
                if(consumedSwipe) {
                    consumedSwipe=false
                    val d=HomeDesign.swipe((e.x-gestureX)/resources.displayMetrics.density,(e.y-gestureY)/resources.displayMetrics.density)
                    if(d<0) { searchDraft=""; show("apps") }
                    if(d>0) requestHomeAction("notifications")
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(e)
    }
    private fun requestHomeAction(action:String) {
        if(!active || !hasWindowFocus() || !redesignedHome() || action !in setOf("notifications","lock") || (action=="lock" && !prefs.getBoolean("homeDoubleLock",false))) return
        val enabled=try { Settings.Secure.getString(contentResolver,Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(':').any { ComponentName.unflattenFromString(it)?.packageName=="com.retroos.guard" } } catch (_:Exception) { false }
        if(!enabled) { toast(if(action=="notifications") "Swipe down from the Android status bar, or enable Guard." else "Double-tap lock requires enabled Guard."); return }
        sendBroadcast(Intent("com.retroos.guard.HOME_GESTURE").setPackage("com.retroos.guard").addFlags(Intent.FLAG_RECEIVER_FOREGROUND).putExtra("action",action),"com.retroos.launcher.permission.GUARD_BRIDGE")
    }
    private val ticker = object : Runnable { override fun run() { if (!active) return; updateClock(); scheduleClockTick() } }
    private fun scheduleClockTick() { handler.removeCallbacks(ticker); if (active) handler.postDelayed(ticker, OfflineCore.clockRefreshDelay(System.currentTimeMillis(), zenRemaining())) }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); prefs = RetroTheme.prefs(this); commitment = CommitmentStore(this) { bootId() }; tools = LocalTools(this, prefs); migrate(); searchDraft = savedInstanceState?.getString("search", "") ?: ""; calcA = savedInstanceState?.getString("calcA", "") ?: ""; calcB = savedInstanceState?.getString("calcB", "") ?: ""; calcResult = savedInstanceState?.getString("calcResult", "Result: —") ?: "Result: —"; show(savedInstanceState?.getString("page") ?: "home") }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("page", page); outState.putString("search", searchDraft); outState.putString("calcA",calcA); outState.putString("calcB",calcB); outState.putString("calcResult",calcResult); super.onSaveInstanceState(outState) }
    private fun migrate() { if (prefs.getInt("schema", 0) >= 2) return; val edit = prefs.edit().remove("zenWall").remove("zenEnd"); for (k in prefs.all.keys) if (k.startsWith("last_")) edit.remove(k); edit.putInt("schema",2).apply() }
    override fun onResume() { super.onResume(); active = true; commitment.finishOnReturn(); refreshApps(); show(if(prefs.getBoolean("ultra",true)) "home" else page) }
    override fun onPause() { active = false; handler.removeCallbacks(ticker); tools.pause(); delayDialog?.dismiss(); super.onPause() }
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); tools.pause(); super.onDestroy() }
    override fun onBackPressed() { if (page != "home") show("home") else if (zenRemaining() <= 0) super.onBackPressed() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); show("home") }
    private fun dp(v: Int) = RetroTheme.dp(this, v)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun refreshApps() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val primary = packageManager.queryIntentActivities(intent, 0).mapNotNull { r -> r.activityInfo?.let { a -> App(r.loadLabel(packageManager).toString(), ComponentName(a.packageName, a.name)) } }
        val profiles = mutableListOf<App>()
        try {
            val launcher = getSystemService(android.content.pm.LauncherApps::class.java)
            val users = getSystemService(android.os.UserManager::class.java)
            if (launcher != null && users != null) for (user in launcher.profiles) {
                if (user == android.os.Process.myUserHandle()) continue
                try { profiles += launcher.getActivityList(null,user).map { a -> App(a.label.toString()+" (profile "+users.getSerialNumberForUser(user)+")",a.componentName,user,users.getSerialNumberForUser(user)) } } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        apps = (primary+profiles).filter { it.pkg != packageName }.distinctBy { it.key }.sortedBy { it.label.lowercase(Locale.ROOT) }
    }
    private fun selected(key: String): Set<String> = prefs.getStringSet(key, emptySet())?.toSet() ?: emptySet()
    private fun toggle(key: String, value: String) { val items = selected(key).toMutableSet(); if (!items.add(value)) items.remove(value); val edit = prefs.edit().putStringSet(key, items); if (key == "distracting" && value !in items) for (prefix in listOf("day_","opens_","last_","lastElapsed_","lastBoot_")) edit.remove(prefix+value); edit.apply() }
    private fun row(parent: LinearLayout, title: String, subtitle: String? = null, action: () -> Unit): LinearLayout {
        val item = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = RetroTheme.border(this@MainActivity, palette); isClickable = true; isFocusable = true; setPadding(dp(7), dp(4), dp(7), dp(4)); minimumHeight = dp(48) }
        item.addView(RetroTheme.label(this, palette, title, 16f))
        if (subtitle != null) item.addView(RetroTheme.label(this, palette, subtitle, 12f))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) }; parent.addView(item, lp); item.setOnClickListener { action() }; return item
    }
    private fun text(parent: LinearLayout, s: String, size: Float = 14f): TextView = RetroTheme.label(this, palette, s, size).also { parent.addView(it) }
    private fun show(next: String) {
        tools.pause(); page = next; homeScroll=null; homeDate=null; homeBattery=null; palette = if(prefs.getBoolean("ultra",true)) RetroTheme.palettes[2] else RetroTheme.get(this); lastZen = zenRemaining() > 0
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(palette.bg); setPadding(dp(14), dp(10), dp(14), dp(10)) }
        window.statusBarColor = palette.bg; window.navigationBarColor = palette.bg
        window.decorView.systemUiVisibility = if (android.graphics.Color.luminance(palette.bg) > .5f) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        if (android.os.Build.VERSION.SDK_INT >= 30) { window.setDecorFitsSystemWindows(false); root.setOnApplyWindowInsetsListener { v, insets -> val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()); v.setPadding(dp(14)+bars.left, dp(10)+bars.top, dp(14)+bars.right, dp(10)+bars.bottom); insets } }
        status = text(root, "R E T R O O S  /  OFFLINE", 12f)
        clock = text(root, "", 34f).apply { gravity = Gravity.CENTER; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
        if(redesignedHome()) {
            status.visibility=View.GONE
            clock.textSize=if(homeStyle()==2) 52f else 66f
            clock.typeface=Typeface.create(if(homeStyle()==2) "monospace" else "sans-serif-light",Typeface.NORMAL)
            clock.setPadding(0,dp(14),0,0)
            clock.setOnClickListener { systemIntent(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)) }
            clock.contentDescription="Clock and alarms"
            homeDate=TextView(this).apply { textSize=14f; setTextColor(0xffaaaaaa.toInt()); gravity=Gravity.CENTER; visibility=if(prefs.getBoolean("homeDate",true)) View.VISIBLE else View.GONE }
            root.addView(homeDate)
            homeBattery=TextView(this).apply { textSize=12f; setTextColor(0xffaaaaaa.toInt()); gravity=Gravity.CENTER; setPadding(0,dp(4),0,dp(8)); visibility=if(prefs.getBoolean("homeBattery",true)) View.VISIBLE else View.GONE }
            root.addView(homeBattery)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true; if(redesignedHome()) isVerticalScrollBarEnabled=false }; root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        if(redesignedHome()) homeScroll=scroll
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; scroll.addView(body)
        setContentView(root); updateClock(); scheduleClockTick()
        if (lastZen && next !in setOf("home", "apps", "settings", "usage")) { text(body, "Launcher focus is active. Return home to access your allowed apps."); row(body, "HOME") { show("home") }; return }
        when (next) { "home" -> home(); "apps" -> drawer(); "settings" -> settings(); "customize" -> customize(); "rules" -> rules(); "zen" -> zen(); "usage" -> usage(); "notes" -> notes(); "calc" -> calc(); "schedule" -> schedule(); "tools" -> tools.menu(body, palette) { show(it) }; "tasks", "calendar", "timer", "dial", "expenses", "game", "intentions" -> tools.render(next, body, palette) { show(it) }; else -> home() }
        if (next != "home") row(body, "← HOME") { show("home") }
    }
    private fun updateClock() {
        if (!::clock.isInitialized) return
        val remaining = zenRemaining()
        clock.text = if (remaining > 0) formatTime(remaining) else SimpleDateFormat(if(redesignedHome() && prefs.getBoolean("home12h",false)) "h:mm a" else "HH:mm", Locale.getDefault()).format(Date())
        homeDate?.text=SimpleDateFormat("EEEE, MMMM d",Locale.getDefault()).format(Date())
        homeBattery?.let { val level=getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1; it.text=if(level in 0..100) "$level% battery" else "Battery unavailable" }
        status.text = if (remaining > 0) "FOCUS / LAUNCHER ONLY" else if (scheduleActive()) "SCHEDULE / LAUNCHER ONLY" else "R E T R O O S   /   OFFLINE"
        if (lastZen && remaining <= 0) { lastZen = false; show(page) }
    }
    private fun home() {
        if (prefs.getBoolean("ultra",true)) { ultraHome(); return }
        text(body, SimpleDateFormat("EEEE, dd MMM yyyy", Locale.getDefault()).format(Date()).uppercase(Locale.getDefault()), 13f).gravity = Gravity.CENTER
        if (zenRemaining() > 0) { text(body, "Focus session active. Only allowed apps appear here. Other Android routes remain available."); row(body, "END FOCUS", "Cancel launcher-only session") { endFocus(); show("home") }; row(body,"PHONE / SYSTEM DIALER") { try { startActivity(Intent(Intent.ACTION_DIAL)) } catch (_: Exception) { toast("Use Android Phone for calls.") } } }
        val pins = selected("pins")
        val visible = apps.filter { (it.key in pins) && it.key !in selected("hidden") && (zenRemaining() <= 0 || it.pkg in selected("allowed")) }
        if (visible.isEmpty() && zenRemaining() <= 0) text(body, "Long-press an app in ALL APPS to pin it here.")
        visible.forEach { app -> appRow(body, app) }
        row(body, "01  ALL APPS", "Search and manage applications") { show("apps") }
        if (zenRemaining() <= 0) {
            row(body, "02  FOCUS", "Timed launcher-only detox") { show("zen") }
            row(body, "03  NOTES") { show("notes") }; row(body, "04  CALCULATOR") { show("calc") }; row(body, "07  ESSENTIAL TOOLS") { show("tools") }; row(body, "08  DETOX SCHEDULE", if (scheduleActive()) "Schedule active" else "Work, sleep and custom hours") { show("schedule") }; prefs.getString("intention", "")?.takeIf { it.isNotBlank() }?.let { text(body, "TODAY / $it", 14f) }
        }
        row(body, "05  SCREEN TIME", "Optional on-device statistics") { show("usage") }
        row(body, "06  SETTINGS", "Themes, privacy and keyboard") { show("settings") }
    }
    private fun appRow(parent: LinearLayout, app: App) {
        val restricted = isStrictRestricted(app) || app.pkg in selected("distracting")
        val info = listOfNotNull(if (restricted) "Mindful access" else null, if (app.pkg in selected("allowed")) "Focus allowed" else null).joinToString(" · ").takeIf { it.isNotEmpty() }
        row(parent, app.label, info) { dispatchApp(app) }.setOnLongClickListener { manage(app); true }
    }
    private fun drawer() {
        val search = EditText(this).apply { hint = "Search apps"; setTextColor(palette.fg); setHintTextColor(palette.fg); setSingleLine(true); background = RetroTheme.border(this@MainActivity, palette); setPadding(dp(12), dp(10), dp(12), dp(10)) }; body.addView(search)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; body.addView(list)
        fun fill(q: String) { list.removeAllViews(); apps.filter { it.key !in selected("hidden") && (zenRemaining() <= 0 || it.pkg in selected("allowed")) && it.label.contains(q, true) }.forEach { appRow(list, it) }; if (list.childCount == 0) text(list, "No matching apps.") }
        search.addTextChangedListener(object : TextWatcher { override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {} ; override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { searchDraft = s.toString(); fill(searchDraft) }; override fun afterTextChanged(s: Editable?) {} }); search.setText(searchDraft); fill(searchDraft)
    }
    private fun manage(app: App) {
        if (commitment.state().enabled) { AlertDialog.Builder(this).setTitle(app.label).setItems(arrayOf("Add to strict entertainment restrictions","Cancel")) { _,i -> if(i==0) { if(commitment.add(app.pkg)) toast("Restriction added") else toast("Cannot restrict protected app"); show(page) } }.show(); return }
        if (zenRemaining() > 0) { toast("End focus to edit app rules."); return }
        val items = arrayOf("${if (app.key in selected("pins")) "Unpin" else "Pin"} on home", "${if (app.key in selected("hidden")) "Unhide" else "Hide"} app", "${if (app.pkg in selected("distracting")) "Remove" else "Enable"} mindful access", "${if (app.pkg in selected("allowed")) "Remove from" else "Add to"} focus allowlist")
        AlertDialog.Builder(this).setTitle(app.label).setItems(items) { _, index -> when (index) { 0 -> toggle("pins", app.key); 1 -> toggle("hidden", app.key); 2 -> toggle("distracting", app.pkg); 3 -> toggle("allowed", app.pkg) }; show(page) }.setNegativeButton("Cancel", null).show()
    }
    // The fallback is process-local, never a device identifier and never transmitted.
    private fun bootId() = BootIdentity.of(this)
    private fun launch(app: App): Boolean = try {
        if(app.user == android.os.Process.myUserHandle()) startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else getSystemService(android.content.pm.LauncherApps::class.java)!!.startMainActivity(app.component,app.user,null,null); true
    } catch (_: Exception) { toast("Unable to open app."); refreshApps(); show(page); false }
    private fun localDay() = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(System.currentTimeMillis()))
    private fun countToday(app: App, day: String): Int = if (prefs.getString("day_${app.pkg}", "") == day) prefs.getInt("opens_${app.pkg}", 0).coerceAtLeast(0) else 0
    private fun usageOptedIn() = prefs.getBoolean("usageOptIn", false)
    private fun restriction(app: App): String? {
        if (zenRemaining() > 0) return if (app.pkg in selected("allowed")) null else "Blocked in launcher focus."
        scheduledRestriction(app)?.let { return it }
        if (app.pkg !in selected("distracting")) return null
        val max = prefs.getInt("openingLimit", 5)
        if (max > 0 && countToday(app, localDay()) >= max) return "Today's launcher opening limit reached."
        val shared = prefs.getInt("sharedOpenLimit", 0)
        if (OfflineCore.sharedLimitReached(sharedCount(localDay()), shared)) return "Shared daily opening limit reached."
        val budget = prefs.getInt("minuteLimit", 30)
        val sharedMinutes = prefs.getInt("sharedMinuteLimit", 0)
        if (usageOptedIn() && (budget > 0 || sharedMinutes > 0)) {
            val stats = todayUsage()
            if (stats == null || stats.isEmpty()) {
                if (!prefs.getBoolean("allowUnavailableUsage", false)) return "Usage data unavailable. Check Usage Access or change the fallback rule."
            } else {
                if (budget > 0 && (stats[app.pkg] ?: 0L) >= budget * 60000L) return "Today's usage budget reached."
                if (sharedMinutes > 0 && OfflineCore.sumMinutes(stats.filterKeys { it in selected("distracting") }.values) >= sharedMinutes * 60000L) return "Shared daily usage budget reached."
            }
        }
        val cool = prefs.getInt("cooldown", 0) * 60000L
        val last = prefs.getLong("lastElapsed_${app.pkg}", -1L)
        if (cool > 0 && last >= 0 && prefs.getString("lastBoot_${app.pkg}", "") == bootId()) {
            val elapsed = SystemClock.elapsedRealtime() - last
            if (elapsed in 0 until cool) return "Cooldown: ${ceil((cool - elapsed)/60000.0).toInt()} min left."
        }
        return null
    }
    private fun open(app: App) {
        if (!active || delayDialog?.isShowing == true) return
        restriction(app)?.let { toast(it); return }
        // Explicit focus allowlist takes precedence over mindful rules during focus.
        if (zenRemaining() > 0 || app.pkg !in selected("distracting")) { launch(app); return }
        val count = countToday(app, localDay())
        val delay = prefs.getInt("delay", 10).coerceIn(0, 60)
        val dialog = AlertDialog.Builder(this).setTitle("Why ${app.label}?\nLauncher openings today: $count").setSingleChoiceItems(arrayOf("Reply to a message", "Specific task", "Planned entertainment"), -1, null).setNegativeButton("Go back", null).setPositiveButton("Continue", null).create()
        dialog.show(); delayDialog = dialog; val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE); button.isEnabled = false
        val end = SystemClock.elapsedRealtime() + delay * 1000L
        val tick = object : Runnable { override fun run() { if (!dialog.isShowing || !active) return; val left = ceil((end - SystemClock.elapsedRealtime()).coerceAtLeast(0L) / 1000.0).toInt(); button.text = if (left > 0) "Wait ${left}s" else "Open"; button.isEnabled = left == 0 && dialog.listView.checkedItemPosition >= 0; handler.postDelayed(this, 200) } }
        handler.post(tick)
        dialog.setOnDismissListener { handler.removeCallbacks(tick); if (delayDialog === dialog) delayDialog = null }
        button.setOnClickListener {
            if (!active || !dialog.isShowing || SystemClock.elapsedRealtime() < end || dialog.listView.checkedItemPosition < 0) return@setOnClickListener
            val blocked = restriction(app)
            dialog.dismiss()
            if (blocked != null) { toast(blocked); return@setOnClickListener }
            val day = localDay(); val currentCount = countToday(app, day)
            val shouldCount = zenRemaining() <= 0 && app.pkg in selected("distracting")
            if (launch(app) && shouldCount) {
                val edit = prefs.edit()
                if (prefs.getInt("openingLimit", 5) > 0 || prefs.getInt("sharedOpenLimit", 0) > 0) edit.putString("day_${app.pkg}", day).putInt("opens_${app.pkg}", (currentCount.toLong()+1).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
                if (prefs.getInt("cooldown", 0) > 0) edit.putLong("lastElapsed_${app.pkg}", SystemClock.elapsedRealtime()).putString("lastBoot_${app.pkg}", bootId())
                edit.apply()
            }
        }
    }
    private fun zenRemaining(): Long {
        if (prefs.getString("zenBoot", "") != bootId()) return 0L
        return (prefs.getLong("zenEnd", 0L) - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
    }
    private fun startFocus(duration: Long) { prefs.edit().putLong("zenEnd", SystemClock.elapsedRealtime()+duration).putString("zenBoot", bootId()).apply() }
    private fun endFocus() { prefs.edit().remove("zenEnd").remove("zenBoot").remove("zenWall").apply() }
    private fun formatTime(ms: Long): String { val seconds = ceil(ms / 1000.0).toLong(); return String.format(Locale.ROOT, "%02d:%02d:%02d", seconds/3600, seconds/60%60, seconds%60) }
    private fun sharedCount(day: String): Int = selected("distracting").fold(0L) { total, pkg ->
        (total + if (prefs.getString("day_$pkg", "") == day) prefs.getInt("opens_$pkg",0).coerceAtLeast(0) else 0).coerceAtMost(Int.MAX_VALUE.toLong())
    }.toInt()
    private fun scheduleActive(): Boolean = prefs.getBoolean("scheduleEnabled", false) && OfflineCore.scheduled(java.time.LocalDateTime.now(), prefs.getInt("scheduleStart",1320), prefs.getInt("scheduleEnd",420), prefs.getInt("scheduleDays",127))
    private fun scheduledRestriction(app: App): String? = OfflineCore.scheduleMessage(scheduleActive(), prefs.getBoolean("scheduleAllowOnly",false), app.pkg in selected("allowed"), app.pkg in selected("distracting"))
    private fun schedule() {
        text(body,"SCHEDULED DETOX",24f); text(body,"Local time. Applies at launch only. Allowlisted apps are exempt. You can always change the schedule or exit RetroOS.")
        row(body,"Schedule: ${if (prefs.getBoolean("scheduleEnabled",false)) "ON" else "OFF"}") { prefs.edit().putBoolean("scheduleEnabled",!prefs.getBoolean("scheduleEnabled",false)).apply(); show("schedule") }
        row(body,"Preset: WORK / 09:00–17:00 weekdays") { prefs.edit().putInt("scheduleStart",540).putInt("scheduleEnd",1020).putInt("scheduleDays",31).putBoolean("scheduleAllowOnly",false).putBoolean("scheduleEnabled",true).apply(); show("schedule") }
        row(body,"Preset: BEDTIME / 22:00–07:00 daily") { prefs.edit().putInt("scheduleStart",1320).putInt("scheduleEnd",420).putInt("scheduleDays",127).putBoolean("scheduleAllowOnly",true).putBoolean("scheduleEnabled",true).apply(); show("schedule") }
        val start = prefs.getInt("scheduleStart",1320); val end = prefs.getInt("scheduleEnd",420)
        row(body,"Hours: ${OfflineCore.minuteLabel(start)} – ${OfflineCore.minuteLabel(end)}") {
            val fields=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(16),dp(8),dp(16),dp(8)) }; val a=EditText(this).apply { hint="Start HH:MM"; setText(OfflineCore.minuteLabel(start)); setSingleLine(true) }; val b=EditText(this).apply { hint="End HH:MM"; setText(OfflineCore.minuteLabel(end)); setSingleLine(true) }; fields.addView(a); fields.addView(b)
            val dialog=AlertDialog.Builder(this).setTitle("Local time (24-hour)").setView(fields).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create(); dialog.show(); dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { val x=OfflineCore.parseClock(a.text.toString()); val y=OfflineCore.parseClock(b.text.toString()); if(x==null || y==null || x==y) { toast("Enter two different valid times.") } else { prefs.edit().putInt("scheduleStart",x).putInt("scheduleEnd",y).apply(); dialog.dismiss(); show("schedule") } }
        }
        val days=prefs.getInt("scheduleDays",127); row(body,"Days: ${if(days==127) "Every day" else if(days==31) "Weekdays" else "Custom"}") { val chosen=BooleanArray(7) { (days and (1 shl it))!=0 }; AlertDialog.Builder(this).setTitle("Start days").setMultiChoiceItems(arrayOf("Mon","Tue","Wed","Thu","Fri","Sat","Sun"),chosen) { _,i,v -> chosen[i]=v }.setNegativeButton("Cancel",null).setPositiveButton("Save") { _,_ -> val mask=chosen.indices.filter { chosen[it] }.fold(0) { a,i -> a or (1 shl i) }; if(mask==0) toast("Choose at least one day") else { prefs.edit().putInt("scheduleDays",mask).apply(); show("schedule") } }.show() }
        row(body,"Scope: ${if(prefs.getBoolean("scheduleAllowOnly",false)) "ALLOWLIST ONLY" else "DISTRACTING APPS"}") { prefs.edit().putBoolean("scheduleAllowOnly",!prefs.getBoolean("scheduleAllowOnly",false)).apply(); show("schedule") }
        row(body,"EDIT ALLOWLIST / DISTRACTIONS","Long press apps in drawer") { show("apps") }; text(body,if(scheduleActive()) "Schedule is active now." else "Schedule is not active now.")
    }
    private fun zen() {
        text(body, "FOCUS SESSION", 24f); text(body, "This is a launcher-only restriction, not a device lock. Calls, notifications and Android settings still work. You can always exit. Restarting the phone ends this session.")
        row(body, "EDIT ALLOWED APPS", "Long press any app in the drawer to allow it.") { show("apps") }
        for (minutes in listOf(15,30,60,120,240)) row(body, "START $minutes MIN") { AlertDialog.Builder(this).setTitle("Start focus?").setMessage("Only allowed apps appear in RetroOS until the timer ends. This does not block other ways of launching apps.").setNegativeButton("Cancel", null).setPositiveButton("Start") { _, _ -> val duration = minutes*60000L; startFocus(duration); show("home") }.show() }
    }
    private fun choose(title: String, key: String, values: List<Int>, suffix: String, default: Int) { AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(values.map { if (it == 0) "Off" else "$it $suffix" }.toTypedArray(), values.indexOf(prefs.getInt(key,default))) { d, index -> val edit = prefs.edit().putInt(key,values[index]); if (values[index] == 0) { val prefixes = when(key) { "openingLimit", "sharedOpenLimit" -> if (prefs.getInt(if (key == "openingLimit") "sharedOpenLimit" else "openingLimit", if (key == "openingLimit") 0 else 5) == 0) listOf("day_","opens_") else emptyList(); "cooldown" -> listOf("last_","lastElapsed_","lastBoot_"); else -> emptyList() }; for (stored in prefs.all.keys) if (prefixes.any { stored.startsWith(it) }) edit.remove(stored) }; edit.apply(); d.dismiss(); show(page) }.setNegativeButton("Cancel",null).show() }
    private fun rules() {
        text(body,"MINDFUL ACCESS",24f); text(body,"Applies only to apps opened from RetroOS. Use long press to mark distracting apps.")
        row(body,"Opening delay: ${prefs.getInt("delay",10)} sec") { choose("Opening delay","delay",listOf(0,5,10,15,30,60),"seconds",10) }
        row(body,"Daily openings: ${prefs.getInt("openingLimit",5)} (0 = off)") { choose("Daily openings","openingLimit",listOf(0,2,3,5,10,20),"openings",5) }
        row(body,"Daily usage budget: ${prefs.getInt("minuteLimit",30)} min", "Requires optional Usage Access; ignored when monitoring is off") { choose("Daily budget","minuteLimit",listOf(0,5,10,15,20,30,60),"minutes",30) }
        row(body,"If usage data unavailable: ${if (prefs.getBoolean("allowUnavailableUsage",false)) "ALLOW" else "BLOCK"}", "Only when opted in; other rules still apply") { prefs.edit().putBoolean("allowUnavailableUsage",!prefs.getBoolean("allowUnavailableUsage",false)).apply(); show("rules") }
        row(body,"Shared daily openings: ${prefs.getInt("sharedOpenLimit",0)} (0 = off)") { choose("Combined openings","sharedOpenLimit",listOf(0,3,5,10,15,20,30),"openings",0) }
        row(body,"Shared usage budget: ${prefs.getInt("sharedMinuteLimit",0)} min", "Across all distracting apps; optional Usage Access") { choose("Combined budget","sharedMinuteLimit",listOf(0,15,30,45,60,90,120),"minutes",0) }
        row(body,"CLEAR DETOX COUNTERS") { AlertDialog.Builder(this).setTitle("Clear all opening and cooldown counters?").setNegativeButton("Cancel",null).setPositiveButton("Clear") { _,_ -> val edit=prefs.edit(); prefs.all.keys.filter { k -> listOf("day_","opens_","lastElapsed_","lastBoot_").any { k.startsWith(it) } }.forEach { edit.remove(it) }; edit.apply(); show("rules") }.show() }
        row(body,"Cooldown: ${prefs.getInt("cooldown",0)} min") { choose("Cooldown","cooldown",listOf(0,1,5,10,15,30),"minutes",0) }
    }
    private fun hasUsage(): Boolean {
        if (!usageOptedIn()) return false
        return try { val ops = getSystemService(APP_OPS_SERVICE) as? AppOpsManager; ops?.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED } catch (_: Exception) { false }
    }
    private fun todayUsage(): Map<String, Long>? {
        if (!hasUsage()) return null
        return try {
            val begin = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY,0); set(Calendar.MINUTE,0); set(Calendar.SECOND,0); set(Calendar.MILLISECOND,0) }.timeInMillis
            val manager = getSystemService(USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
            manager.queryAndAggregateUsageStats(begin,System.currentTimeMillis())?.mapValues { it.value.totalTimeInForeground }?.takeIf { it.isNotEmpty() }
        } catch (_: Exception) { null }
    }
    private fun usage() {
        text(body,"SCREEN TIME",24f); text(body,"Android-reported foreground usage; estimates may be imprecise. RetroOS does not store a copy of Android's usage history.")
        if (!hasUsage()) { row(body,"ENABLE OPTIONAL USAGE ACCESS","Off by default. No internet or data uploads.") { AlertDialog.Builder(this).setTitle("Allow local usage statistics?").setMessage("RetroOS can read Android's app usage totals for this dashboard and launcher budgets. Nothing is uploaded. Disable anytime.").setNegativeButton("Cancel",null).setPositiveButton("Continue") { _,_ -> prefs.edit().putBoolean("usageOptIn",true).apply(); openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS) }.show() } }
        else { val stats = todayUsage(); if (stats == null) text(body,"Usage data unavailable. Check again later.") else { val labels = apps.associate { it.pkg to it.label }; val visible = stats.filterKeys { it in labels }.filterValues { it > 0L }; text(body,"Today / visible apps: ${visible.values.sum()/60000} min",18f); visible.entries.sortedByDescending { it.value }.take(30).forEach { text(body,"${labels[it.key]}  /  ${it.value/60000} min") } } }
        row(body,"DISABLE RETROOS USAGE MONITORING") { prefs.edit().putBoolean("usageOptIn",false).apply(); show("usage") }; row(body,"ANDROID USAGE ACCESS SETTINGS") { openSettings(Settings.ACTION_USAGE_ACCESS_SETTINGS) }
    }
    private fun openSettings(action: String) { try { startActivity(Intent(action)) } catch (_: Exception) { toast("Settings unavailable on this device.") } }
    private fun settings() {
        text(body,"SETTINGS",24f)
        row(body,"HOME CUSTOMIZATION","Layouts, shortcuts, clock and gestures") { show("customize") }
        row(body,"ESSENTIAL TOOLS") { show("tools") }
        row(body,"NOTES") { show("notes") }; row(body,"CALCULATOR") { show("calc") }; row(body,"SCREEN TIME") { show("usage") }
        row(body,"STRICT COMMITMENT","Shared entertainment wallet and 24-hour protection") { strictSettings() }
        row(body,"Ultra Minimal: ${if(prefs.getBoolean("ultra",true)) "ON" else "OFF"}") { prefs.edit().putBoolean("ultra",!prefs.getBoolean("ultra",true)).apply(); show("home") }
        row(body,"GUARD ACCESSIBILITY SETTINGS","Optional companion; Android controls enable and disable") { openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) }
        row(body,"ANDROID SETTINGS / RECOVERY") { openSettings(Settings.ACTION_SETTINGS) }
        row(body,"SET DEFAULT HOME") { if (android.os.Build.VERSION.SDK_INT >= 29) { val roles = getSystemService(RoleManager::class.java); if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) try { startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME),1) } catch (_: Exception) { openSettings(Settings.ACTION_HOME_SETTINGS) } else openSettings(Settings.ACTION_HOME_SETTINGS) } else openSettings(Settings.ACTION_HOME_SETTINGS) }
        row(body,"ENABLE RETRO KEYBOARD","Android requires manual approval") { openSettings(Settings.ACTION_INPUT_METHOD_SETTINGS) }
        row(body,"SELECT KEYBOARD") { (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.showInputMethodPicker() }
        row(body,"THEME: ${palette.name}") { AlertDialog.Builder(this).setTitle("Theme").setItems(RetroTheme.palettes.map { it.name }.toTypedArray()) { _, i -> prefs.edit().putInt("theme",i).apply(); show(page) }.setNegativeButton("Cancel",null).show() }
        if (zenRemaining() <= 0 && !commitment.state().enabled) { row(body,"DETOX RULES") { show("rules") }; row(body,"HIDDEN APPS") { val hidden = apps.filter { it.key in selected("hidden") }; if (hidden.isEmpty()) toast("No hidden apps.") else AlertDialog.Builder(this).setTitle("Tap to unhide").setItems(hidden.map{it.label}.toTypedArray()) { _,i -> toggle("hidden",hidden[i].key); show(page) }.show() } }
        row(body,"ERASE LOCAL DATA", "Resets layout, notes and legacy counters; strict commitment is retained") { AlertDialog.Builder(this).setTitle("Erase local data?").setMessage("This also disables RetroOS usage monitoring. Android's own usage history and permissions are separate.").setNegativeButton("Cancel",null).setPositiveButton("Erase") { _,_ -> prefs.edit().clear().commit(); tools.reset(); searchDraft=""; calcA=""; calcB=""; calcResult="Result: —"; show("home") }.show() }
        text(body,"PRIVACY / No ads, network permission, analytics SDKs, keyboard logs or cloud storage. Usage monitoring is optional. Opening counts and cooldown timestamps are stored locally only when their respective rules are enabled for distracting apps.",13f)
        row(body,"ANDROID NOTIFICATION SETTINGS","Use Android to silence nonessential notifications") { try { startActivity(Intent("android.settings.NOTIFICATION_SETTINGS")) } catch (_: Exception) { openSettings(Settings.ACTION_SETTINGS) } }
        row(body,"ANDROID DO NOT DISTURB","Manage exceptions and schedules in Android") { openSettings("android.settings.ZEN_MODE_SETTINGS") }
        text(body,"v2.0.0 / candidate · strict rules apply to RetroOS launches only",12f)
    }

    private fun isStrictRestricted(app: App): Boolean = StrictPolicy.restricted(app.pkg,commitment.extra())
    private fun dispatchApp(app: App) {
        if(!active || delayDialog?.isShowing == true) return
        val s=commitment.state()
        if(app.pkg in StrictPolicy.exempt) { launch(app); return }
        if(s.enabled) { if(isStrictRestricted(app)) strictOpen(app) else launch(app); return }
        open(app)
    }
    private fun systemIntent(intent: Intent) {
        try { startActivity(intent) } catch (_: Exception) { toast("Unavailable. Use Android system apps.") }
    }
    private data class HomeTile(val name:String,val glyph:String,val action:()->Unit,val hold:(()->Unit)?=null)
    private fun homeLabel(value:String,size:Float,center:Boolean=true):TextView = TextView(this).apply {
        text=value; textSize=size; setTextColor(palette.fg); gravity=if(center) Gravity.CENTER else Gravity.CENTER_VERTICAL
        typeface=Typeface.create(if(homeStyle()==2) "monospace" else "sans-serif",Typeface.NORMAL)
        setPadding(dp(8),dp(4),dp(8),dp(4))
    }
    private fun tile(parent:LinearLayout,t:HomeTile,index:Int,grid:Boolean) {
        val item=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; gravity=if(grid) Gravity.CENTER else Gravity.CENTER_VERTICAL
            minimumHeight=dp(if(grid) 74 else 48); setPadding(dp(5),dp(4),dp(5),dp(4)); isClickable=true; isFocusable=true
            if(homeStyle()==2) background=RetroTheme.border(this@MainActivity,palette)
        }
        if(grid) item.addView(HomeGlyph(this,t.glyph,palette.fg),LinearLayout.LayoutParams(dp(28),dp(28)))
        val name=homeLabel(if(homeStyle()==2) String.format(Locale.ROOT,"%02d  %s",index+1,t.name) else t.name,homeFont().toFloat(),grid).apply { maxLines=2; ellipsize=TextUtils.TruncateAt.END }
        item.addView(name,LinearLayout.LayoutParams(-1,-2))
        item.setOnClickListener { t.action() }; if(t.hold!=null) item.setOnLongClickListener { t.hold.invoke(); true }
        val lp=if(grid) LinearLayout.LayoutParams(0,-2,1f) else LinearLayout.LayoutParams(-1,-2)
        lp.setMargins(dp(3),dp(2),dp(3),dp(2)); parent.addView(item,lp)
    }
    private fun ultraHome() {
        val s=commitment.state()
        val tiles=mutableListOf(
            HomeTile("Phone","phone",{systemIntent(Intent(Intent.ACTION_DIAL))}),
            HomeTile("Messages","message",{systemIntent(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MESSAGING))}),
            HomeTile("Camera","camera",{systemIntent(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))}),
            HomeTile("Clock","clock",{systemIntent(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS))})
        )
        for(i in 0..3) {
            val key=prefs.getString("slot_$i","")
            val app=apps.firstOrNull { it.key==key }
            val name=if(app!=null) prefs.getString("slotName_$i",null)?.takeIf{it.isNotBlank()} ?: app.label else if(key.isNullOrEmpty()) "+ Add app" else "+ Replace unavailable app"
            tiles.add(HomeTile(name,if(app==null) "plus" else HomeDesign.glyph(app.pkg),{if(app!=null) dispatchApp(app) else editSlot(i)},{if(app!=null) slotMenu(i) else editSlot(i)}))
        }
        body.gravity=Gravity.CENTER_HORIZONTAL
        val grid=homeStyle()==0
        if(grid) {
            for(i in tiles.indices step 2) {
                val line=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
                body.addView(line,LinearLayout.LayoutParams(-1,-2))
                tile(line,tiles[i],i,true); tile(line,tiles[i+1],i+1,true)
            }
        } else tiles.forEachIndexed { i,t -> tile(body,t,i,false) }
        if(prefs.getBoolean("homeStats",false)) {
            if(s.enabled) body.addView(homeLabel("Entertainment remaining: ${(StrictPolicy.BUDGET-s.spent)/60000} min · ${s.count}/5 sessions",12f))
            if(s.cooldown>s.now && s.enabled) body.addView(homeLabel("Cooldown: ${ceil((s.cooldown-s.now)/60000.0).toInt()} min",12f))
            body.addView(homeLabel(if(s.enabled) "Strict commitment active" else "Strict commitment off",12f))
        }
        val blank=View(this).apply {
            contentDescription="Home customization area"; isClickable=true; isFocusable=true
            setOnLongClickListener { show("customize"); true }
            val detector=GestureDetector(this@MainActivity,object:GestureDetector.SimpleOnGestureListener(){
                override fun onDown(e:MotionEvent)=true
                override fun onSingleTapConfirmed(e:MotionEvent):Boolean { performClick(); return true }
                override fun onDoubleTap(e:MotionEvent):Boolean { requestHomeAction("lock"); return true }
                override fun onLongPress(e:MotionEvent) { performLongClick() }
            })
            setOnTouchListener { _,e -> detector.onTouchEvent(e); true }
        }
        body.addView(blank,LinearLayout.LayoutParams(-1,dp(40),1f))
        val all=homeLabel("⌃  All apps",15f).apply { minimumHeight=dp(48); isClickable=true; isFocusable=true; setOnClickListener { searchDraft=""; show("apps") } }
        body.addView(all,LinearLayout.LayoutParams(-1,-2))
        val settings=homeLabel("Settings",13f).apply { minimumHeight=dp(48); isClickable=true; isFocusable=true; setOnClickListener { show("settings") }; setOnLongClickListener { show("customize"); true } }
        body.addView(settings,LinearLayout.LayoutParams(-1,-2))
    }
    private fun editSlot(i:Int) {
        refreshApps()
        val current=apps.filter { a -> (0..3).none { j -> j!=i && prefs.getString("slot_$j","")==a.key } }
        val names=arrayOf("Remove shortcut")+current.map { it.label }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Choose app for slot ${i+1}").setItems(names) { _,index ->
            val edit=prefs.edit().remove("slotName_$i")
            if(index==0) edit.remove("slot_$i") else edit.putString("slot_$i",current[index-1].key)
            edit.apply(); show("home")
        }.setNegativeButton("Cancel",null).show()
    }
    private fun slotMenu(i:Int) {
        AlertDialog.Builder(this).setTitle("Edit shortcut").setItems(arrayOf("Replace app","Rename shortcut","Move to another slot","Remove shortcut")) { _,choice ->
            when(choice) {
                0 -> editSlot(i)
                1 -> {
                    val field=EditText(this).apply { setSingleLine(true); setSelectAllOnFocus(true); filters=arrayOf(android.text.InputFilter.LengthFilter(32)); setText(prefs.getString("slotName_$i",apps.firstOrNull{it.key==prefs.getString("slot_$i","")}?.label ?: "")); contentDescription="Shortcut name" }
                    val dialog=AlertDialog.Builder(this).setTitle("Rename shortcut").setView(field).setPositiveButton("Save") { _,_ -> val name=field.text.toString().trim(); val edit=prefs.edit(); if(name.isEmpty()) edit.remove("slotName_$i") else edit.putString("slotName_$i",name); edit.apply(); show("home") }.setNeutralButton("Use app name") { _,_ -> prefs.edit().remove("slotName_$i").apply(); show("home") }.setNegativeButton("Cancel",null).create()
                    dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
                    dialog.show(); field.requestFocus(); field.selectAll()
                }
                2 -> {
                    val targets=(0..3).filter{it!=i}
                    AlertDialog.Builder(this).setTitle("Move to slot").setItems(targets.map{"Slot ${it+1}"}.toTypedArray()) { _,idx ->
                        val j=targets[idx]; val edit=prefs.edit()
                        for(prefix in listOf("slot_","slotName_")) {
                            val a=prefs.getString(prefix+i,null); val b=prefs.getString(prefix+j,null)
                            if(a==null) edit.remove(prefix+j) else edit.putString(prefix+j,a)
                            if(b==null) edit.remove(prefix+i) else edit.putString(prefix+i,b)
                        }
                        edit.apply(); show("home")
                    }.setNegativeButton("Cancel",null).show()
                }
                3 -> { prefs.edit().remove("slot_$i").remove("slotName_$i").apply(); show("home") }
            }
        }.setNegativeButton("Cancel",null).show()
    }
    private fun customize() {
        text(body,"HOME CUSTOMIZATION",24f)
        val styles=HomeDesign.styles
        row(body,"Layout: ${styles[homeStyle()]}") { AlertDialog.Builder(this).setTitle("Home layout").setSingleChoiceItems(styles.toTypedArray(),homeStyle()) { d,i -> prefs.edit().putInt("homeStyle",i).apply(); d.dismiss(); show("customize") }.setNegativeButton("Cancel",null).show() }
        val fonts=listOf("Small","Medium","Large")
        row(body,"Font: ${fonts[prefs.getInt("homeFont",1).coerceIn(0,2)]}") { AlertDialog.Builder(this).setTitle("Font size").setSingleChoiceItems(fonts.toTypedArray(),prefs.getInt("homeFont",1).coerceIn(0,2)) { d,i -> prefs.edit().putInt("homeFont",i).apply(); d.dismiss(); show("customize") }.setNegativeButton("Cancel",null).show() }
        fun option(label:String,key:String,default:Boolean,subtitle:String?=null) {
            row(body,"$label: "+if(prefs.getBoolean(key,default)) "ON" else "OFF",subtitle) { prefs.edit().putBoolean(key,!prefs.getBoolean(key,default)).apply(); show("customize") }
        }
        option("12-hour clock","home12h",false)
        option("Show date","homeDate",true)
        option("Show battery","homeBattery",true)
        option("Show detox statistics","homeStats",false)
        option("Double-tap lock","homeDoubleLock",false,"Requires optional enabled Guard")
        text(body,"Swipe up for apps. Swipe down for notifications with Guard; otherwise use the system status bar. Long press blank space to customize.",13f)
        row(body,"PREVIEW HOME") { show("home") }
    }
    private fun strictSettings() {
        val s=commitment.state()
        AlertDialog.Builder(this).setTitle("Strict Commitment")
            .setMessage(if(s.enabled) "30 minutes shared · 15-minute cooldown after return · five sessions per day. Full requested duration reserved. Cannot end another app or observe all exits. Guard can enforce authorized session expiry when separately installed and enabled. "+if(s.pending>=0) "Disable requested; ${ceil((s.pending-s.now).coerceAtLeast(0)/3600000.0).toInt()} hours remain." else "Weakening requires 24 hours." else "Strict commitment is off. Enable immediately.")
            .setPositiveButton(if(s.enabled) if(s.pending>=0) "Cancel disable request" else "Request disable" else "Enable") { _,_ -> if(!s.enabled) commitment.enable() else if(s.pending>=0) commitment.cancelDisable() else commitment.requestDisable(); show("settings") }
            .setNeutralButton("Add restricted app") { _,_ -> val list=apps.filter { it.pkg !in StrictPolicy.exempt }.distinctBy { it.pkg }; AlertDialog.Builder(this).setTitle("Add restriction").setItems(list.map { it.label }.toTypedArray()) { _,i -> commitment.add(list[i].pkg); show("settings") }.setNegativeButton("Cancel",null).show() }
            .setNegativeButton("Close",null).show()
    }
    private fun strictOpen(app: App) {
        val s=commitment.state()
        if(!s.healthy || s.active || s.cooldown>s.now || s.count>=5 || StrictPolicy.remaining(StrictPolicy.BUDGET,s.spent)<StrictPolicy.MINUTE) { toast(if(s.cooldown>s.now) "Cooldown: ${ceil((s.cooldown-s.now)/60000.0).toInt()} min left" else "No entertainment session available."); return }
        val choices=listOf(1,2,5,10,15).filter { it*StrictPolicy.MINUTE<=StrictPolicy.remaining(StrictPolicy.BUDGET,s.spent) }
        var chosen=-1
        val dialog=AlertDialog.Builder(this).setTitle("Open ${app.label} intentionally?")
            .setSingleChoiceItems(choices.map { "$it min · reserve full time" }.toTypedArray(),-1) { _,i -> chosen=i }
            .setNegativeButton("Return home",null).setPositiveButton("Wait",null).create()
        dialog.show(); delayDialog=dialog
        val btn=dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        btn.isEnabled=false
        val end=SystemClock.elapsedRealtime()+StrictPolicy.delay(s.count)
        val tick=object:Runnable { override fun run() { if(!active || !dialog.isShowing) return; val left=ceil((end-SystemClock.elapsedRealtime()).coerceAtLeast(0)/1000.0).toInt(); btn.text=if(left>0) "Wait ${left}s" else "Open"; btn.isEnabled=left==0 && chosen in choices.indices; handler.postDelayed(this,250) } }
        dialog.setOnDismissListener { handler.removeCallbacks(tick); if(delayDialog===dialog) delayDialog=null }
        handler.post(tick)
        btn.setOnClickListener {
            if(!active || !dialog.isShowing || SystemClock.elapsedRealtime()<end || chosen !in choices.indices) return@setOnClickListener
            val before=commitment.reserve(app.pkg,choices[chosen]*StrictPolicy.MINUTE)
            dialog.dismiss()
            if(before==null) { toast("Session unavailable"); return@setOnClickListener }
            if(!launch(app)) commitment.failedLaunch(before)
        }
    }

    private fun notes() { text(body,"NOTES",24f); val edit = EditText(this).apply { setText(prefs.getString("note","")); hint="Write a note…"; setTextColor(palette.fg); setHintTextColor(palette.fg); gravity=Gravity.TOP; minLines=7; background=RetroTheme.border(this@MainActivity,palette) }; body.addView(edit); watch(edit) { prefs.edit().putString("note",it).apply() }; text(body,"Autosaved on this device.",12f); row(body,"SAVE") { prefs.edit().putString("note",edit.text.toString()).apply(); toast("Saved locally") }; row(body,"CLEAR NOTE") { edit.setText(""); prefs.edit().remove("note").apply() } }
    private fun calc() { text(body,"CALCULATOR",24f); val a = EditText(this); val b = EditText(this); for (v in listOf(a,b)) { v.inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED; v.setTextColor(palette.fg); v.setHintTextColor(palette.fg); v.hint=if(v===a) "First number" else "Second number"; body.addView(v) }; a.setText(calcA); b.setText(calcB); watch(a) { calcA = it }; watch(b) { calcB = it }; val result=text(body,calcResult,24f); for (op in listOf("+","−","×","÷")) row(body,op) { val x=a.text.toString().toDoubleOrNull(); val y=b.text.toString().toDoubleOrNull(); result.text=if(x==null || y==null || (op=="÷" && y==0.0)) "Invalid input" else "Result: ${when(op){"+"->x+y;"−"->x-y;"×"->x*y;else->x/y}}"; calcResult = result.text.toString() } }
}
