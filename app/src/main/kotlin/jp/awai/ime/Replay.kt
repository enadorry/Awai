// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.Context
import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.meltype.keyboard.core.ImeFieldFacts
import app.meltype.keyboard.core.ImeJson
import app.meltype.keyboard.core.ImeView
import app.meltype.keyboard.core.MeltypeCoreHost
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.min

/** Only the immutable, shipped examples are used for validation. No InputConnection is involved. */
internal data class Example(val id: String, val group: String, val field: String, val keys: String, val expected: String) {
    val route: Route get() {
        val text = InputType.TYPE_CLASS_TEXT
        val number = InputType.TYPE_CLASS_NUMBER
        val type = when (this.field) {
            "text", "private" -> text
            "email" -> text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            "uri" -> text or InputType.TYPE_TEXT_VARIATION_URI
            "password" -> text or InputType.TYPE_TEXT_VARIATION_PASSWORD
            "number" -> number
            "numberPassword" -> number or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            "phone" -> InputType.TYPE_CLASS_PHONE
            else -> error("Unknown sample type")
        }
        return Route.of(type, if (this.field == "private") EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING else 0)
    }

    companion object {
        fun load(context: Context, asset: String = "cases.tsv") = context.assets.open(asset).bufferedReader().useLines { lines ->
            lines.drop(1).filter { it.isNotBlank() }.map { line ->
                val cells = line.split('\t')
                require(cells.size == 5 && cells.all { it.isNotEmpty() })
                Example(cells[0], cells[1], cells[2], cells[3], cells[4])
            }.toList()
        }
    }
}

internal data class Outcome(val example: Example, val actual: String, val live: String, val candidates: List<String>) {
    val matches get() = actual == example.expected
}

/**
 * A small model of an initially empty editor. Use identical JSON events to the on-screen keys.
 * Give live conversion its normal asynchronous callback before pressing Enter. Every example
 * begins with fresh focus, and no word is learned. Timing isn't a measure of hardware latency.
 */
internal class Replay(private val engine: Engine) : AutoCloseable {
    private val changed = Semaphore(0)
    private val signal = { changed.release() }
    private val host: MeltypeCoreHost
    init {
        check(engine.samples)
        host = engine.open()
        engine.ready = signal
    }

    fun run(example: Example, onStep: ((String, String, ImeView?) -> Unit)? = null): Outcome {
        val route = example.route
        if (route.direct) return Outcome(example, example.keys, example.keys, emptyList())
        var committed = ""
        var view: ImeView? = null
        fun facts() = ImeFieldFacts(
            before = if (route.canRead) committed.takeLast(160) else null,
            after = if (route.canRead) "" else null,
            composing = !view?.text.isNullOrEmpty(), traits = route.policy.traits,
            app = "jp.awai.ime.samples"
        )
        fun send(event: String): Boolean {
            val response = ImeJson.parse(checkNotNull(host.handle(event)))
            response.commits.forEach {
                check(it.moveCaretBack == 0) { "Samples must be linear" }
                committed += it.text
            }
            view = response.view
            return response.consumed
        }
        fun refresh() {
            if (changed.drainPermits() > 0 && view != null) send(ImeJson.conversionFinished(facts()))
        }
        fun settle() {
            if (view == null) return
            val until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(3000)
            val quiet = TimeUnit.MILLISECONDS.toNanos(160)
            do {
                val timeout = min(quiet, until - System.nanoTime())
                if (timeout <= 0 || !changed.tryAcquire(timeout, TimeUnit.NANOSECONDS)) break
                changed.drainPermits()
                if (view != null) send(ImeJson.conversionFinished(facts()))
            } while (view != null)
            // The notification can race the last release. Refresh once more before reading.
            if (view != null) send(ImeJson.conversionFinished(facts()))
        }
        changed.drainPermits()
        send(ImeJson.focusEntered(facts()))
        example.keys.forEachIndexed { index, ch ->
            refresh()
            if (!send(ImeJson.characterKey(ch.code, ch.isUpperCase(), facts()))) committed += ch
            send(ImeJson.keyReleased(0, false, 0, facts()))
            onStep?.invoke(example.keys.take(index + 1), committed + view?.text.orEmpty(), view)
        }
        settle()
        val live = committed + view?.text.orEmpty()
        val candidates = view?.candidates?.items.orEmpty().take(12)
        if (!view?.text.isNullOrEmpty()) {
            send(ImeJson.virtualKey(ImeJson.VK_RETURN, facts()))
            send(ImeJson.keyReleased(ImeJson.VK_RETURN, false, 0, facts()))
        }
        if (view != null) send(ImeJson.commitRequested(facts()))
        val output = Outcome(example, committed, live, candidates)
        send(ImeJson.committedByApp(null, focusLeft = true))
        return output
    }

    override fun close() {
        if (engine.ready === signal) engine.ready = null
        host.close()
    }
}
