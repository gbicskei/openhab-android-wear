package org.openhab.habdroid.wear.util

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Text a view model hands to the UI. It carries a string resource id (or text that came from the
 * server and is shown as is), so view models need no [Context] and the text follows the app language.
 */
sealed interface UiText {
    /** A string resource; [args] fill its positional placeholders. */
    data class Res(@StringRes val id: Int, val args: List<Any> = emptyList()) : UiText

    /** A plural string resource; [count] selects the quantity, [args] fill its placeholders. */
    data class Plural(@PluralsRes val id: Int, val count: Int, val args: List<Any> = emptyList()) : UiText

    /** Text that is shown unchanged, such as an error message sent by the server. */
    data class Plain(val text: String) : UiText

    fun resolve(context: Context): String = when (this) {
        is Res -> context.getString(id, *args.toTypedArray())
        is Plural -> context.resources.getQuantityString(id, count, *args.toTypedArray())
        is Plain -> text
    }

    companion object {
        fun res(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())
        fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): UiText = Plural(id, count, args.toList())
    }
}

@Composable
fun UiText.asString(): String = resolve(LocalContext.current)

/** The message of this error, or the string resource [fallback] if it has none. */
fun Throwable.uiText(@StringRes fallback: Int): UiText =
    localizedMessage?.let { UiText.Plain(it) } ?: UiText.res(fallback)
