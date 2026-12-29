// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.SystemClock
import android.text.TextUtils
import android.view.*
import android.widget.*
import app.meltype.keyboard.core.CoreChoice
import app.meltype.keyboard.core.ImeView
import app.meltype.keyboard.input.*

/** One letter layout for both languages. Replacing the toolbar never moves the keys. */
@android.annotation.SuppressLint("ViewConstructor") // Programmatic only. Requires session dependencies.
internal class KeyboardPanel(context: Context, private val send: (KeyAction) -> Unit) : LinearLayout(context) {
    private enum class Page { ABC, SYMBOLS, MORE, EMOJI, NUMBER, CHOICES, TOOLS }

    private var p = Palette.of(context)
    private val navFill = Paint()
    private var navHeight = 0
    // In Android 15's three-button taskbar the system can tint the buttons from
    // device night mode even if the IME uses a manually selected tone.
    fun navigationPalette() = if (Build.VERSION.SDK_INT >= 35 && navHeight >= context.dp(36))
        Palette.of(context,0) else p

    private val bar = context.row()
    private val keys = context.column()
    private var refreshBar: ((ImeView) -> Unit)? = null
    private var expandedList: LinearLayout? = null
    private var route = Route.of(0)
    private var action = EnterKind.NEWLINE
    private var page = Page.ABC
    private var lastPage = Page.ABC
    private var shift: ShiftState = ShiftState.Off
    private var view: ImeView? = null
    private var candidates: List<CoreChoice> = emptyList()
    private var selected: Int? = null
    private var raw = false
    private var loading = true
    private var startupText = false
    private var failed = false
    private var haptic = true
    private var numbers = false
    private var faces = true
    private var beforeTools = Page.ABC
    private var keyHeight = 54
    private var digitHeight = 40
    private var barHeight = 50
    private var dense = false
    private var returnKey: KeyboardKey? = null
    private var spaceKey: KeyboardKey? = null
    private var commaKey: KeyboardKey? = null
    private var periodKey: KeyboardKey? = null
    private var shiftKey: KeyboardKey? = null
    private val letterKeys = mutableMapOf<Char,KeyboardKey>()
    private val allKeys = mutableListOf<KeyboardKey>()

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        layoutDirection = LAYOUT_DIRECTION_LTR
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
        add(bar,FILL,barHeight)
        add(keys,FILL,WRAP)
        setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            val bottom = if (Build.VERSION.SDK_INT >= 30) {
                insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            } else insets.systemWindowInsetBottom
            navHeight = bottom
            navFill.color = navigationPalette().keyboard
            val horizontal = context.dp(4)
            setPadding(horizontal,0,horizontal,bottom + context.dp(5))
            insets
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (navHeight > 0 && navFill.color != p.keyboard) {
            canvas.drawRect(0f,(height-navHeight).toFloat(),width.toFloat(),height.toFloat(),navFill)
        }
    }

    fun reset(newRoute: Route, options: Int) {
        route = newRoute
        action = enterKind(options)
        shift = ShiftState.Off
        page = if (route.numeric) Page.NUMBER else Page.ABC
        lastPage = page
        refreshStyle()
        drawBar()
        drawKeys()
    }

    private fun refreshStyle() {
        p = Palette.of(context)
        navFill.color = navigationPalette().keyboard
        setBackgroundColor(p.keyboard)
        val prefs = context.prefs()
        haptic = prefs.getBoolean("haptic",true)
        faces = prefs.getBoolean("keyFaces",true)
        val screen = resources.configuration
        val landscape = screen.screenWidthDp > screen.screenHeightDp && screen.screenHeightDp < 540
        dense = screen.screenWidthDp < 350 || screen.fontScale > 1.3f
        keyHeight = if (landscape) 38 else when (prefs.getInt("height",1)) {
            0 -> 48
            2 -> 62
            else -> 56
        }
        barHeight = if (landscape) 41 else 51
        numbers = !landscape && prefs.getBoolean("digits",false) && screen.screenHeightDp >= 550
        digitHeight = (keyHeight * .77f).toInt()
        val max = context.dp(680)
        val width = if (screen.screenWidthDp > 700) max else FILL
        bar.layoutParams = LayoutParams(width, context.dp(barHeight))
        keys.layoutParams = LayoutParams(width, WRAP)
    }

    override fun onDetachedFromWindow() {
        cancelTouches()
        super.onDetachedFromWindow()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
            allKeys.toList().forEach { it.finishOverlappingLetter() }
        }
        return super.dispatchTouchEvent(ev)
    }

    fun cancelTouches() = allKeys.forEach { it.cancelPress() }

    fun clearField() {
        view = null
        candidates = emptyList()
        selected = null
        cancelTouches()
        refreshBar = null
        bar.removeAllViews()
        if (page == Page.CHOICES) selectPage(Page.ABC)
    }

    fun present(next: ImeView?, choices: List<CoreChoice>, index: Int?, raw: Boolean, loading: Boolean, failed: Boolean, startupText: Boolean) {
        val stateChanged = raw != this.raw || loading != this.loading || failed != this.failed
        val choicesChanged = candidates != choices || selected != index
        val changed = stateChanged || view != next || choicesChanged
        this.raw = raw
        this.loading = loading
        this.startupText = startupText
        this.failed = failed
        view = next
        candidates = choices
        selected = index
        if (page == Page.CHOICES && view == null) {
            selectPage(lastPage)
        } else if (changed) {
            // A result can arrive between DOWN and UP. Replacing the fixed
            // controls would cancel a tap on the arrow or a formatting key.
            val refresh = refreshBar
            if (next != null && refresh != null) refresh(next) else drawBar()
            if (choicesChanged) expandedList?.let { fillExpandedList(it) }
            // Never detach a letter under the user's finger when the engine
            // becomes ready or the mode changes. Only the footer text changes.
            if (stateChanged) {
                commaKey?.show(commaLabel())
                periodKey?.show(periodLabel())
            }
        }
        updateActions()
    }

    private val direct get() = route.direct || raw || failed

    private fun selectPage(to: Page) {
        if (to == Page.CHOICES) lastPage = page
        if (to == Page.TOOLS) beforeTools = page
        page = to
        shift = ShiftState.Off
        drawBar()
        drawKeys()
    }

    private fun drawBar() {
        refreshBar = null
        bar.removeAllViews()
        val now = view
        if (page == Page.TOOLS) {
            bar.add(context.tool(Symbol.BACK,"キーボードに戻る",p.text) { selectPage(beforeTools) },46,FILL)
            bar.add(context.label("キーボードツール",16,p.text,true),0,WRAP,1f,left=3)
            bar.add(context.tool(Symbol.KEYBOARD,"キーを表示",p.text) { selectPage(beforeTools) },48,FILL)
            return
        }
        if (now == null) {
            idleBar()
            return
        }
        if (page == Page.CHOICES) {
            val label = context.label("", 16, p.primary, true).apply {
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.START
                pad(12, 0)
            }
            refreshBar = { current ->
                val original = current.typedKeys?.ifBlank { null } ?: current.text
                label.text = original
                label.contentDescription = "入力中 $original"
            }
            refreshBar?.invoke(now)
            bar.add(label, 0, FILL, 1f)
            bar.add(context.tool(Symbol.UP,"キーボードに戻る",p.text) { selectPage(lastPage) },48,FILL)
            return
        }
        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
        }
        val list = context.row()
        scroll.addView(list, FrameLayout.LayoutParams(WRAP,FILL))
        bar.add(scroll,0,FILL,1f)
        bar.add(context.tool(Symbol.DOWN, "候補を広げる・文字種・文節",p.text) {
            selectPage(Page.CHOICES)
        }.apply { background=context.touch(p.utility,22,p.ripple) },38,38,right=3,left=2)
        refreshBar = { current -> fillStrip(current,scroll,list) }
        fillStrip(now,scroll,list)
    }

    private fun fillStrip(now: ImeView, scroll: HorizontalScrollView, list: LinearLayout) {
        list.removeAllViews()
        scroll.scrollTo(0,0)
        val original = now.typedKeys?.takeIf { it.isNotBlank() }
        // A visible literal option avoids asking the user to switch modes and retype.
        if (original != null && !now.converting && original != now.text) {
            list.add(chip(original, p.text, p.key, "英字に戻す $original") {
                send(KeyAction.Format(0x79))
            }.apply {
                maxWidth = context.dp(if (dense) 92 else 118)
                textSize = 14f
                ellipsize = TextUtils.TruncateAt.START
            }, WRAP, barHeight-10, left = 4)
        }
        if (candidates.isEmpty()) {
            list.add(chip(now.text, p.text, Color.TRANSPARENT, "確定 " + now.text) {
                send(KeyAction.Accept)
            }, WRAP, barHeight-6, left = 2)
        } else {
            candidates.forEachIndexed { index, choice ->
                list.add(choiceButton(index,choice).apply {
                    if (candidates.size<=3) minWidth=context.dp(if (dense) 64 else 76)
                }, WRAP, barHeight-10, left = 2)
            }
        }
        selected?.let { selected ->
            val current = list.getChildAt(selected + if (list.childCount > candidates.size) 1 else 0)
            if (current != null) scroll.post {
                if (current.parent !== list) return@post
                if (current.right > scroll.width || current.left < scroll.scrollX)
                    scroll.scrollTo((current.left - context.dp(14)).coerceAtLeast(0),0)
            }
        }
    }

    private fun choiceButton(index: Int, choice: CoreChoice): TextView {
        val active = selected == index
        val color = if (active) p.onPrimary else p.text
        return chip(choice.label, color, when {
            active -> p.primary
            page==Page.CHOICES -> p.key
            else -> Color.TRANSPARENT
        }, choice.label) {
            val shown = view ?: return@chip
            if (candidates.getOrNull(index) != choice) return@chip
            if (page == Page.CHOICES) selectPage(lastPage)
            send(KeyAction.Choose(shown, choice.nativeIndex))
        }
    }

    private fun chip(text: String, color: Int, tint: Int, desc: String, press: () -> Unit) =
        context.label(text, 17, color, true).apply {
            pad(12,0)
            minWidth = context.dp(44)
            gravity = Gravity.CENTER
            isSingleLine = true
            background = context.touch(tint,if (page==Page.CHOICES) 13 else 28,p.ripple)
            contentDescription = desc
            tappable(press)
        }

    private fun idleBar() {
        val state = when {
            route.policy.isPassword -> "パスワード"
            route.numeric -> "数字"
            route.kind == Route.Kind.EMAIL -> "メール"
            route.kind == Route.Kind.URL -> "URL"
            route.direct -> "直接入力"
            failed -> "英数のみ"
            loading -> "準備中…"
            raw -> "英数"
            else -> "日英自動"
        }
        val canToggle = !route.direct && !loading && !failed
        bar.gap(3)
        val compact = resources.configuration.screenWidthDp < 365
        val tools = if (barHeight<44) 34 else 38
        bar.add(context.tool(Symbol.GRID,"キーボードツール",p.onPrimary) {
            selectPage(Page.TOOLS)
        }.apply { background = context.touch(p.primary,24,0x40888888) },tools,tools)
        bar.add(ModeButton(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isBaselineAligned = false
            background = context.touch(Color.TRANSPARENT, 20,p.ripple)
            pad(if (compact) 7 else 11,0)
            if (route.sensitive) add(context.icon(Symbol.LOCK,p.sub,16),18,FILL,right=4)
            else add(View(context).apply { background = context.shape(if (direct) p.sub else if (p.dark) p.signal else p.accent,5) },7,7,right=5)
            add(context.label(state, if (dense) 12 else 13, if (direct) p.text else p.primary,true).apply {
                isSingleLine = true
                setAutoSizeTextTypeUniformWithConfiguration(10,13,1,android.util.TypedValue.COMPLEX_UNIT_DIP)
            },if (compact) 55 else 61,FILL)
            contentDescription = if (canToggle) "$state、タップで" + if (raw) "日英自動に戻る" else "英数を固定" else state
            if (canToggle) tappable { send(KeyAction.Raw) }
            if (failed && !route.direct) tappable { send(KeyAction.Switch) }
        },WRAP,if (barHeight > 44) 44 else 38)
        if (!compact) bar.gap(3)
        fun button(glyph: Symbol, label: String, run: () -> Unit) {
            bar.add(context.tool(glyph,label,p.text,run),0,FILL,1f)
        }
        if (!route.numeric && !route.policy.isPassword) {
            if (page == Page.EMOJI) button(Symbol.KEYBOARD, "文字キー") { selectPage(Page.ABC) }
            else button(Symbol.EMOJI, "絵文字") { selectPage(Page.EMOJI) }
        }
        button(Symbol.LEFT, "左に移動") { send(KeyAction.Move(-1)) }
        button(Symbol.RIGHT, "右に移動") { send(KeyAction.Move(1)) }
        if (!compact || route.sensitive || route.numeric) button(Symbol.GLOBE, "キーボードを選択") { send(KeyAction.Switch) }
        button(Symbol.SETTINGS, "あわいの設定") { send(KeyAction.Options) }
    }

    private fun drawKeys() {
        cancelTouches()
        expandedList = null
        allKeys.clear()
        letterKeys.clear()
        keys.removeAllViews()
        returnKey = null
        spaceKey = null
        shiftKey = null
        commaKey = null
        periodKey = null
        when (page) {
            Page.ABC -> letters()
            Page.SYMBOLS, Page.MORE -> symbols()
            Page.NUMBER -> pad()
            Page.EMOJI -> emoji()
            Page.CHOICES -> moreChoices()
            Page.TOOLS -> tools()
        }
        updateActions()
    }

    private fun line(height: Int = keyHeight, init: LinearLayout.() -> Unit) {
        keys.add(context.row().apply(init), FILL, height)
    }

    private fun LinearLayout.key(
        text: String, weight: Float = 1f, tone: KeyTone = KeyTone.LETTER,
        size: Float = 23f, icon: Symbol? = null, desc: String = text, hint: String = "",
        repeating: Boolean = false, alt: (() -> Unit)? = null, move: ((Int) -> Unit)? = null,
        click: () -> Unit
    ): KeyboardKey {
        val key = KeyboardKey(context,p,haptic,faces,tone,size,hint,repeating,alt,move,click).show(text,desc,icon)
        this@KeyboardPanel.allKeys.add(key)
        add(key,0,FILL,weight)
        return key
    }

    private fun LinearLayout.digits() {
        "1234567890".forEach { ch ->
            key(ch.toString(),tone=KeyTone.DIGIT,size=17f) { send(KeyAction.Type(ch.toString())) }
        }
    }

    private fun letters() {
        if (numbers) line(digitHeight) { digits() }
        fun LinearLayout.letters(row: String, alternatives: String = "") {
            row.forEachIndexed { index, ch ->
                val shown = shift.apply(ch.toString())
                val other = alternatives.getOrNull(index)?.toString().orEmpty()
                val alt: (() -> Unit)? = if (other.isEmpty()) null else ({ send(KeyAction.Type(other)) })
                letterKeys[ch] = key(shown, hint=other,alt=alt) {
                    send(KeyAction.Type(shift.apply(ch.toString())))
                    if (shift is ShiftState.Once) updateShift(ShiftState.Off)
                }
            }
        }
        line { letters("qwertyuiop", if (numbers) "" else "1234567890") }
        line {
            add(Space(context),0,1,.5f)
            letters("asdfghjkl")
            add(Space(context),0,1,.5f)
        }
        line {
            shiftKey = key("",1.4f,if (shift == ShiftState.Off) KeyTone.UTILITY else KeyTone.ACTIVE,
                icon=if (shift == ShiftState.Locked) Symbol.CAPS else Symbol.SHIFT,
                desc=if (shift == ShiftState.Locked) "大文字固定を解除" else "シフト") {
                updateShift(shift.onShiftPressed(SystemClock.uptimeMillis(),ViewConfiguration.getDoubleTapTimeout()))
            }
            add(Space(context),0,1,.1f)
            letters("zxcvbnm")
            add(Space(context),0,1,.1f)
            erase(1.4f)
        }
        footer()
    }

    private fun updateShift(next: ShiftState) {
        shift = next
        for ((ch, key) in letterKeys) key.show(next.apply(ch.toString()))
        shiftKey?.showShift(next != ShiftState.Off, next == ShiftState.Locked)
    }

    private fun LinearLayout.erase(w: Float) {
        key("",w,KeyTone.UTILITY,icon=Symbol.ERASE,desc="削除",repeating=true) { send(KeyAction.Erase) }
    }

    private fun LinearLayout.ok(w: Float) {
        returnKey = key("確定",w,KeyTone.ACCENT,16f) { send(KeyAction.Accept) }
    }

    private fun updateActions() {
        val composing = view != null
        val confirm = composing || startupText
        val name = if (confirm) "確定" else action.label
        returnKey?.show(name,name, if (!confirm && action == EnterKind.NEWLINE) Symbol.RETURN else null)
        val space = when {
            view?.converting == true -> "次候補"
            composing -> if (view!!.text.lastOrNull()?.let { it in 'A'..'Z' || it in 'a'..'z' } == true) "space" else "変換"
            direct -> "space"
            else -> "空白"
        }
        spaceKey?.show(space, if (composing) "空白・変換、左右に動かして文節調整" else "空白、左右に動かしてカーソル移動")
    }

    private fun commaLabel() = when (route.kind) {
        Route.Kind.EMAIL -> "@"
        Route.Kind.URL -> "/"
        else -> if (direct) "," else "、"
    }
    private fun periodLabel() = if (direct) "." else "。"

    private fun footer() = line {
        val abc = page == Page.ABC
        key(if (abc) "?123" else "ABC",1.65f,KeyTone.UTILITY,16f) {
            selectPage(if (abc) Page.SYMBOLS else Page.ABC)
        }
        commaKey = key(commaLabel(),1.22f,size=20f,alt={ send(KeyAction.Literal(",")) }) {
            send(KeyAction.Type(if (direct) commaLabel() else ","))
        }
        spaceKey = key("空白",3.95f,tone=KeyTone.SPACE,size=15f,
            move={ send(KeyAction.Move(it,resize=view != null)) },
            alt={ if (view != null) send(KeyAction.Convert) else send(KeyAction.Switch) }) { send(KeyAction.Space) }
        periodKey = key(periodLabel(),1.22f,size=20f,alt={ send(KeyAction.Literal(".")) }) { send(KeyAction.Type(".")) }
        ok(1.96f)
    }

    private fun symbols() {
        val extra = page == Page.MORE
        // Each sheet includes digits and the same bottom control positions.
        if (numbers) line(digitHeight) { digits() }
        if (!numbers) line { digits() }
        fun LinearLayout.printables(items: String) {
            items.forEach { c ->
                key(c.toString(),size=20f) {
                    if (c.code > 127) send(KeyAction.Literal(c.toString())) else send(KeyAction.Type(c.toString()))
                }
            }
        }
        val rows = PrintableLayout.rows(extra, numbers)
        for (row in rows.dropLast(1)) line { printables(row) }
        line {
            key(if (extra) "1/2" else "2/2",1.5f,KeyTone.UTILITY,15f) {
                selectPage(if (extra) Page.SYMBOLS else Page.MORE)
            }
            printables(rows.last())
            erase(1.5f)
        }
        footer()
    }

    private fun pad() {
        val phone = route.kind == Route.Kind.PHONE
        val date = route.kind == Route.Kind.DATE
        val side = when {
            phone -> listOf("+","*","#")
            date -> listOf("/",":","-")
            else -> listOf(if (route.signed) "-" else "", if (route.decimal) "." else "", "")
        }
        fun LinearLayout.n(c: String, width: Float = 1f) {
            if (c.isEmpty()) add(Space(context),0,1,width)
            else key(c,width,size=22f) { send(KeyAction.Literal(c)) }
        }
        val h = keyHeight + if (numbers) digitHeight/4 else 0
        for (i in 0..2) line(h) {
            for (j in 1..3) n((3*i+j).toString())
            if (i == 0) erase(1f) else n(side[i-1])
        }
        line(h) { n(side[2]); n("0"); ok(2f) }
    }

    private fun emoji() {
        val rows = listOf(
            listOf("😊","😂","🥹","😍","🥰","😎","😅","😭"),
            listOf("👍","🙏","👏","🙌","👋","👌","💪","🤔"),
            listOf("❤️","✨","🔥","🎉","💡","🌸","☀️","🌙"),
            listOf("🐱","🐶","🍣","🍺","☕","🎂","✅","💯")
        )
        val h = (keyHeight*3 + if (numbers) digitHeight else 0) / 4
        rows.forEach { row ->
            line(h) { row.forEach { e -> key(e,tone=KeyTone.EMOJI,size=23f) { send(KeyAction.Literal(e)) } } }
        }
        line {
            key("ABC",1.6f,KeyTone.UTILITY,16f) { selectPage(Page.ABC) }
            key("空白",3f,tone=KeyTone.SPACE,size=16f) { send(KeyAction.Space) }
            erase(1.2f)
            ok(1.5f)
        }
    }

    /** Only local layout controls here. No clipboard or network-backed actions. */
    private fun tools() {
        val prefs = context.prefs()
        val height = (keyHeight*4 + if (numbers) digitHeight else 0)/2
        fun LinearLayout.tile(glyph: Symbol, title: String, flag: String? = null, default: Boolean = true,
                              run: () -> Unit = {}) {
            val enabled = if (flag!=null) prefs.getBoolean(flag,default) else null
            val foreground = if (enabled==true) p.onPrimary else p.text
            add(context.column().apply {
                gravity = Gravity.CENTER
                background = context.touch(if (enabled==true) p.primary else p.key,20,0x40888888)
                add(context.icon(glyph,foreground,23),36,32)
                add(context.label(title,13,foreground,true).apply {
                    gravity = Gravity.CENTER
                    isSingleLine = true
                    setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP)
                },FILL,23,top=1,left=3,right=3)
                contentDescription = if (enabled==null) title else title + if (enabled) "、オン" else "、オフ"
                isSelected = enabled == true
                tappable {
                    if (flag == null) run() else {
                        prefs.edit().putBoolean(flag,enabled!=true).apply()
                        refreshStyle()
                        drawKeys()
                        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
                    }
                }
            },0,FILL,1f,left=3,top=3,right=3,bottom=3)
        }
        line(height) {
            tile(Symbol.NUMBER,"数字の行","digits",false)
            tile(Symbol.KEYS,"キーの背景","keyFaces")
            tile(Symbol.VIBRATION,"キーの振動","haptic")
        }
        line(height) {
            tile(Symbol.BOOK,"ユーザー辞書") { send(KeyAction.Dictionary) }
            tile(Symbol.GLOBE,"キーボード選択") { send(KeyAction.Switch) }
            tile(Symbol.SETTINGS,"入力設定") { send(KeyAction.Options) }
        }
    }

    private fun moreChoices() {
        fun LinearLayout.function(text: String, key: KeyAction) {
            key(text,tone=KeyTone.UTILITY,size=15f) {
                if (key !is KeyAction.Move) selectPage(lastPage)
                send(key)
            }
        }
        line {
            function("ひらがな",KeyAction.Format(0x75))
            function("カタカナ",KeyAction.Format(0x76))
            function("英字",KeyAction.Format(0x79))
            function("変換",KeyAction.Convert)
        }
        line {
            function("前の文節", KeyAction.Move(-1))
            function("縮める", KeyAction.Move(-1,true))
            function("伸ばす", KeyAction.Move(1,true))
            function("次の文節", KeyAction.Move(1))
        }
        val scroll = ScrollView(context)
        val list = context.column()
        expandedList = list
        fillExpandedList(list)
        scroll.addView(list)
        keys.add(scroll, FILL, keyHeight*2 + if (numbers) digitHeight else 0)
    }

    private fun fillExpandedList(list: LinearLayout) {
        list.removeAllViews()
        val cols = if (dense) 2 else 3
        val words = candidates
        if (words.isEmpty()) {
            list.add(context.label("「変換」で候補を表示できます",14,p.sub).apply { pad(16,12) })
        }
        words.chunked(cols).forEachIndexed { row, rowItems ->
            list.add(context.row().apply {
                rowItems.forEachIndexed { col, item ->
                    add(choiceButton(row*cols+col,item).apply {
                        ellipsize = TextUtils.TruncateAt.END
                        pad(6,0)
                    },0,44,1f,left=2,right=2,bottom=4)
                }
                repeat(cols - rowItems.size) { add(Space(context),0,1,1f) }
            })
        }
    }
}
