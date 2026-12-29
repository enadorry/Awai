// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.view.*
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import kotlin.math.abs
import kotlin.math.min

internal enum class KeyTone { LETTER, UTILITY, ACCENT, ACTIVE, DIGIT, SPACE, EMOJI }

/**
 * Full rectangular hit target, inset face. Keeping each target a real View also
 * gives switch access and TalkBack an independent action and description.
 */
@android.annotation.SuppressLint("ViewConstructor") // Programmatic only. Requires session dependencies.
internal class KeyboardKey(
    context: Context,
    private val palette: Palette,
    private val haptic: Boolean,
    private val keyFaces: Boolean,
    private var tone: KeyTone,
    private val size: Float,
    private val hint: String = "",
    private val repeatable: Boolean = false,
    private val alt: (() -> Unit)? = null,
    private val move: ((Int) -> Unit)? = null,
    private val click: () -> Unit
) : View(context) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textLocale = java.util.Locale.JAPANESE
        textAlign = Paint.Align.CENTER
        typeface = if (tone == KeyTone.LETTER || tone == KeyTone.DIGIT) Typeface.DEFAULT else Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val box = RectF()
    private val xGap = context.dp(2.1f).toFloat()
    private val yGap = context.dp(3).toFloat()
    private val radius = context.dp(10).toFloat()
    private val foreground get() = when (tone) {
        KeyTone.ACCENT -> palette.onAccent
        KeyTone.ACTIVE -> palette.onPrimary
        KeyTone.DIGIT, KeyTone.SPACE -> palette.text
        else -> palette.text
    }
    private var glyph: Glyph? = null
    private var label = ""
    private var finger = -1
    private var handled = false
    private var anchorX = 0f
    private var anchorY = 0f
    private var sliding = false
    private val step = context.dp(15)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var repeats = 0
    val touched get() = finger >= 0

    init {
        isClickable = true
        isFocusable = true
        isLongClickable = alt != null
        isHapticFeedbackEnabled = haptic
        isSoundEffectsEnabled = false
        setOnClickListener { click() }
        if (alt != null) setOnLongClickListener { alt.invoke(); true }
    }

    fun show(text: String, desc: String = text, icon: Symbol? = null): KeyboardKey {
        label = text
        contentDescription = desc
        glyph = icon?.let { Glyph(it, foreground, context.dp(23)) }
        invalidate()
        return this
    }

    fun showShift(active: Boolean, locked: Boolean) {
        tone = if (active) KeyTone.ACTIVE else KeyTone.UTILITY
        show("", if (locked) "大文字固定を解除" else "シフト", if (locked) Symbol.CAPS else Symbol.SHIFT)
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.text = contentDescription
    }

    override fun onDraw(canvas: Canvas) {
        val face = when {
            isPressed -> palette.pressed
            tone == KeyTone.ACCENT -> palette.accent
            tone == KeyTone.ACTIVE -> palette.primary
            tone == KeyTone.EMOJI -> Color.TRANSPARENT
            tone == KeyTone.SPACE -> if (keyFaces) palette.key else palette.utility
            tone == KeyTone.UTILITY -> palette.utility
            !keyFaces -> Color.TRANSPARENT
            tone == KeyTone.DIGIT -> palette.subtle
            else -> palette.key
        }
        val center = height * .5f
        val cx = width * .5f
        box.set(xGap, yGap, width-xGap, height-yGap)
        if (isPressed) box.inset(xGap*.45f,yGap*.37f)
        val curve = when (tone) {
            KeyTone.LETTER, KeyTone.DIGIT, KeyTone.EMOJI -> radius
            KeyTone.SPACE -> radius*1.18f
            else -> min(box.height(),box.width())*.49f
        }
        paint.color = face
        canvas.drawRoundRect(box,curve,curve,paint)
        if (isFocused && !isInTouchMode) {
            paint.color = palette.text
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = context.dp(2).toFloat()
            canvas.drawRoundRect(box,curve,curve,paint)
            paint.style = Paint.Style.FILL
        }
        val icon = glyph
        if (icon != null) {
            val half = min(context.dp(12), (box.height() * 0.37f).toInt())
            icon.setBounds(cx.toInt() - half, center.toInt() - half, cx.toInt() + half, center.toInt() + half)
            icon.setTint(if (isPressed) palette.text else foreground)
            icon.draw(canvas)
        } else {
            paint.color = if (isPressed) palette.text else foreground
            paint.textSize = min(context.sp(size), box.height() * 0.68f)
            val need = paint.measureText(label)
            if (need > box.width() - 2*xGap) {
                paint.textSize = min(paint.textSize, (paint.textSize * (box.width() - 2*xGap) / need).coerceAtLeast(context.dp(10).toFloat()))
            }
            val text = TextUtils.ellipsize(label, paint, box.width().coerceAtLeast(1f), TextUtils.TruncateAt.END)
            val y = center - (paint.ascent()+paint.descent())/2 + if (hint.isNotEmpty() && box.height()>=context.dp(34)) context.dp(2.6f) else 0
            canvas.drawText(text,0,text.length,cx,y,paint)
            if (hint.isNotEmpty() && box.height() >= context.dp(34)) {
                paint.textSize = context.dp(10.5f).toFloat()
                paint.color = palette.sub
                canvas.drawText(hint, box.right-context.dp(7.4f), box.top+context.dp(11.5f), paint)
            }
        }
    }

    private val hold = object : Runnable {
        override fun run() {
            if (!isPressed || finger < 0 || sliding) return
            if (repeatable) {
                handled = true
                click()
                repeats++
                if (touched) postDelayed(this, if (repeats < 8) 82 else 50)
            } else if (alt != null) {
                handled = true
                performLongClick()
            }
        }
    }

    fun cancelPress() {
        removeCallbacks(hold)
        isPressed = false
        finger = -1
        handled = false
        sliding = false
        repeats = 0
    }

    /** Resolve overlapping letter taps in down order when a second finger lands. */
    fun finishOverlappingLetter() {
        if (touched && tone == KeyTone.LETTER && !handled) {
            cancelPress()
            performClick()
        }
    }

    override fun onDetachedFromWindow() {
        cancelPress()
        super.onDetachedFromWindow()
    }

    override fun performClick(): Boolean = super.performClick()

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelPress()
                finger = event.getPointerId(0)
                anchorX = event.x
                anchorY = event.y
                isPressed = true
                if (haptic) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if (repeatable || alt != null) postDelayed(hold, if (repeatable) 385L else 440L)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!touched || (handled && !sliding)) return true
                val dx = event.x - anchorX
                val dy = event.y - anchorY
                if (move != null && (sliding || abs(dx) > step && abs(dx) > abs(dy))) {
                    sliding = true
                    handled = true
                    removeCallbacks(hold)
                    val steps = (dx / step).toInt().coerceIn(-6,6)
                    if (steps != 0) {
                        anchorX += steps * step
                        move.invoke(steps)
                    }
                } else if (alt != null && dy < -context.dp(23) && -dy > abs(dx)) {
                    removeCallbacks(hold)
                    handled = true
                    performLongClick()
                } else if (event.x < -slop || event.x > width + slop || event.y < -slop || event.y > height + slop) {
                    cancelPress()
                }
            }
            MotionEvent.ACTION_UP -> {
                val tap = touched && !handled && isPressed
                cancelPress()
                if (tap) performClick()
            }
            MotionEvent.ACTION_CANCEL -> cancelPress()
        }
        return true
    }
}

/**
 * View normally posts a click to the looper after ACTION_UP. A subsequent
 * letter can arrive first and remove this toolbar (including the queued click).
 * Dispatch the same accessible click synchronously, as the letter keys do.
 */
internal class ModeButton(context: Context) : android.widget.LinearLayout(context) {
    private val margin = ViewConfiguration.get(context).scaledTouchSlop
    override fun performClick() = super.performClick()
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled || !isClickable) return false
        val inside = event.x >= -margin && event.x < width + margin &&
            event.y >= -margin && event.y < height + margin
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> isPressed = true
            MotionEvent.ACTION_MOVE -> if (!inside) isPressed = false
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> isPressed = false
            MotionEvent.ACTION_UP -> {
                val tapped = isPressed && inside
                isPressed = false
                if (tapped) performClick()
            }
        }
        return true
    }
}
