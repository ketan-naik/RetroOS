package com.retroos.launcher

import android.inputmethodservice.InputMethodService
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.LinearLayout
import android.widget.TextView

class RetroKeyboard : InputMethodService() {
    private var shift = false
    private var symbols = false
    private var numeric = false
    private lateinit var root: LinearLayout
    override fun onCreateInputView(): View = LinearLayout(this).also { root = it; it.orientation = LinearLayout.VERTICAL; rebuild() }
    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        shift = false; symbols = false
        val kind = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        numeric = kind == InputType.TYPE_CLASS_NUMBER || kind == InputType.TYPE_CLASS_PHONE || kind == InputType.TYPE_CLASS_DATETIME
        if (::root.isInitialized) rebuild()
    }
    private fun rebuild() {
        val p = RetroTheme.get(this)
        root.removeAllViews(); root.setBackgroundColor(p.bg); root.setPadding(4, 4, 4, 8)
        fun row(keys: List<String>) {
            val line = LinearLayout(this); line.gravity = Gravity.CENTER; root.addView(line)
            for (key in keys) {
                val shown = if (shift && key.length == 1 && key[0].isLetter()) key.uppercase() else key
                val v: TextView = RetroTheme.label(this, p, shown, if (key.length > 2) 13f else 18f)
                v.gravity = Gravity.CENTER; v.background = RetroTheme.border(this, p); v.isClickable = true; v.contentDescription = if (key == "⌫") "Delete" else shown
                val lp = LinearLayout.LayoutParams(0, RetroTheme.dp(this, 48), if (key == "SPACE") 4f else if (key.length > 2) 1.5f else 1f); lp.setMargins(2, 2, 2, 2); line.addView(v, lp)
                v.setOnClickListener { press(key) }
            }
        }
        when {
            numeric -> { row(listOf("1","2","3")); row(listOf("4","5","6")); row(listOf("7","8","9")); row(listOf("-","0",".")); row(listOf("+","#","⌫","ENTER","🌐")) }
            symbols -> { row("1234567890".map { it.toString() }); row(listOf("@","#","$","%","&","*","-","+","(",")")); row(listOf("!","?","/",":",";","\"","'","⌫")); row(listOf("ABC",",","SPACE",".","ENTER","🌐")) }
            else -> { row("qwertyuiop".map { it.toString() }); row("asdfghjkl".map { it.toString() }); row(listOf("⇧")+"zxcvbnm".map { it.toString() }+listOf("⌫")); row(listOf("123",",","SPACE",".","ENTER","🌐")) }
        }
    }
    private fun press(key: String) {
        if (key == "🌐") { (getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager)?.showInputMethodPicker(); return }
        val ic = currentInputConnection ?: return
        when (key) {
            "⇧" -> { shift = !shift; rebuild() }
            "123", "ABC" -> { symbols = !symbols; rebuild() }
            "⌫" -> {
                if (!ic.getSelectedText(0).isNullOrEmpty()) ic.commitText("", 1)
                else if (!ic.deleteSurroundingTextInCodePoints(1, 0)) {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DEL)); ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DEL))
                }
            }
            "SPACE" -> ic.commitText(" ", 1)
            "ENTER" -> {
                val opts = currentInputEditorInfo?.imeOptions ?: 0
                val action = opts and EditorInfo.IME_MASK_ACTION
                val handled = action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED && (opts and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0 && ic.performEditorAction(action)
                if (!handled) { ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER)); ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER)) }
            }
            else -> { if (ic.commitText(if (shift) key.uppercase() else key, 1) && shift) { shift = false; rebuild() } }
        }
    }
}
