package com.retroos.guard

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView

class GuardActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(32,48,32,32) }
        root.addView(TextView(this).apply { textSize=20f; text="RetroOS Guard — optional experimental enforcement" })
        root.addView(TextView(this).apply { textSize=16f; text="Guard receives Android window-change events and uses only the application package name to check the local RetroOS commitment. It can navigate Home when a restricted app opens without a session or when its authorized time ends. It can also open notifications or lock the screen when you deliberately use the matching RetroOS home gesture (double-tap lock is opt-in). It does not request window content, record messages, passwords or keystrokes, or send network data. Some banks may refuse to run while accessibility services are enabled. Android settings, emergency access and removal remain available. Install the matching RetroOS Core APK first. Enable only if you agree; disable anytime in Android accessibility settings." })
        root.addView(Button(this).apply { text="I agree — open Android accessibility settings"; setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } })
        root.addView(Button(this).apply { text="Close"; setOnClickListener { finish() } })
        setContentView(ScrollView(this).apply { addView(root) })
    }
}
