package com.liquidschedule.graphics

import com.liquidschedule.domain.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LiquidGlassRendererTest {
    @Test fun shaderSurfaceHonorsRequestedBitmapBounds() {
        val bitmap = LiquidGlassRenderer.bitmap(360, 180, 1f, WidgetTheme.LIQUID_GLASS)
        assertEquals(360, bitmap.width)
        assertEquals(180, bitmap.height)
        bitmap.recycle()
    }

    @Test fun eachThemeHasItsOwnGlassAccent() {
        val accents = WidgetTheme.values().map { LiquidGlassRenderer.accentColor(it) }.toSet()
        assertEquals(6, accents.size)
    }
}
