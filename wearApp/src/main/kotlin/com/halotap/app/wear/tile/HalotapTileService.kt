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
 * The app was only reachable through the launcher, which means scrolling a grid of icons in the
 * dark at the moment somebody has decided to walk home a different way. A tile sits one swipe
 * from the face. It is the difference between the app being used and the app being the thing
 * you wish you had opened.
 *
 * **It deliberately shows no state.** A tile that said ON WATCH would be the most useful thing
 * on this screen and the most dangerous: the system decides when a tile is re-rendered, not
 * this app, so the only guarantee is that whatever it says was true at some point. A watch
 * face claiming a session is live when it ended twenty minutes ago is a lie in the exact place
 * a user would rely on it, and they would have no way to tell. The app itself is the only
 * honest answer to "am I covered", so the tile's whole job is to get there quickly.
 *
 * That is also why there is no freshness interval: nothing here goes stale, because nothing
 * here is a fact about the session.
 */
class HalotapTileService : TileService() {

    override fun onTileRequest(
        requestParams: RequestBuilders.TileRequest,
    ): ListenableFuture<TileBuilders.Tile> = immediate(tile(packageName))

    /** No images, so this is an empty set at a fixed version rather than absent. */
    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> = immediate(
        ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).build(),
    )

    /**
     * A future that is already finished, because nothing here is computed asynchronously.
     *
     * `CallbackToFutureAdapter` rather than `ResolvableFuture`, which is the shorter spelling
     * and is annotated `@RestrictTo(LIBRARY_GROUP_PREFIX)`: AndroidX-internal, and Android lint
     * refuses it from app code. The tag is what shows up if one of these is ever left pending,
     * which these cannot be.
     */
    private fun <T : Any> immediate(value: T): ListenableFuture<T> =
        CallbackToFutureAdapter.getFuture { completer ->
            completer.set(value)
            "halotap.tile"
        }

    internal companion object {

        /** Bumped only when the images change, and there are none. */
        const val RESOURCES_VERSION = "1"

        /** Identifies the tap in the tile's own protocol; this tile has only the one. */
        const val CLICK_ID = "open"

        /**
         * Everything the system is handed, built from the package name and nothing else.
         *
         * A function rather than inline in [onTileRequest] so that a test can have it. The
         * obvious route, `TestTileClient`, turns out to be unusable here: both its constructors
         * take a live `TileService`, and it drives one through a Robolectric service controller,
         * which cannot run in an instrumented test. `onTileRequest` is `protected abstract`, so
         * it cannot be called from a test either without opening this class up for no other
         * reason. What is left untested is the single expression that delegates to this.
         */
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

        /**
         * The whole tile is the target.
         *
         * A small button would be the conventional shape and the wrong one here. The point is
         * to be hit without being aimed at, by someone walking, in the dark, possibly already
         * worried, so the tappable area is every pixel of it.
         *
         * Colours come from [Ink], [Amber] and [Dim] rather than being written out again, so
         * the tile cannot drift away from the screen it leads to. Same module, same values.
         */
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
