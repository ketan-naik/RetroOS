package com.retroos.launcher
import kotlin.math.abs
internal object HomeDesign {
    val styles=listOf("Minimal Grid","Minimal Text","Retro Classic")
    fun style(value:Int)=value.coerceIn(0,2)
    fun font(value:Int)=listOf(14,17,20)[value.coerceIn(0,2)]
    fun swipe(dx:Float,dy:Float):Int=if(abs(dy)<80f || abs(dy)<abs(dx)*1.4f) 0 else if(dy<0) -1 else 1
    fun glyph(pkg:String)=when {
        pkg.startsWith("com.whatsapp") -> "message"
        pkg.contains("maps") -> "map"
        pkg.contains("wallet") || pkg.contains("bank") -> "wallet"
        else -> "app"
    }
}
