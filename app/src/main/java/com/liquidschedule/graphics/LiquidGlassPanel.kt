package com.liquidschedule.graphics

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.LinearLayout
import com.liquidschedule.domain.WidgetTheme

/** Rounded app surface painted with the same reflective glass material as the home-screen widget. */
class LiquidGlassPanel(
    context: Context,
    private val density: Float,
    private var theme: WidgetTheme
) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        background = GradientDrawable().apply {
            setColor(android.graphics.Color.TRANSPARENT)
            cornerRadius = 22f * density
        }
        setWillNotDraw(false)
        elevation = 5f * density
        clipToOutline = true
        clipToPadding = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    fun updateTheme(theme: WidgetTheme) {
        if (this.theme != theme) {
            this.theme = theme
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())
        LiquidGlassRenderer.drawSurface(canvas, rect, 22f * density, density, theme)
        LiquidGlassRenderer.drawRuntimeGlass(canvas, rect, 22f * density, theme)
        super.onDraw(canvas)
    }
}
