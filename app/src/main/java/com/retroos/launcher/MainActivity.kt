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
    private data class App(val label: String, val component: ComponentName) { val key get() = component.flattenToString(); val pkg get() = component.packageName }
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
    private val ticker = object : Runnable { override fun run() { if (!active) return; updateClock(); scheduleClockTick() } }
    private fun scheduleClockTick() { handler.removeCallbacks(ticker); if (active) handler.postDelayed(ticker, OfflineCore.clockRefreshDelay(System.currentTimeMillis(), zenRemaining())) }
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); prefs = RetroTheme.prefs(this); tools = LocalTools(this, prefs); migrate(); searchDraft = savedInstanceState?.getString("search", "") ?: ""; calcA = savedInstanceState?.getString("calcA", "") ?: ""; calcB = savedInstanceState?.getString("calcB", "") ?: ""; calcResult = savedInstanceState?.getString("calcResult", "Result: —") ?: "Result: —"; show(savedInstanceState?.getString("page") ?: "home") }
    override fun onSaveInstanceState(outState: Bundle) { outState.putString("page", page); outState.putString("search", searchDraft); outState.putString("calcA",calcA); outState.putString("calcB",calcB); outState.putString("calcResult",calcResult); super.onSaveInstanceState(outState) }
    private fun migrate() { if (prefs.getInt("schema", 0) >= 2) return; val edit = prefs.edit().remove("zenWall").remove("zenEnd"); for (k in prefs.all.keys) if (k.startsWith("last_")) edit.remove(k); edit.putInt("schema",2).apply() }
    override fun onResume() { super.onResume(); active = true; refreshApps(); show(page) }
    override fun onPause() { active = false; handler.removeCallbacks(ticker); tools.pause(); delayDialog?.dismiss(); super.onPause() }
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); tools.pause(); super.onDestroy() }
    override fun onBackPressed() { if (page != "home") show("home") else if (zenRemaining() <= 0) super.onBackPressed() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); show("home") }
    private fun dp(v: Int) = RetroTheme.dp(this, v)
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun refreshApps() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(intent, 0).mapNotNull { r -> r.activityInfo?.let { a -> App(r.loadLabel(packageManager).toString(), ComponentName(a.packageName, a.name)) } }.filter { it.pkg != packageName }.distinctBy { it.key }.sortedBy { it.label.lowercase(Locale.ROOT) }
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
        tools.pause(); page = next; palette = RetroTheme.get(this); lastZen = zenRemaining() > 0
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(palette.bg); setPadding(dp(14), dp(10), dp(14), dp(10)) }
        window.statusBarColor = palette.bg; window.navigationBarColor = palette.bg
        window.decorView.systemUiVisibility = if (android.graphics.Color.luminance(palette.bg) > .5f) View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0
        if (android.os.Build.VERSION.SDK_INT >= 30) { window.setDecorFitsSystemWindows(false); root.setOnApplyWindowInsetsListener { v, insets -> val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()); v.setPadding(dp(14)+bars.left, dp(10)+bars.top, dp(14)+bars.right, dp(10)+bars.bottom); insets } }
        status = text(root, "R E T R O O S  /  OFFLINE", 12f)
        clock = text(root, "", 34f).apply { gravity = Gravity.CENTER; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
        val scroll = ScrollView(this).apply { isFillViewport = true }; root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; scroll.addView(body)
        setContentView(root); updateClock(); scheduleClockTick()
        if (lastZen && next !in setOf("home", "apps", "settings", "usage")) { text(body, "Launcher focus is active. Return home to access your allowed apps."); row(body, "HOME") { show("home") }; return }
        when (next) { "home" -> home(); "apps" -> drawer(); "settings" -> settings(); "rules" -> rules(); "zen" -> zen(); "usage" -> usage(); "notes" -> notes(); "calc" -> calc(); "schedule" -> schedule(); "tools" -> tools.menu(body, palette) { show(it) }; "tasks", "calendar", "timer", "dial", "expenses", "game", "intentions" -> tools.render(next, body, palette) { show(it) }; else -> home() }
        if (next != "home") row(body, "← HOME") { show("home") }
    }
    private fun updateClock() {
        if (!::clock.isInitialized) return
        val remaining = zenRemaining()
        clock.text = if (remaining > 0) formatTime(remaining) else SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        status.text = if (remaining > 0) "FOCUS / LAUNCHER ONLY" else if (scheduleActive()) "SCHEDULE / LAUNCHER ONLY" else "R E T R O O S   /   OFFLINE"
        if (lastZen && remaining <= 0) { lastZen = false; show(page) }
    }
    private fun home() {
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
        val restricted = app.pkg in selected("distracting")
        val info = listOfNotNull(if (restricted) "Mindful access" else null, if (app.pkg in selected("allowed")) "Focus allowed" else null).joinToString(" · ").takeIf { it.isNotEmpty() }
        row(parent, app.label, info) { open(app) }.setOnLongClickListener { manage(app); true }
    }
    private fun drawer() {
        val search = EditText(this).apply { hint = "Search apps"; setTextColor(palette.fg); setHintTextColor(palette.fg); setSingleLine(true); background = RetroTheme.border(this@MainActivity, palette); setPadding(dp(12), dp(10), dp(12), dp(10)) }; body.addView(search)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }; body.addView(list)
        fun fill(q: String) { list.removeAllViews(); apps.filter { it.key !in selected("hidden") && (zenRemaining() <= 0 || it.pkg in selected("allowed")) && it.label.contains(q, true) }.forEach { appRow(list, it) }; if (list.childCount == 0) text(list, "No matching apps.") }
        search.addTextChangedListener(object : TextWatcher { override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {} ; override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { searchDraft = s.toString(); fill(searchDraft) }; override fun afterTextChanged(s: Editable?) {} }); search.setText(searchDraft); fill(searchDraft)
    }
    private fun manage(app: App) {
        if (zenRemaining() > 0) { toast("End focus to edit app rules."); return }
        val items = arrayOf("${if (app.key in selected("pins")) "Unpin" else "Pin"} on home", "${if (app.key in selected("hidden")) "Unhide" else "Hide"} app", "${if (app.pkg in selected("distracting")) "Remove" else "Enable"} mindful access", "${if (app.pkg in selected("allowed")) "Remove from" else "Add to"} focus allowlist")
        AlertDialog.Builder(this).setTitle(app.label).setItems(items) { _, index -> when (index) { 0 -> toggle("pins", app.key); 1 -> toggle("hidden", app.key); 2 -> toggle("distracting", app.pkg); 3 -> toggle("allowed", app.pkg) }; show(page) }.setNegativeButton("Cancel", null).show()
    }
    // The fallback is process-local, never a device identifier and never transmitted.
    private val bootToken by lazy {
        val count = try { Settings.Global.getInt(contentResolver, Settings.Global.BOOT_COUNT, -1) } catch (_: Exception) { -1 }
        if (count >= 0) "boot:$count" else "process:${processToken}"
    }
    private companion object { val processToken = java.util.UUID.randomUUID().toString() }
    private fun bootId() = bootToken
    private fun launch(app: App): Boolean = try {
        startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(app.component).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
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
        row(body,"SET DEFAULT HOME") { if (android.os.Build.VERSION.SDK_INT >= 29) { val roles = getSystemService(RoleManager::class.java); if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) try { startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME),1) } catch (_: Exception) { openSettings(Settings.ACTION_HOME_SETTINGS) } else openSettings(Settings.ACTION_HOME_SETTINGS) } else openSettings(Settings.ACTION_HOME_SETTINGS) }
        row(body,"ENABLE RETRO KEYBOARD","Android requires manual approval") { openSettings(Settings.ACTION_INPUT_METHOD_SETTINGS) }
        row(body,"SELECT KEYBOARD") { (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.showInputMethodPicker() }
        row(body,"THEME: ${palette.name}") { AlertDialog.Builder(this).setTitle("Theme").setItems(RetroTheme.palettes.map { it.name }.toTypedArray()) { _, i -> prefs.edit().putInt("theme",i).apply(); show(page) }.setNegativeButton("Cancel",null).show() }
        if (zenRemaining() <= 0) { row(body,"DETOX RULES") { show("rules") }; row(body,"HIDDEN APPS") { val hidden = apps.filter { it.key in selected("hidden") }; if (hidden.isEmpty()) toast("No hidden apps.") else AlertDialog.Builder(this).setTitle("Tap to unhide").setItems(hidden.map{it.label}.toTypedArray()) { _,i -> toggle("hidden",hidden[i].key); show(page) }.show() } }
        row(body,"ERASE LOCAL DATA", "Resets preferences, notes, launcher counters and focus") { AlertDialog.Builder(this).setTitle("Erase local data?").setMessage("This also disables RetroOS usage monitoring. Android's own usage history and permissions are separate.").setNegativeButton("Cancel",null).setPositiveButton("Erase") { _,_ -> prefs.edit().clear().commit(); tools.reset(); searchDraft=""; calcA=""; calcB=""; calcResult="Result: —"; show("home") }.show() }
        text(body,"PRIVACY / No ads, network permission, analytics SDKs, keyboard logs or cloud storage. Usage monitoring is optional. Opening counts and cooldown timestamps are stored locally only when their respective rules are enabled for distracting apps.",13f)
        row(body,"ANDROID NOTIFICATION SETTINGS","Use Android to silence nonessential notifications") { try { startActivity(Intent("android.settings.NOTIFICATION_SETTINGS")) } catch (_: Exception) { openSettings(Settings.ACTION_SETTINGS) } }
        row(body,"ANDROID DO NOT DISTURB","Manage exceptions and schedules in Android") { openSettings("android.settings.ZEN_MODE_SETTINGS") }
        text(body,"v1.0.1 / build candidate · focus and budgets are launcher-only",12f)
    }
    private fun notes() { text(body,"NOTES",24f); val edit = EditText(this).apply { setText(prefs.getString("note","")); hint="Write a note…"; setTextColor(palette.fg); setHintTextColor(palette.fg); gravity=Gravity.TOP; minLines=7; background=RetroTheme.border(this@MainActivity,palette) }; body.addView(edit); watch(edit) { prefs.edit().putString("note",it).apply() }; text(body,"Autosaved on this device.",12f); row(body,"SAVE") { prefs.edit().putString("note",edit.text.toString()).apply(); toast("Saved locally") }; row(body,"CLEAR NOTE") { edit.setText(""); prefs.edit().remove("note").apply() } }
    private fun calc() { text(body,"CALCULATOR",24f); val a = EditText(this); val b = EditText(this); for (v in listOf(a,b)) { v.inputType=android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL or android.text.InputType.TYPE_NUMBER_FLAG_SIGNED; v.setTextColor(palette.fg); v.setHintTextColor(palette.fg); v.hint=if(v===a) "First number" else "Second number"; body.addView(v) }; a.setText(calcA); b.setText(calcB); watch(a) { calcA = it }; watch(b) { calcB = it }; val result=text(body,calcResult,24f); for (op in listOf("+","−","×","÷")) row(body,op) { val x=a.text.toString().toDoubleOrNull(); val y=b.text.toString().toDoubleOrNull(); result.text=if(x==null || y==null || (op=="÷" && y==0.0)) "Invalid input" else "Result: ${when(op){"+"->x+y;"−"->x-y;"×"->x*y;else->x/y}}"; calcResult = result.text.toString() } }
}
