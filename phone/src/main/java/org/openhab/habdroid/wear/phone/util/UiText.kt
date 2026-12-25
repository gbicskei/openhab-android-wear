package org.openhab.habdroid.wear.phone.util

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
        is Res -> context.getString(id, *resolveArgs(context, args))
        is Plural -> context.resources.getQuantityString(id, count, *resolveArgs(context, args))
        is Plain -> text
    }

    companion object {
        private fun resolveArgs(context: Context, args: List<Any>): Array<Any> =
            args.map { if (it is UiText) it.resolve(context) else it }.toTypedArray()

        fun res(@StringRes id: Int, vararg args: Any): UiText = Res(id, args.toList())
        fun plural(@PluralsRes id: Int, count: Int, vararg args: Any): UiText = Plural(id, count, args.toList())
    }
}

@Composable
fun UiText.asString(): String = resolve(LocalContext.current)

/**
 * An error whose message for the user is a [UiText]. [message] stays English and is for logs only.
 */
open class LocalizedException(val text: UiText, message: String) : Exception(message)

/**
 * The text to show for this error: the [LocalizedException] text, else the message of the error
 * (text from a server or a system exception, shown as is), else the string resource [fallback].
 */
fun Throwable.uiText(@StringRes fallback: Int): UiText =
    (this as? LocalizedException)?.text
        ?: localizedMessage?.let { UiText.Plain(it) }
        ?: UiText.res(fallback)
