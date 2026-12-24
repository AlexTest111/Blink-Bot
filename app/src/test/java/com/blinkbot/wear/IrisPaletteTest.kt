package com.blinkbot.wear

import com.blinkbot.wear.face.EyeColor
import com.blinkbot.wear.face.IrisPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class IrisPaletteTest {
    @Test
    fun settingsEyeColorBuildsDistinctLimbalMidAndBounce() {
        for (color in EyeColor.entries) {
            val palette = IrisPalette.from(color)
            assertEquals(color.argb or 0xFF000000, palette.irisMid)
            val midLuma = IrisPalette.luminance(palette.irisMid)
            val limbalLuma = IrisPalette.luminance(palette.limbalRing)
            val deepLuma = IrisPalette.luminance(palette.irisDeep)
            val bounceLuma = IrisPalette.luminance(palette.irisBounce)
            assertTrue("${color.id} limbal should be darker than mid", limbalLuma < midLuma)
            assertTrue("${color.id} deep should sit between limbal and mid", deepLuma > limbalLuma)
            assertTrue("${color.id} deep should be darker than mid", deepLuma < midLuma)
            assertTrue("${color.id} bounce should be lighter than mid", bounceLuma > midLuma)
            assertTrue(limbalLuma < midLuma * 0.40f)
            assertTrue(deepLuma < midLuma * 0.55f)
        }
    }

    @Test
    fun differentSettingsColorsProduceDifferentIrisMids() {
        val amber = IrisPalette.from(EyeColor.AMBER)
        val cyan = IrisPalette.from(EyeColor.CYAN)
        val rose = IrisPalette.from(EyeColor.ROSE)
        assertNotEquals(amber.irisMid, cyan.irisMid)
        assertNotEquals(cyan.irisMid, rose.irisMid)
        assertNotEquals(amber.limbalRing, cyan.limbalRing)
        assertNotEquals(amber.irisBounce, cyan.irisBounce)
        assertEquals(EyeColor.AMBER.argb, amber.irisMid)
        assertEquals(EyeColor.CYAN.argb, cyan.irisMid)
    }

    @Test
    fun bounceIsAWarmPastelLerpTowardWhite() {
        val mid = EyeColor.EMERALD.argb
        val bounce = IrisPalette.fromArgb(mid).irisBounce
        val expected = IrisPalette.lerpRgb(mid, 0xFFFFFFFF, IrisPalette.BOUNCE_WHITE)
        assertEquals(expected, bounce)
        assertTrue(IrisPalette.luminance(bounce) > IrisPalette.luminance(mid))
    }
}
