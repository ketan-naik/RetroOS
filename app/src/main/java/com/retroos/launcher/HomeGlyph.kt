package com.retroos.launcher
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
internal class HomeGlyph(context:Context,private val kind:String,color:Int):View(context) {
    private val p=Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color=color; style=Paint.Style.STROKE; strokeWidth=1.65f; strokeCap=Paint.Cap.ROUND; strokeJoin=Paint.Join.ROUND }
    override fun onDraw(c:Canvas) {
        super.onDraw(c); c.save(); c.scale(width/24f,height/24f)
        fun line(x:Float,y:Float,a:Float,b:Float)=c.drawLine(x,y,a,b,p)
        fun box(l:Float,t:Float,r:Float,b:Float)=c.drawRoundRect(l,t,r,b,2f,2f,p)
        fun path(vararg v:Float) { val q=Path(); q.moveTo(v[0],v[1]); for(i in 2 until v.size step 2) q.lineTo(v[i],v[i+1]); c.drawPath(q,p) }
        when(kind) {
            "phone" -> path(5f,3f,9f,3f,10f,8f,7f,10f,10f,14f,14f,17f,16f,14f,21f,15f,21f,19f,19f,21f,13f,19f,7f,14f,3f,7f,5f,3f)
            "message" -> path(3f,4f,21f,4f,21f,16f,10f,16f,5f,21f,5f,16f,3f,16f,3f,4f)
            "camera" -> { box(3f,6f,21f,20f); path(8f,6f,10f,3f,14f,3f,16f,6f); c.drawCircle(12f,13f,4f,p) }
            "clock" -> { c.drawCircle(12f,12f,9f,p); path(12f,6f,12f,12f,16f,14f) }
            "plus" -> { line(5f,12f,19f,12f); line(12f,5f,12f,19f) }
            "map" -> { path(12f,21f,5f,12f,5f,7f,8f,4f,16f,4f,19f,7f,19f,12f,12f,21f); c.drawCircle(12f,9f,2.5f,p) }
            "wallet" -> { box(3f,5f,21f,19f); box(14f,10f,21f,15f); c.drawCircle(17f,12.5f,.5f,p) }
            else -> { box(3f,3f,10f,10f); box(14f,3f,21f,10f); box(3f,14f,10f,21f); box(14f,14f,21f,21f) }
        }
        c.restore()
    }
}
