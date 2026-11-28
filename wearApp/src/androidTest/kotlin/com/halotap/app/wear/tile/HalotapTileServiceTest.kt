package com.halotap.app.wear.tile

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.DimensionBuilders
import androidx.wear.protolayout.LayoutElementBuilders
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Driven through `HalotapTileService.tile`, not `TestTileClient`, which relies on Robolectric
 * and fails on a device.
 */
class HalotapTileServiceTest {

    private fun tile() = HalotapTileService.tile(packageName = "com.halotap.app")

    @Test
    fun tappingItOpensThisAppsOwnActivity() {
        val launch = root().modifiers!!.clickable!!.onClick
        assertTrue(launch is ActionBuilders.LaunchAction, "$launch")
        val activity = (launch as ActionBuilders.LaunchAction).androidActivity!!

        // Spelled out, not compared to the tile's own constant, which would hide a shared mistake.
        assertEquals("com.halotap.app", activity.packageName)
        assertEquals("com.halotap.app.wear.MainActivity", activity.className)
    }

    @Test
    fun theWholeTileIsTheTarget() {
        assertTrue(root().width is DimensionBuilders.ExpandedDimensionProp)
        assertTrue(root().height is DimensionBuilders.ExpandedDimensionProp)
    }

    @Test
    fun itClaimsNothingAboutWhetherTheWatchIsArmed() {
        // Pinned on purpose: adding session state to the tile should have to break a test.
        assertEquals(listOf("HALOTAP", "Tap to arm"), textIn(root()))
    }

    @Test
    fun itDeclaresTheResourcesVersionItServes() {
        // Must match onTileResourcesRequest, or the system's image cache can leave the tile blank.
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
