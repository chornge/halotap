package com.halotap.app.wear.tile

import androidx.compose.ui.graphics.toArgb
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.halotap.app.wear.Amber
import com.halotap.app.wear.Dim
import com.halotap.app.wear.Ink
import com.halotap.app.wear.MainActivity

/**
 * One swipe from the watch face to the hold screen.
 *
 * Deliberately shows no session state: the system, not this app, decides when a tile is
 * re-rendered, so any status shown could be stale exactly where the user would rely on it.
 */
class HalotapTileService : TileService() {

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest,
    ): ListenableFuture<TileBuilders.Tile> = immediate(tile(packageName))

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> = immediate(
        ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).build(),
    )

    /** `CallbackToFutureAdapter`, not `ResolvableFuture`: that one is `@RestrictTo`. */
    private fun <T : Any> immediate(value: T): ListenableFuture<T> =
        CallbackToFutureAdapter.getFuture { completer ->
            completer.set(value)
            "halotap.tile"
        }

    internal companion object {

        /** Bump whenever the tile's resources change. */
        const val RESOURCES_VERSION = "1"

        const val CLICK_ID = "open"

        /** Separate from the protected [onTileRequest] so an instrumented test can call it. */
        internal fun tile(packageName: String): TileBuilders.Tile =
            TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES_VERSION)
                .setTileTimeline(
                    TimelineBuilders.Timeline.Builder()
                        .addTimelineEntry(
                            TimelineBuilders.TimelineEntry.Builder()
                                .setLayout(
                                    LayoutElementBuilders.Layout.Builder()
                                        .setRoot(wayIn(packageName))
                                        .build(),
                                )
                                .build(),
                        )
                        .build(),
                )
                .build()

        /** The whole tile is the tap target, so it can be hit without aiming. */
        internal fun wayIn(packageName: String): LayoutElementBuilders.LayoutElement =
            LayoutElementBuilders.Box.Builder()
                .setWidth(expand())
                .setHeight(expand())
                .setModifiers(
                    ModifiersBuilders.Modifiers.Builder()
                        .setBackground(
                            ModifiersBuilders.Background.Builder()
                                .setColor(argb(Ink.toArgb()))
                                .build(),
                        )
                        .setClickable(
                            ModifiersBuilders.Clickable.Builder()
                                .setId(CLICK_ID)
                                .setOnClick(
                                    ActionBuilders.LaunchAction.Builder()
                                        .setAndroidActivity(
                                            ActionBuilders.AndroidActivity.Builder()
                                                .setPackageName(packageName)
                                                .setClassName(MainActivity::class.java.name)
                                                .build(),
                                        )
                                        .build(),
                                )
                                .build(),
                        )
                        .build(),
                )
                .addContent(
                    LayoutElementBuilders.Column.Builder()
                        .addContent(line(text = "HALOTAP", size = 20f, color = Amber.toArgb()))
                        .addContent(line(text = "Tap to arm", size = 13f, color = Dim.toArgb()))
                        .build(),
                )
                .build()

        private fun line(text: String, size: Float, color: Int): LayoutElementBuilders.Text =
            LayoutElementBuilders.Text.Builder()
                .setText(text)
                .setFontStyle(
                    LayoutElementBuilders.FontStyle.Builder()
                        .setSize(sp(size))
                        .setColor(argb(color))
                        .build(),
                )
                .build()
    }
}
