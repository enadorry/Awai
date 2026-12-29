// SPDX-License-Identifier: GPL-3.0-or-later
// Awai, 2026-12-28. Uses the Meltype contributors' Android protocol and editor bridge.
package jp.awai.ime

import android.content.Context
import android.content.Intent
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputConnection
import app.meltype.keyboard.core.*
import app.meltype.keyboard.input.*
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * One host belongs to this service. All host events and editor edits are serialized on
 * the main looper. Dictionary loading and kana-to-kanji conversion stay off that looper.
 */
class AwaiService : InputMethodService() {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val engine by lazy { Engine.get(this) }
    private var host: MeltypeCoreHost? = null
    private var failed = false
    private var destroyed = false
    private var bound = false
    private var route = Route.of(0)
    private var raw = false
    private var options = 0
    private var start = -1
    private var end = -1
    private val startup = StartupText()
    private val caret = CaretWatch()
    private val context = EditorContext()
    private val adapter = CoreInputAdapter(caret, { currentInputConnection }, context::committed) { 0x5467BAA4 }
    private val editing = EditorBridge { currentInputConnection }
    private var board: KeyboardPanel? = null
    private val held = mutableMapOf<Pair<Int, Int>, HardwareKeyAction.CoreKey>()
    private val intercepted = mutableSetOf<Pair<Int, Int>>()
    private val available get() = bound && !route.direct && !raw && !failed && host != null
    private val pendingConfirm = PendingConfirm<InputConnection>()
    private val confirmTimeout = Runnable {
        if (pendingConfirm.active) {
            finishConfirm(force = true)
            render()
        }
    }
    private val refresh = Runnable {
        if (available && adapter.composing && currentInputConnection != null) {
            send(ImeJson.conversionFinished(facts()))
            if (pendingConfirm.active) finishConfirm(force = false)
            render()
        }
    }
    private val onReady: () -> Unit = {
        main.removeCallbacks(refresh)
        main.post(refresh)
    }

    override fun onCreate() {
        super.onCreate()
        engine.ready = onReady
        worker.execute {
            val opened = try { engine.open() } catch (_: Exception) { null } catch (_: LinkageError) { null }
            main.post {
                if (destroyed) {
                    opened?.close()
                } else {
                    host = opened
                    failed = opened == null
                    val pending = startup.ready()?.takeIf { available }
                    if (startup.active && pending == null) finishStartup()
                    if (available) enterField()
                    if (pending != null && available) {
                        startup.clear()
                        val ic = currentInputConnection
                        if (ic != null) {
                            // The first setComposingText replaces the preview in the same field.
                            // Present only the completed result, never an intermediate editor state.
                            caret.reset(pending.first, pending.first)
                            ic.beginBatchEdit()
                            try {
                                for (ch in pending.second) type(ch, ch.isUpperCase())
                            } finally { ic.endBatchEdit() }
                        }
                    } else finishStartup()
                    render()
                }
            }
        }
    }

    override fun onDestroy() {
        cancelConfirm()
        destroyed = true
        if (engine.ready === onReady) engine.ready = null
        main.removeCallbacks(refresh)
        worker.shutdown()
        board?.cancelTouches()
        startup.clear()
        context.clear()
        board = null
        host?.close()
        host = null
        super.onDestroy()
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onCreateInputView(): View {
        board?.cancelTouches()
        return KeyboardPanel(this, ::action).also {
            board = it
            it.reset(route, options)
            render()
        }
    }

    override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        // A restarted connection may already belong to a different field. Never copy
        // pending text into it, including when the new editor is a password field.
        discardSession()
        route = Route.of(attribute.inputType, attribute.imeOptions)
        context.attach(attribute, route)
        options = attribute.imeOptions
        start = attribute.initialSelStart
        end = attribute.initialSelEnd
        caret.reset(start, end)
        bound = true
        raw = false
        if (restarting) currentInputConnection?.finishComposingText()
        if (available) enterField()
        board?.reset(route, options)
        render()
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        board?.reset(route, options)
        matchNavigationBar()
        render()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        // The first onStartInputView can precede attachment of the IME's decor.
        window?.window?.decorView?.post { if (!destroyed) matchNavigationBar() }
    }

