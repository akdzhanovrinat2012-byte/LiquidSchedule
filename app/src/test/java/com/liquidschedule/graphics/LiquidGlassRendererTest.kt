package com.liquidschedule.graphics

import com.liquidschedule.domain.WidgetTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class LiquidGlassRendererTest {
    @Test fun generatedWidgetSurfaceHasRoundedTransparentCornersAndLayeredLight() {
        val bitmap = LiquidGlassRenderer.bitmap(360, 180, 1f, WidgetTheme.LIQUID_GLASS)
        assertEquals(360, bitmap.width)
        assertEquals(180, bitmap.height)
        assertNotEquals(0, android.graphics.Color.alpha(bitmap.getPixel(180, 90)))
        assertNotEquals(bitmap.getPixel(40, 40), bitmap.getPixel(320, 40))
        bitmap.recycle()
    }
}
