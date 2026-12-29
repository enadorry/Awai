// SPDX-License-Identifier: GPL-3.0-or-later
package jp.awai.ime

import android.text.InputType
import android.view.inputmethod.EditorInfo
import app.meltype.keyboard.input.FieldPolicy
import app.meltype.keyboard.input.fieldPolicy

/** Decide before touching InputConnection. Direct fields never reach the language engine. */
internal data class Route(
    val policy: FieldPolicy,
    val kind: Kind,
    val decimal: Boolean = false,
    val signed: Boolean = false
) {
    enum class Kind { TEXT, PASSWORD, EMAIL, URL, NUMBER, PHONE, DATE, LITERAL, RAW }

    val direct get() = kind != Kind.TEXT
    val numeric get() = policy.symbols
    val canRead get() = !direct && !policy.isPrivate
    val sensitive get() = policy.isPassword || policy.isPrivate

    companion object {
        fun of(type: Int, options: Int = 0): Route {
            val cls = type and InputType.TYPE_MASK_CLASS
            val variation = type and InputType.TYPE_MASK_VARIATION
            val policy = fieldPolicy(type, options)
            val kind = when {
                cls == InputType.TYPE_NULL -> Kind.RAW
                policy.isPassword -> Kind.PASSWORD
                cls == InputType.TYPE_CLASS_PHONE -> Kind.PHONE
                cls == InputType.TYPE_CLASS_DATETIME -> Kind.DATE
                cls == InputType.TYPE_CLASS_NUMBER -> Kind.NUMBER
                FieldPolicy.EMAIL in policy.traits -> Kind.EMAIL
                cls == InputType.TYPE_CLASS_TEXT && variation == InputType.TYPE_TEXT_VARIATION_URI -> Kind.URL
                options and EditorInfo.IME_FLAG_FORCE_ASCII != 0 -> Kind.LITERAL
                else -> Kind.TEXT
            }
            return Route(policy, kind, type and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0,
                type and InputType.TYPE_NUMBER_FLAG_SIGNED != 0)
        }
    }
}
