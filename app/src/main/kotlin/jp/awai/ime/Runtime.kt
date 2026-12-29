// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.content.Context
import app.meltype.keyboard.core.CoreMozcCallbacks
import app.meltype.keyboard.core.MeltypeCoreHost
import app.meltype.keyboard.core.coreDataDirectory
import app.meltype.keyboard.mozc.MozcConverter
import app.meltype.keyboard.mozc.MozcEngine
import java.io.File

/**
 * NativeAOT keeps the first callback for the life of the process. It must never own a
 * keyboard, an editor or an activity. The sample screen has its own process and files.
 */
internal class Engine private constructor(context: Context, val samples: Boolean) {
    private val app = context.applicationContext as android.app.Application
    private val data = if (samples) File(app.noBackupFilesDir, "sample_core") else coreDataDirectory(app)
    private val mozc = lazy {
        MozcEngine.open(app, samples)?.let { MozcConverter(it) }
    }
    @Volatile var ready: (() -> Unit)? = null
    private val callbacks = CoreMozcCallbacks(mozc) { ready?.invoke() }

    /** Called on a worker. New hosts share only dictionaries, settings and the converter. */
    fun open(): MeltypeCoreHost {
        checkNotNull(mozc.value) { "Mozc could not load its dictionary" }
        return MeltypeCoreHost.open(data, callbacks)
    }

    companion object {
        private var instance: Engine? = null
        @Synchronized fun get(context: Context, samples: Boolean = false): Engine {
            val current = instance ?: Engine(context, samples).also { instance = it }
            check(current.samples == samples) { "The sample process must be isolated" }
            return current
        }
    }
}