    // The IME has its own window. Follow the keyboard's tone even when the editor
    // uses the opposite theme, and leave the system buttons under Android's control.
    @Suppress("DEPRECATION")
    private fun matchNavigationBar() {
        val w = window?.window ?: return
        val p = board?.navigationPalette() ?: Palette.of(this)
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        if (Build.VERSION.SDK_INT >= 29) w.isNavigationBarContrastEnforced = false
        if (Build.VERSION.SDK_INT < 35) {
            w.navigationBarColor = if (Build.VERSION.SDK_INT < 27) android.graphics.Color.BLACK else p.keyboard
        }
        if (Build.VERSION.SDK_INT >= 27) {
            val light = View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            val flags = w.decorView.systemUiVisibility
            w.decorView.systemUiVisibility = if (p.dark) flags and light.inv() else flags or light
        }
        if (Build.VERSION.SDK_INT >= 30 && w.decorView.isAttachedToWindow) {
            val light = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            w.insetsController?.setSystemBarsAppearance(if (p.dark) 0 else light, light)
        }
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        cancelConfirm()
        board?.cancelTouches()
        finishStartup()
        if (adapter.composing) {
            currentInputConnection?.finishComposingText()
            context.invalidate()
            forget(focusLeft = finishingInput)
        }
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        cancelConfirm()
        finishStartup()
        if (adapter.composing) currentInputConnection?.finishComposingText()
        discardSession()
        bound = false
        super.onFinishInput()
    }

    private fun discardSession() {
        cancelConfirm()
        main.removeCallbacks(refresh)
        held.clear()
        intercepted.clear()
        startup.clear()
        if (bound && !route.direct) forget(focusLeft = true)
        adapter.clear()
        context.clear()
        board?.clearField()
    }

    private fun enterField() {
        send(ImeJson.focusEntered(facts()))
        // Return to bilingual input on focus. A literal override is for one editor only.
        if (!adapter.japanese) send(ImeJson.japaneseModeSelected(facts()))
    }

    private fun facts() = context.facts(route, adapter.composing)

    private fun send(event: String): Boolean {
        val instance = host ?: return false
        return try {
            adapter.apply(checkNotNull(instance.handle(event)))
        } catch (_: Exception) {
            fail()
        } catch (_: LinkageError) {
            fail()
        }
    }

    private fun fail(): Boolean {
        cancelConfirm()
        failed = true
        if (adapter.composing) currentInputConnection?.finishComposingText()
        adapter.clear()
        host?.close()
        host = null
        render()
        return false
    }

    /** The app has moved on. Do not apply an old host response to the current editor. */
    private fun forget(focusLeft: Boolean) {
        cancelConfirm()
        adapter.clear()
        val instance = host ?: return
        try {
            checkNotNull(instance.handle(ImeJson.committedByApp(null, focusLeft)))
        } catch (_: Exception) {
            fail()
        } catch (_: LinkageError) {
            fail()
        }
    }

