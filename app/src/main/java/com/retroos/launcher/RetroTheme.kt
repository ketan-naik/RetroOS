package com.retroos.launcher

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.widget.TextView

internal data class Palette(val name: String, val bg: Int, val fg: Int)
internal object RetroTheme {
    private fun c(s: String) = Color.parseColor(s)
    val palettes = listOf(Palette("LCD green", c("#B5C49C"), c("#263322")), Palette("Paper", c("#EEE9DB"), c("#282824")), Palette("AMOLED", c("#000000"), c("#E5E5E5")), Palette("Amber", c("#281C0B"), c("#FFC15A")), Palette("Terminal", c("#101A13"), c("#75DF98")))
    fun prefs(ctx: Context) = ctx.getSharedPreferences("retro", Context.MODE_PRIVATE)
    fun get(ctx: Context) = palettes[prefs(ctx).getInt("theme", 2).coerceIn(palettes.indices)]
    fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density + .5f).toInt()
    fun border(ctx: Context, p: Palette, inverted: Boolean = false) = GradientDrawable().apply { setColor(if (inverted) p.fg else p.bg); setStroke(dp(ctx, 1), p.fg); cornerRadius = dp(ctx, 2).toFloat() }
    fun label(ctx: Context, p: Palette, value: String, size: Float = 16f) = TextView(ctx).apply { text = value; textSize = size; setTextColor(p.fg); typeface = Typeface.MONOSPACE; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(ctx, 8), dp(ctx, 5), dp(ctx, 8), dp(ctx, 5)) }
}
