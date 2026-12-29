// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.*
import android.widget.*

/** Native, edge-to-edge screens. Use the same paper, ink and accent as the keyboard. */
internal abstract class Screen : Activity() {
    protected lateinit var p: Palette
    protected lateinit var body: LinearLayout
    protected lateinit var scroll: ScrollView
    protected lateinit var header: LinearLayout
    protected var writingCard: View? = null
    // Palette changes recreate the shell. The editor never enters a saved-state bundle.
    protected open fun palette() = Palette.of(this)
    protected open fun themeChanged() = recreate()
    override fun onResume() {
        super.onResume()
        if (p.dark != palette().dark) themeChanged()
    }
    protected val margin get() = if (resources.configuration.screenWidthDp < 350) 14 else 18

    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        p = palette()
        setTheme(if (p.dark) R.style.DarkTheme else R.style.LightTheme)
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            (if (p.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) or
            (if (!p.dark && Build.VERSION.SDK_INT >= 27) View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR else 0)
        if (Build.VERSION.SDK_INT < 35) {
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = if (Build.VERSION.SDK_INT < 27) Color.BLACK else p.base
        }
        val root = column()
        root.setBackgroundColor(p.base)
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.isFocusableInTouchMode = true
        // Older releases may deliver a full-height decor even with adjustResize.
        // Account for the part of this root actually covered by the IME (not the nav bar twice).
        if (Build.VERSION.SDK_INT < 30) {
            val visible = Rect()
            val location = IntArray(2)
            root.viewTreeObserver.addOnGlobalLayoutListener {
                root.getWindowVisibleDisplayFrame(visible)
                if (visible.isEmpty) return@addOnGlobalLayoutListener
                root.getLocationOnScreen(location)
                val bottom = (location[1] + root.height - visible.bottom).coerceIn(0,root.height)
                if (root.paddingBottom != bottom) {
                    root.setPadding(root.paddingLeft,root.paddingTop,root.paddingRight,bottom)
                }
            }
        }
        root.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= 30) {
                val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime() or WindowInsets.Type.displayCutout())
                root.setPadding(safe.left,safe.top,safe.right,safe.bottom)
            } else {
                root.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,
                    insets.systemWindowInsetRight,root.paddingBottom)
            }
            insets
        }
        val content = column()
        root.add(content, if (resources.configuration.screenWidthDp > 650) 620 else FILL, FILL)
        header = row().apply { pad(margin,0) }
        content.add(header,FILL,72)
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFillViewport = true }
        body = column().apply { setPadding(dp(margin), dp(4), dp(margin), dp(24)) }
        scroll.addView(body,FrameLayout.LayoutParams(FILL,WRAP))
        content.add(scroll,FILL,0,1f)
        scroll.addOnLayoutChangeListener { _, _,top,_,bottom,_,oldTop,_,oldBottom ->
            if (bottom-top < oldBottom-oldTop) {
                scroll.post {
                    val field = currentFocus as? EditText ?: return@post
                    // On a phone the input field, title and hint fit as one unit.
                    val card = writingCard
                    if (card != null && field.parent === card && card.height + dp(18) <= scroll.height &&
                        card.bottom + dp(8) > scroll.scrollY + scroll.height) {
                        scroll.scrollTo(0,(card.top - dp(9)).coerceAtLeast(0))
                        return@post
                    }
                    val padding = dp(15)
                    field.requestRectangleOnScreen(Rect(0,-padding,field.width,field.height+padding), true)
                }
            }
        }
        setContentView(root)
    }

    protected fun roundTool(symbol: Symbol, name: String, click: () -> Unit) =
        tool(symbol,name,p.text,click).apply { background = touch(p.paper,26,p.ripple) }

    protected fun title(name: String) {
        header.add(roundTool(Symbol.BACK,"戻る") { finish() },44,44)
        header.add(label(name,20,p.text,true),0,FILL,1f,left=14)
        header.gap(8)
    }

    protected fun section(name: String, gap: Int = 24) {
        body.add(label(name,15,p.text,true),top=gap,bottom=10,left=5)
    }

    protected fun card(content: LinearLayout.() -> Unit) = column().apply {
        background = shape(p.paper,24)
        setPadding(dp(19),dp(18),dp(19),dp(18))
        content()
    }

    protected fun cta(text: String, primary: Boolean = true, onTap: () -> Unit) =
        label(text,16,if (primary) p.onAccent else p.text,true).apply {
            background = touch(if (primary) p.accent else p.subtle,36,if (primary) 0x28FFFFFF else p.ripple)
            minHeight = dp(50)
            gravity = Gravity.CENTER
            pad(12,11)
            tappable(onTap)
        }

    protected fun entry(symbol: Symbol, name: String, detail: String = "", click: () -> Unit): LinearLayout {
        return row().apply {
            background = touch(p.paper,21,p.ripple)
            pad(15,12)
            minimumHeight = dp(62)
            add(icon(symbol,p.primary,21).apply { background = shape(p.subtle,24) },38,38)
            add(column().apply {
                add(label(name,16,p.text,true))
                if (detail.isNotEmpty()) add(label(detail,13,p.sub),top=4)
            },0,WRAP,1f,left=13,right=5)
            add(icon(Symbol.NEXT,p.sub,17),22,30)
            contentDescription = listOf(name,detail).filter { it.isNotEmpty() }.joinToString("、")
            tappable(click)
        }
    }

    /** Keep the expanded contents attached to the header in the accessibility tree. */
    protected fun disclosure(heading: String, subtitle: String = "", expanded: Boolean = false,
                             content: LinearLayout.() -> Unit): LinearLayout {
        val group = column().apply { background = shape(p.paper,22) }
        val section = column()
        val arrow = icon(Symbol.DOWN,p.sub,18)
        val button = row().apply {
            background = touch(Color.TRANSPARENT,22,p.ripple)
            pad(18,15)
            minimumHeight = dp(54)
            add(column().apply {
                add(label(heading,16,p.text,true))
                if (subtitle.isNotEmpty()) add(label(subtitle,13,p.sub),top=4)
            },0,WRAP,1f,right=8)
            add(arrow,22,22)
        }
        fun expand(show: Boolean) {
            if (show && section.childCount == 0) section.content()
            section.visibility = if (show) View.VISIBLE else View.GONE
            arrow.rotation = if (show) 180f else 0f
            button.contentDescription = listOf(heading,subtitle,if (show) "閉じる" else "開く")
                .filter(String::isNotEmpty).joinToString("、")
        }
        button.tappable { expand(section.visibility == View.GONE) }
        group.add(button)
        group.add(section)
        expand(expanded)
        return group
    }

    protected fun note(text: String, gap: Int = 14) {
        body.add(label(text,13,p.sub).apply { setLineSpacing(dp(3).toFloat(),1.05f) },
            top=gap,left=4,right=4)
    }

    protected fun editor(placeholder: String, multi: Boolean = false) = EditText(this).apply {
        textLocale = java.util.Locale.JAPANESE
        setTextColor(p.text)
        setHintTextColor(p.sub)
        hint = placeholder
        textSize = if (multi) 19f else 16f
        typeface = Typeface.DEFAULT
        gravity = Gravity.START or if (multi) Gravity.TOP else Gravity.CENTER_VERTICAL
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        isSingleLine = !multi
        inputType = InputType.TYPE_CLASS_TEXT or if (multi) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0
        imeOptions = android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused),shape(p.subtle,16,p.text))
            addState(intArrayOf(),shape(p.subtle,16))
        }
        highlightColor = if (p.dark) 0x66EC5145 else 0x38EB392E
        pad(14,13)
        minHeight = dp(if (multi) 94 else 50)
        maxLines = if (multi) 4 else 1
    }

    protected fun open(screen: Class<out Activity>) { startActivity(Intent(this,screen)) }
    protected fun message(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
}
