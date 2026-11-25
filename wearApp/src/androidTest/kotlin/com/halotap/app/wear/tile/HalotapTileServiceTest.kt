package com.halotap.app.wear.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The tile, asked what it would actually render and where its tap goes.
 *
 * Worth testing because the failure mode is invisible. A tile whose click action names the
 * wrong activity, or no activity, draws exactly the same pixels as one that works: the user
 * taps, nothing happens, and the one time they needed the app to open quickly it did not open
 * at all. Nothing on screen would have told anyone.
 *
 * Driven through `HalotapTileService.tile` rather than the service itself, because
 * `TestTileClient` drives a `TileService` through a Robolectric service controller and dies on
 * a device with `Looper cannot be cast to ShadowedObject`. See that function for the rest.
 */
class HalotapTileServiceTest {

    /// The package name is passed in rather than read from a context, which is what lets this
    /// run without a service lifecycle at all.
    private fun tile() = HalotapTileService.tile(packageName = "com.halotap.app")

    @Test
    fun tappingItOpensThisAppsOwnActivity() {
        val launch = root().modifiers!!.clickable!!.onClick
        assertTrue(launch is ActionBuilders.LaunchAction, "$launch")
        val activity = (launch as ActionBuilders.LaunchAction).androidActivity!!

        // Spelled out rather than compared to the same constant the tile used, which would pass
        // against any two matching mistakes.
        assertEquals("com.halotap.app", activity.packageName)
        assertEquals("com.halotap.app.wear.MainActivity", activity.className)
    }

    @Test
    fun theWholeTileIsTheTarget() {
        // Not a button somewhere in the middle. It has to be hit without being aimed at, by
        // someone walking, in the dark.
        assertTrue(root().width is DimensionBuilders.ExpandedDimensionProp)
        assertTrue(root().height is DimensionBuilders.ExpandedDimensionProp)
    }

    @Test
    fun itClaimsNothingAboutWhetherTheWatchIsArmed() {
        // The design decision, pinned. The system decides when a tile is re-rendered, so
        // anything stateful here could only promise it was true at some point -- and a face
        // claiming ON WATCH over a session that ended is the one lie that matters. Adding state
        // to this tile should have to break a test and be argued for.
        assertEquals(listOf("HALOTAP", "Tap to arm"), textIn(root()))
    }

    @Test
    fun itDeclaresTheResourcesVersionItServes() {
        // The system caches images against this. Saying one thing here and another in
        // onTileResourcesRequest is how a tile ends up rendering nothing at all.
        assertEquals(HalotapTileService.RESOURCES_VERSION, tile().resourcesVersion)
    }

    private fun root(): LayoutElementBuilders.Box =
        tile().tileTimeline!!.getTimelineEntries()[0].layout!!.root as LayoutElementBuilders.Box

    private fun textIn(element: LayoutElementBuilders.LayoutElement): List<String> =
        when (element) {
            is LayoutElementBuilders.Text -> listOfNotNull(element.text?.value)
            is LayoutElementBuilders.Box -> element.contents.flatMap(::textIn)
            is LayoutElementBuilders.Column -> element.contents.flatMap(::textIn)
            is LayoutElementBuilders.Row -> element.contents.flatMap(::textIn)
            else -> emptyList()
        }
}
