package org.openhab.habdroid.wear.tile

import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders

/**
 * A full-size box that places [content] at ([left], [top]) measured from the physical top-left
 * corner of the tile, in dp.
 *
 * Alignment is `HORIZONTAL_ALIGN_LEFT`, not `START`: `START` flips to the right in right-to-left
 * layouts while the padding below is an absolute left offset (`rtlAware = false`), which pushed
 * every element against the right edge on RTL watches.
 */
internal fun positionedBox(
    screenW: Float,
    screenH: Float,
    left: Float,
    top: Float,
    content: LayoutElementBuilders.LayoutElement
): LayoutElementBuilders.Box =
    LayoutElementBuilders.Box.Builder()
        .setWidth(dp(screenW))
        .setHeight(dp(screenH))
        .setVerticalAlignment(LayoutElementBuilders.VERTICAL_ALIGN_TOP)
        .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_LEFT)
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setPadding(
                    ModifiersBuilders.Padding.Builder()
                        .setStart(dp(left))
                        .setTop(dp(top))
                        .setRtlAware(false)
                        .build()
                )
                .build()
        )
        .addContent(content)
        .build()
