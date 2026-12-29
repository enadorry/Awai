// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.editor

import android.app.Activity
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout

/** Debug-only synthetic target. There is no test UI or export hook in the release APK. */
class EditorTestActivity : Activity() {
    lateinit var field: EditText
    var submitted = 0
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        field = EditText(this).apply {
            setSingleLine(true)
            setTextColor(android.graphics.Color.BLACK)
            textSize = 19f
            isSaveEnabled = false
            setOnEditorActionListener { _, action, _ ->
                if (action == EditorInfo.IME_ACTION_SEND) { submitted++; true } else false
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            setPadding(20,100,20,15)
            addView(field, LinearLayout.LayoutParams(-1,-2))
        }
        setContentView(root)
        field.post { reset() }
    }
    fun reset(type: Int = InputType.TYPE_CLASS_TEXT, flags: Int = 0) {
        submitted = 0
        field.inputType = type
        field.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_ACTION_SEND or flags
        field.setText("")
        field.requestFocus()
        val manager = getSystemService(InputMethodManager::class.java)
        manager.restartInput(field)
        manager.showSoftInput(field,0)
    }
}
