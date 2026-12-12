package com.retroos.launcher
fun main() {
    check(HomeDesign.styles.size==3)
    check(HomeDesign.style(-1)==0)
    check(HomeDesign.style(3)==2)
    check(HomeDesign.font(0)==14)
    check(HomeDesign.font(1)==17)
    check(HomeDesign.font(2)==20)
    check(HomeDesign.swipe(0f,-100f)==-1)
    check(HomeDesign.swipe(0f,100f)==1)
    check(HomeDesign.swipe(100f,100f)==0)
    check(HomeDesign.swipe(0f,79f)==0)
    check(HomeDesign.glyph("com.whatsapp")=="message")
    check(HomeDesign.glyph("example.other")=="app")
    println("PASS | 12 home design assertions")
}
