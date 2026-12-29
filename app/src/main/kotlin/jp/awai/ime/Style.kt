// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.Context
import android.content.res.Configuration
import android.content.res.ColorStateList
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*

internal const val FILL = ViewGroup.LayoutParams.MATCH_PARENT
internal const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT
internal fun Context.dp(value: Number) = (value.toFloat() * resources.displayMetrics.density + 0.5f).toInt()
internal fun Context.sp(value: Number) = TypedValue.applyDimension(
    TypedValue.COMPLEX_UNIT_SP, value.toFloat(), resources.displayMetrics
)
internal fun Context.prefs() = getSharedPreferences("keyboard", Context.MODE_PRIVATE)

internal class Palette(val dark: Boolean) {
    private fun color(light: String, night: String) = Color.parseColor(if (dark) night else light)
    val base = color("#F0F0EE", "#080809")
    val paper = color("#FFFFFF", "#1B1B1D")
    val text = color("#121213", "#F6F6F6")
    val sub = color("#606065", "#B5B5BB")
    val line = color("#E2E2E0", "#373739")
    val primary = text
    val onPrimary = color("#FFFFFF", "#111113")
    val accent = Color.rgb(210, 35, 31)
    val signal = Color.rgb(255, 57, 48)
    val danger = color("#C31C17", "#FF7A72")
    val keyboard = color("#E9E9E7", "#161618")
    val key = color("#FFFFFF", "#323235")
    val pressed = color("#BFBFC1", "#58585D")
    val utility = color("#D0D0D0", "#444448")
    val subtle = color("#F2F2F1", "#2A2A2C")
    val ripple = if (dark) 0x28FFFFFF else 0x18000000
    val onAccent = Color.WHITE
    val hero = Color.rgb(20, 20, 22)

    companion object {
        fun of(context: Context, tone: Int = context.prefs().getInt("tone", 0)): Palette {
            val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            return Palette(when (tone) {
                1 -> false
                2 -> true
                else -> night
            })
        }
    }
}

internal fun Context.shape(tint: Int, radius: Int, outline: Int = 0) = GradientDrawable().apply {
    setColor(tint)
    cornerRadius = dp(radius).toFloat()
    if (outline != 0) setStroke(dp(1), outline)
}

internal fun Context.touch(fill: Int, radius: Int, ripple: Int = 0x24898989, stroke: Int = 0) =
    RippleDrawable(ColorStateList.valueOf(ripple), shape(fill, radius, stroke), shape(Color.WHITE, radius))

internal fun Context.label(value: CharSequence, size: Int, tint: Int, strong: Boolean = false): TextView =
    TextView(this).apply {
        textLocale = java.util.Locale.JAPANESE
        text = value
        setTextColor(tint)
        textSize = size.toFloat()
        typeface = if (strong) Typeface.create("sans-serif-medium", Typeface.NORMAL) else Typeface.DEFAULT
        includeFontPadding = false
        setLineSpacing(dp(2).toFloat(), 1f)
        gravity = Gravity.CENTER_VERTICAL
    }

internal fun Context.row() = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
    isBaselineAligned = false
}
internal fun Context.column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
internal fun View.pad(x: Int, y: Int) = setPadding(context.dp(x), context.dp(y), context.dp(x), context.dp(y))
internal fun LinearLayout.add(child: View, width: Int = FILL, height: Int = WRAP, weight: Float = 0f,
                              top: Int = 0, left: Int = 0, right: Int = 0, bottom: Int = 0) {
    fun px(v: Int) = if (v > 0) context.dp(v) else v
    addView(child, LinearLayout.LayoutParams(px(width), px(height), weight).apply {
        setMargins(px(left), px(top), px(right), px(bottom))
    })
}
internal fun LinearLayout.gap(width: Int) = add(Space(context), width, 1)
internal fun LinearLayout.stretch() = add(Space(context), 0, 1, 1f)
internal fun View.tappable(listener: () -> Unit) {
    isFocusable = true
    setOnClickListener { listener() }
    accessibilityDelegate = object : View.AccessibilityDelegate() {
        override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(host, info)
            info.className = Button::class.java.name
        }
    }
}