    override fun onUpdateSelection(oldSelStart: Int, oldSelEnd: Int, newSelStart: Int, newSelEnd: Int,
                                   candidatesStart: Int, candidatesEnd: Int) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        start = newSelStart
        end = newSelEnd
        if (startup.active) {
            startup.selection(start, end, candidatesStart, candidatesEnd)
            if (!caret.isOwn(start, end, candidatesEnd, true)) {
                finishStartup()
                render()
            }
            return
        }
        if (!available) return
        val own = caret.isOwn(start, end, candidatesEnd, adapter.composing)
        if (!own) {
            cancelConfirm()
            context.invalidate()
            if (adapter.composing) {
                currentInputConnection?.finishComposingText()
                forget(false)
            } else send(ImeJson.caretMoved(facts()))
            render()
        }
    }

    private fun render() {
        board?.present(
            if (available) adapter.view else null, if (available) adapter.choices else emptyList(),
            adapter.selected, raw, host == null, failed, startup.active
        )
    }

    private fun through(vk: Int, shift: Boolean = false): Boolean {
        if (!available) return false
        val consumed = send(ImeJson.virtualKey(vk, facts(), shift))
        if (available) send(ImeJson.keyReleased(vk, false, 0, facts()))
        return consumed
    }

    private fun insert(text: String) {
        if (route.kind == Route.Kind.RAW && text.length == 1) {
            sendKeyChar(text.first())
        } else currentInputConnection?.commitText(text, 1)
        if (available) context.committed(text)
        caret.replaced(0, text.length)
    }

    private fun type(ch: Char, shift: Boolean = false) {
        if (!available) {
            insert(ch.toString())
            return
        }
        if (!send(ImeJson.characterKey(ch.code, shift, facts()))) insert(ch.toString())
        if (available) send(ImeJson.keyReleased(0, false, 0, facts()))
    }

    private fun commit() {
        if (available && adapter.composing) send(ImeJson.commitRequested(facts()))
    }

    private fun finishStartup() {
        if (startup.active) {
            currentInputConnection?.finishComposingText()
            startup.clear()
            context.invalidate()
        }
    }

    /** Keep a bounded preview while the native dictionaries are opening. */
    private fun duringStartup(a: KeyAction): Boolean {
        if (host != null || failed || !route.canRead || raw) return false
        val ic = currentInputConnection ?: return false
        val old = startup.text.length
        when {
            a is KeyAction.Type && startup.append(a.text, caret.position ?: minOf(start,end)) -> Unit
            a == KeyAction.Erase && startup.active -> startup.erase()
            else -> {
                val wasComposing = startup.active
                finishStartup()
                // A confirm key can never double as an unsolicited send.
                return wasComposing && a == KeyAction.Accept
            }
        }
        val preview = startup.text
        if (ic.setComposingText(preview, 1)) {
            caret.replaced(old, preview.length)
            if (!startup.active) ic.finishComposingText()
            return true
        }
        finishStartup()
        return false
    }

    private fun cancelConfirm() {
        main.removeCallbacks(confirmTimeout)
        pendingConfirm.cancel()
    }

    private fun finishConfirm(force: Boolean) {
        val take = pendingConfirm.take(currentInputConnection, available && adapter.composing,
            adapter.view?.awaitingConversion == true, force)
        if (!pendingConfirm.active) main.removeCallbacks(confirmTimeout)
        // Unlike an unconsumed Return key, this action can never send a message.
        if (take) through(ImeJson.VK_RETURN)
    }

    private fun deferConfirm(): Boolean {
        if (!available || !pendingConfirm.begin(currentInputConnection,adapter.composing,
            adapter.view?.awaitingConversion == true)) return false
        main.postDelayed(confirmTimeout,PendingConfirm.LIMIT_MS)
        // A notification may already have arrived while the screen was redrawing.
        main.removeCallbacks(refresh)
        main.post(refresh)
        return true
    }

    private fun action(a: KeyAction) {
        if (!bound) return
        if (pendingConfirm.active) {
            if (a == KeyAction.Accept) return
            finishConfirm(force = true)
        }
        if (a == KeyAction.Accept && deferConfirm()) return
        if (duringStartup(a)) {
            render()
            return
        }
        when (a) {
            is KeyAction.Type -> for (ch in a.text) type(ch, ch.isUpperCase())
            is KeyAction.Literal -> {
                commit()
                insert(a.text)
            }
            KeyAction.Erase -> if (!through(8)) {
                if (!route.canRead || start != end) sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                else editing.deleteBeforeCursor()
                context.invalidate()
                caret.lose()
            }
            KeyAction.Accept -> {
                val pending = adapter.composing
                if (!through(ImeJson.VK_RETURN) && !pending) {
                    context.invalidate()
                    caret.lose()
                    val target = enterAction(options)
                    if (target != null) currentInputConnection?.performEditorAction(target)
                    else sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
                }
            }
            KeyAction.Space -> type(' ')
            KeyAction.Convert -> if (available) type(' ', shift = true)
            is KeyAction.Format -> through(a.vk)
            is KeyAction.Choose -> if (available && a.view === adapter.view && a.index in adapter.view?.candidates?.items.orEmpty().indices) {
                send(ImeJson.candidateClicked(a.index, facts()))
            }
            is KeyAction.Move -> {
                val right = a.delta > 0
                if (adapter.composing) {
                    if (a.resize && adapter.view?.converting != true) through(ImeJson.VK_RIGHT)
                    repeat(abs(a.delta)) {
                        through(if (right) ImeJson.VK_RIGHT else ImeJson.VK_LEFT, a.resize)
                    }
                } else if (route.canRead) {
                    context.invalidate()
                    val pos = if (start < 0 || end < 0) null else if (right) maxOf(start,end) else minOf(start,end)
                    editing.moveCursor(a.delta, pos)?.let { start = it; end = it }
                } else {
                    repeat(abs(a.delta)) { sendDownUpKeyEvents(if (right) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT) }
                }
            }
            KeyAction.Raw -> if (!route.direct && !failed && host != null) {
                commit()
                context.invalidate()
                raw = !raw
                if (!raw) {
                    caret.reset(start, end)
                    enterField()
                }
            }
            KeyAction.Switch -> (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
            KeyAction.Dictionary, KeyAction.Options -> {
                commit()
                val screen = if (a==KeyAction.Dictionary) DictionaryActivity::class.java else OptionsActivity::class.java
                startActivity(Intent(this, screen).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
        render()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!bound || route.direct || failed || host == null) return super.onKeyDown(keyCode, event)
        val op = HardwareKeyMapper.map(event)
        val enter = op is HardwareKeyAction.CoreKey && op.vk == ImeJson.VK_RETURN &&
            !op.shift && !op.ctrl && !op.alt && !op.command
        if (enter && (pendingConfirm.active || deferConfirm())) {
            intercepted.add(event.deviceId to keyCode)
            return true
        }
        if (pendingConfirm.active) finishConfirm(force = true)
        if (raw && op != HardwareKeyAction.ModeToggle && op != HardwareKeyAction.ConsumeOnly)
            return super.onKeyDown(keyCode, event)
        val key = event.deviceId to keyCode
        val handled = when (op) {
            is HardwareKeyAction.CoreKey -> {
                held[key] = op
                send(ImeJson.hardwareKey(op.vk, op.ch, op.scanCode, op.shift, op.ctrl,
                    op.alt, op.command, op.capsLock, op.repeat, facts()))
            }
            HardwareKeyAction.ModeToggle -> {
                action(KeyAction.Raw)
                true
            }
            HardwareKeyAction.ConsumeOnly -> true
            else -> return super.onKeyDown(keyCode, event)
        }
        if (handled) intercepted.add(key) else {
            context.invalidate()
            caret.lose()
        }
        render()
        return handled || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val key = event.deviceId to keyCode
        val op = held.remove(key)
        if (available && op != null) {
            send(ImeJson.keyReleased(op.vk, event.isCanceled, op.scanCode, facts()))
            render()
        }
        return intercepted.remove(key) || super.onKeyUp(keyCode, event)
    }
}

internal sealed interface KeyAction {
    data class Type(val text: String) : KeyAction
    data class Literal(val text: String) : KeyAction
    data class Choose(val view: ImeView, val index: Int) : KeyAction
    data class Format(val vk: Int) : KeyAction
    data class Move(val delta: Int, val resize: Boolean = false) : KeyAction
    data object Erase : KeyAction
    data object Accept : KeyAction
    data object Space : KeyAction
    data object Convert : KeyAction
    data object Raw : KeyAction
    data object Switch : KeyAction
    data object Dictionary : KeyAction
    data object Options : KeyAction
}
