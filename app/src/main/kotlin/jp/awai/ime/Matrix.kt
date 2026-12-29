// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal fun Context.mono(value: String, size: Int, color: Int): TextView =
    label(value,size,color).apply { typeface = Typeface.MONOSPACE; letterSpacing = .02f }

/** Original 7-column A, 9-column W, and single-column I. Labels stay in a normal font. */
internal class Wordmark(context: Context, private val theme: Palette) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    constructor(context: Context) : this(context,Palette.of(context))
    private val a = arrayOf("0011100","0100010","1000001","1000001","1111111","1000001","1000001","1000001")
    private val w = arrayOf("100000001","100000001","100010001","100010001","100010001","100101001","010101010","001000100")
    private val rows = a.indices.map { a[it]+"  "+w[it]+"  "+a[it]+"  1" }
    init { contentDescription = "あわい" }
    override fun onDraw(canvas: Canvas) {
        val step = minOf(width / 34.5f, height / 8.4f)
        val y0 = (height - 7*step)/2f
        ink.color = theme.text
        for ((y,line) in rows.withIndex()) for (x in line.indices) {
            if (line[x]=='1') canvas.drawCircle(step*(.5f+x),y0+step*y,step*.412f,ink)
        }
        ink.color = if (theme.dark) theme.signal else theme.accent
        canvas.drawCircle(step*33.35f,y0+6.4f*step,step*1.03f,ink)
    }
}

/** A woven halftone. Draw only once per size, leaving the lower left clear for real text. */
internal class Ribbon(context: Context) : android.widget.FrameLayout(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    private val points = ArrayList<Dot>()
    private data class Dot(val x: Float,val y: Float,val radius: Float,val color: Int)
    init { setWillNotDraw(false) }
    override fun performClick(): Boolean = super.performClick()

    override fun onSizeChanged(w: Int,h: Int,oldw: Int,oldh: Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        points.clear()
        val pitch = (resources.displayMetrics.density*5.05f).coerceAtLeast(2f)
        val span = minOf(w*.65f, pitch*52f)
        if (span < pitch) return
        val start = w-span
        for (c in 0..(span/pitch).toInt()+2) {
            val u = c*pitch/span
            val wave = sin(u*PI*2.25-.22).toFloat()
            val slope = cos(u*PI*2.25-.22).toFloat()
            for (row in -14..14) {
                val t = row / 14f
                val x = start+u*span-t*pitch*3.3f
                val y = h*.17f+wave*h*.157f + t*pitch*(10+4*slope) + t*t*h*.053f
                if (y < -pitch || y>h*.66f || x>w+pitch) continue
                val visibility = ((x-start)/(span*.50f)).coerceIn(0f,1f) *
                    ((h*.64f-y)/(h*.24f)).coerceIn(0f,1f)
                val emphasis = (1f-kotlin.math.abs(t)*.76f)*visibility
                val red = row in -2..1
                val radius = pitch*(.10f+.245f*emphasis)
                val tint = if (red) 0xFFFF3A2E.toInt() else Color.WHITE
                val opacity = if (red) 255*visibility else 215*emphasis
                if (opacity > 9) points.add(Dot(x,y,radius,Color.argb(opacity.toInt(),Color.red(tint),Color.green(tint),Color.blue(tint))))
            }
        }
    }
    override fun onDraw(canvas: Canvas) {
        for (dot in points) {
            ink.color = dot.color
            canvas.drawCircle(dot.x,dot.y,dot.radius,ink)
        }
    }
}

/** Small pictograms for the dictionary and conversion test. */
internal class MatrixTile(context: Context, private val dictionary: Boolean, private val p: Palette) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    constructor(context: Context) : this(context,true,Palette.of(context))
    private val rows = if (dictionary) arrayOf(
        "0011100000000","0100010000000","1000001000000","1000001002220",
        "1111111000002","1000001002222","1000001020002","1000001002222"
    ) else arrayOf(
        "0000000000000","0000000000020","0000000000200","0000000002000",
        "0100000020000","0010000100000","0001001000000","0000110000000"
    )
    override fun onDraw(canvas: Canvas) {
        val pitch = minOf(width / 13f, height / 8f)
        for ((y,line) in rows.withIndex()) for ((x,digit) in line.withIndex()) {
            ink.color = when (digit) {
                '1' -> p.text
                '2' -> if (p.dark) p.signal else p.accent
                else -> if (dictionary) continue else p.line
            }
            canvas.drawCircle((x+.5f)*pitch,(y+.5f)*pitch,pitch*when {
                digit=='0' -> .26f
                dictionary -> .39f
                else -> .49f
            },ink)
        }
    }
}

internal class DotMeter(context: Context, private val p: Palette) : View(context) {
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG)
    constructor(context: Context) : this(context,Palette.of(context))
    private var value = 0
    private var total = 1
    fun set(current: Int, max: Int) {
        value = current
        total = max.coerceAtLeast(1)
        contentDescription = "${total}件中${value}件を確認"
        invalidate()
    }
    override fun onDraw(canvas: Canvas) {
        val count = (width / context.dp(6f)).coerceIn(1,84)
        val pitch = width.toFloat() / count
        for (i in 0 until count) {
            ink.color = if (i*total < value*count) p.signal else 0xff49494b.toInt()
            canvas.drawCircle((i+.5f)*pitch,height/2f,pitch*.31f,ink)
        }
    }
}