internal enum class Symbol {
    BACK, NEXT, LEFT, RIGHT, CLOSE, CHECK, ADD, SETTINGS, GLOBE, KEYBOARD, DOWN, UP, RETURN,
    SHIFT, CAPS, ERASE, EMOJI, LAB, BOOK, INFO, LOCK, SELECT, TRASH, RETRY, LINES, STOP, PLAY,
    GRID, MOON, SUN, EXPAND, AUTO, VIBRATION, KEYS, NUMBER, CLEAR, EDIT
}

/** Small stroke icons in a shared 24-unit coordinate space. */
internal class Glyph(private val symbol: Symbol, tint: Int, private val size: Int) : Drawable() {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeWidth = 1.75f
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val path = Path()
    override fun draw(canvas: Canvas) {
        val s = minOf(bounds.width(), bounds.height()) / 24f
        canvas.save()
        canvas.translate(bounds.exactCenterX() - s * 12, bounds.exactCenterY() - s * 12)
        canvas.scale(s,s)
        fun line(vararg pts: Int) {
            path.reset()
            path.moveTo(pts[0].toFloat(), pts[1].toFloat())
            for (i in 2 until pts.size step 2) path.lineTo(pts[i].toFloat(), pts[i+1].toFloat())
            canvas.drawPath(path, stroke)
        }
        fun rect(l: Int, t: Int, r: Int, b: Int, corner: Float = 2f) {
            canvas.drawRoundRect(l.toFloat(), t.toFloat(), r.toFloat(), b.toFloat(), corner, corner, stroke)
        }
        fun circle(x: Int, y: Int, r: Float) = canvas.drawCircle(x.toFloat(), y.toFloat(), r, stroke)
        fun dot(x: Int, y: Int) = canvas.drawPoint(x.toFloat(), y.toFloat(), stroke)
        when (symbol) {
            Symbol.BACK, Symbol.LEFT -> { line(10,5,3,12,10,19); line(3,12,21,12) }
            Symbol.RIGHT -> { line(14,5,21,12,14,19); line(3,12,21,12) }
            Symbol.NEXT -> line(9,6,15,12,9,18)
            Symbol.DOWN -> line(5,9,12,16,19,9)
            Symbol.UP -> line(5,15,12,8,19,15)
            Symbol.ADD -> { line(12,4,12,20); line(4,12,20,12) }
            Symbol.CHECK -> line(4,12,10,18,20,6)
            Symbol.CLOSE -> { line(6,6,18,18); line(18,6,6,18) }
            Symbol.RETURN -> { line(9,8,3,14,9,20); line(3,14,20,14,20,5) }
            Symbol.SHIFT, Symbol.CAPS -> {
                line(2,11,12,2,22,11,17,11,17,18,7,18,7,11,2,11)
                if (symbol == Symbol.CAPS) line(7,22,17,22)
            }
            Symbol.ERASE -> { line(2,12,8,5,22,5,22,19,8,19,2,12); line(11,9,17,15); line(17,9,11,15) }
            Symbol.EMOJI -> {
                circle(12,12,9.3f); dot(9,10); dot(15,10)
                canvas.drawArc(7f,7f,17f,17f,32f,116f,false,stroke)
            }
            Symbol.GLOBE -> {
                circle(12,12,9.3f); line(3,12,21,12)
                canvas.drawOval(8f,3f,16f,21f,stroke)
            }
            Symbol.KEYBOARD -> {
                rect(2,5,22,19)
                for (y in listOf(9,12)) for (x in 6..18 step 4) dot(x,y)
                line(8,15,16,15)
            }
            Symbol.SETTINGS -> {
                line(3,6,7,6); line(13,6,21,6); circle(10,6,2.6f)
                line(3,12,12,12); line(18,12,21,12); circle(15,12,2.6f)
                line(3,18,5,18); line(11,18,21,18); circle(8,18,2.6f)
            }
            Symbol.LAB -> {
                line(8,3,16,3); line(10,3,10,9,3,20,21,20,14,9,14,3)
                line(7,14,17,14); dot(12,17)
            }
            Symbol.BOOK -> { rect(4,3,20,21); line(8,3,8,21); line(12,8,16,8); line(12,12,15,12) }
            Symbol.INFO -> { circle(12,12,9.3f); dot(12,8); line(12,12,12,16) }
            Symbol.LOCK -> { rect(5,10,19,21); canvas.drawArc(8f,2f,16f,12f,180f,180f,false,stroke); line(8,7,8,10); line(16,7,16,10); line(12,14,12,16) }
            Symbol.SELECT -> { circle(12,12,9.3f); line(7,12,11,16,17,9) }
            Symbol.TRASH -> { line(3,6,21,6); line(6,6,7,21,17,21,18,6); line(9,6,9,3,15,3,15,6); line(10,10,10,17); line(14,10,14,17) }
            Symbol.RETRY -> { canvas.drawArc(4f,4f,20f,20f,218f,290f,false,stroke); line(4,3,4,9,10,9) }
            Symbol.LINES -> { line(4,6,20,6); line(4,12,20,12); line(4,18,15,18) }
            Symbol.STOP -> rect(5,5,19,19)
            Symbol.GRID -> {
                rect(3,3,10,10,2f); rect(14,3,21,10,2f)
                rect(3,14,10,21,2f); rect(14,14,21,21,2f)
            }
            Symbol.MOON -> {
                path.reset()
                path.moveTo(20.8f,15.1f)
                path.cubicTo(13.4f,17.6f,6.8f,10.6f,9.2f,3.1f)
                path.cubicTo(.3f,5.9f,1.1f,18.5f,9.8f,20.7f)
                path.cubicTo(14.3f,21.9f,19.1f,19.6f,20.8f,15.1f)
                canvas.drawPath(path,stroke)
            }
            Symbol.SUN -> {
                circle(12,12,4f)
                repeat(8) { line(12,2,12,4); canvas.rotate(45f,12f,12f) }
            }
            Symbol.EXPAND -> { line(6,18,18,6); line(7,6,18,6,18,17) }
            Symbol.AUTO -> { circle(12,12,9f); canvas.drawArc(3f,3f,21f,21f,-90f,180f,true,stroke) }
            Symbol.VIBRATION -> { rect(7,4,17,20); line(4,8,4,16); line(1,10,1,14); line(20,8,20,16); line(23,10,23,14) }
            Symbol.KEYS -> { rect(3,3,21,21,5f); line(8,15,16,15) }
            Symbol.NUMBER -> { line(10,3,7,21); line(17,3,14,21); line(4,9,21,9); line(3,15,20,15) }
            Symbol.CLEAR -> { circle(12,12,9f); line(9,9,15,15); line(9,15,15,9) }
            Symbol.EDIT -> { line(4,20,5,15,16,4,20,8,9,19,4,20); line(14,6,18,10) }
            Symbol.PLAY -> line(6,3,20,12,6,21,6,3)
        }
        canvas.restore()
    }
    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size
    override fun setAlpha(alpha: Int) { stroke.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { stroke.colorFilter = filter; invalidateSelf() }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}

internal fun Context.icon(symbol: Symbol, tint: Int, size: Int = 22) = ImageView(this).apply {
    setImageDrawable(Glyph(symbol, tint, dp(size)))
    scaleType = ImageView.ScaleType.CENTER
}

internal fun Context.tool(symbol: Symbol, description: String, tint: Int, click: () -> Unit): ImageView =
    icon(symbol, tint).apply {
        background = touch(Color.TRANSPARENT, 24)
        contentDescription = description
        tappable(click)
    }
