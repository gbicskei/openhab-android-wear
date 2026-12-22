package org.openhab.habdroid.wear.tile

import androidx.wear.protolayout.TypeBuilders
import androidx.wear.protolayout.expression.AnimationParameterBuilders
import androidx.wear.protolayout.expression.DynamicBuilders
import androidx.wear.protolayout.expression.VersionBuilders

/**
 * The tile's status dot: [color] shows whether the SSE stream is open (green) or not (red);
 * [blinking] shows that a request to the openHAB server is running.
 */
data class StatusDot(val color: Int, val blinking: Boolean)

internal const val DOT_GREEN = 0xFF4CAF50.toInt()
internal const val DOT_RED = 0xFFF44336.toInt()

/** Opacity of a blinking dot where the renderer can't animate it. */
internal const val DOT_STATIC_BUSY_OPACITY = 0.4f
private const val BLINK_HALF_PERIOD_MS = 450L
private const val BLINK_MIN_OPACITY = 0.15f

internal fun statusDot(sseConnected: Boolean, busy: Boolean) =
    StatusDot(color = if (sseConnected) DOT_GREEN else DOT_RED, blinking = busy)

/** Dynamic (animated) values need renderer schema 1.200 (ProtoLayout 1.2) or newer. */
internal fun supportsDynamicAnimation(version: VersionBuilders.VersionInfo): Boolean =
    version.major > 1 || (version.major == 1 && version.minor >= 200)

/**
 * Opacity for a blinking dot: an endless fade 1 → [BLINK_MIN_OPACITY] → 1 when the renderer can
 * animate, otherwise a static dimmed dot. The static value is also the fallback the renderer uses
 * when animations are off (battery saver, ambient).
 */
internal fun blinkOpacity(animate: Boolean): TypeBuilders.FloatProp {
    val prop = TypeBuilders.FloatProp.Builder(DOT_STATIC_BUSY_OPACITY)
    if (animate) {
        prop.setDynamicValue(
            DynamicBuilders.DynamicFloat.animate(
                1f,
                BLINK_MIN_OPACITY,
                AnimationParameterBuilders.AnimationSpec.Builder()
                    .setAnimationParameters(
                        AnimationParameterBuilders.AnimationParameters.Builder()
                            .setDurationMillis(BLINK_HALF_PERIOD_MS)
                            .build()
                    )
                    .setRepeatable(AnimationParameterBuilders.Repeatable.INFINITE_REPEATABLE_WITH_REVERSE)
                    .build()
            )
        )
    }
    return prop.build()
}

/**
 * Whether a status-dot change should redraw the tile: only while live updates are allowed (tile
 * entered, session not ended by a safety rule) and the screen is interactive. The "tile visible"
 * flag alone stays true after the screen turns off, until a leave event or a safety stop.
 */
internal fun shouldRedrawStatusDot(liveAllowed: Boolean, screenInteractive: Boolean): Boolean =
    liveAllowed && screenInteractive
