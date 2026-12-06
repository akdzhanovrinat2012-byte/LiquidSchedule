package com.liquidschedule.graphics

import android.graphics.Bitmap
import android.os.Build
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.Drawable
import com.liquidschedule.domain.WidgetTheme
import kotlin.math.max

/** Shared GPU-friendly glass material renderer for in-app panels and RemoteViews bitmap surfaces. */
object LiquidGlassRenderer {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)

    fun drawBackdrop(canvas: Canvas, width: Float, height: Float, density: Float, theme: WidgetTheme) {
        val base = when (theme) {
            WidgetTheme.LIQUID_GLASS -> intArrayOf(Color.rgb(7, 15, 29), Color.rgb(11, 27, 47), Color.rgb(5, 11, 21))
            WidgetTheme.MIDNIGHT -> intArrayOf(Color.rgb(8, 13, 24), Color.rgb(19, 28, 43), Color.rgb(5, 8, 15))
            WidgetTheme.NEON -> intArrayOf(Color.rgb(11, 10, 27), Color.rgb(24, 17, 44), Color.rgb(7, 8, 20))
            WidgetTheme.AURORA -> intArrayOf(Color.rgb(5, 19, 24), Color.rgb(10, 34, 38), Color.rgb(4, 12, 19))
            WidgetTheme.ROSE_QUARTZ -> intArrayOf(Color.rgb(19, 11, 25), Color.rgb(39, 20, 39), Color.rgb(12, 8, 18))
            WidgetTheme.ARCTIC -> intArrayOf(Color.rgb(7, 17, 25), Color.rgb(19, 36, 48), Color.rgb(5, 12, 19))
        }
        val glow = accentColor(theme)
        paint.shader = LinearGradient(0f, 0f, width * .85f, height, base, null, Shader.TileMode.CLAMP)
        paint.style = Paint.Style.FILL
        canvas.drawRect(0f, 0f, width, height, paint)
        paint.shader = RadialGradient(width * .93f, height * .08f, max(width, height) * .88f,
            intArrayOf(withAlpha(glow, 92), withAlpha(glow, 28), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width, height, paint)
        paint.shader = RadialGradient(width * .02f, height * .8f, width * .65f,
            intArrayOf(withAlpha(glow, 30), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width, height, paint)
        paint.shader = null
    }

    fun drawSurface(canvas: Canvas, rect: RectF, radius: Float, density: Float, theme: WidgetTheme) {
        val colors = when (theme) {
            WidgetTheme.LIQUID_GLASS -> intArrayOf(0xC8243D57.toInt(), 0xAE1B2E46.toInt(), 0xCF0D1B2C.toInt())
            WidgetTheme.MIDNIGHT -> intArrayOf(0xCC27354D.toInt(), 0xB717263B.toInt(), 0xD10B1321.toInt())
            WidgetTheme.NEON -> intArrayOf(0xCA252C50.toInt(), 0xB7211B40.toInt(), 0xCF10162D.toInt())
            WidgetTheme.AURORA -> intArrayOf(0xC823524E.toInt(), 0xAE163B3C.toInt(), 0xCF0A2028.toInt())
            WidgetTheme.ROSE_QUARTZ -> intArrayOf(0xC84E3658.toInt(), 0xAE36253F.toInt(), 0xCF201729.toInt())
            WidgetTheme.ARCTIC -> intArrayOf(0xC83E5261.toInt(), 0xAE243746.toInt(), 0xCF101F2A.toInt())
        }
        val accent = accentColor(theme)
        val save = canvas.save()
        val shape = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(shape)

        // Translucent body and multi-axis color separation create the watery depth.
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(rect.left, rect.top, rect.right * .92f, rect.bottom,
            colors, floatArrayOf(0f, .48f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(rect, paint)
        paint.shader = RadialGradient(rect.right * .88f, rect.top + rect.height() * .03f,
            rect.width() * .77f, intArrayOf(withAlpha(accent, 100), withAlpha(accent, 24), Color.TRANSPARENT),
            floatArrayOf(0f, .47f, 1f), Shader.TileMode.CLAMP)
        canvas.drawRect(rect, paint)
        paint.shader = RadialGradient(rect.left + rect.width() * .05f, rect.bottom * .96f,
            rect.width() * .52f, intArrayOf(0x202D87C0, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawRect(rect, paint)

        // Broad specular streaks and curved caustics imitate light bending across a curved pane.
        val streak = Path().apply {
            moveTo(rect.left - radius, rect.top + rect.height() * .16f)
            cubicTo(rect.left + rect.width() * .22f, rect.top - rect.height() * .12f,
                rect.left + rect.width() * .63f, rect.top + rect.height() * .08f,
                rect.right + radius, rect.top + rect.height() * .02f)
            lineTo(rect.right + radius, rect.top + rect.height() * .13f)
            cubicTo(rect.left + rect.width() * .56f, rect.top + rect.height() * .25f,
                rect.left + rect.width() * .2f, rect.top + rect.height() * .08f,
                rect.left - radius, rect.top + rect.height() * .27f)
            close()
        }
        paint.shader = LinearGradient(rect.left, rect.top, rect.right, rect.top + rect.height() * .28f,
            intArrayOf(0x0079D8FF, 0x2A9DEAFF, 0x11E5F7FF, 0x0079D8FF), null, Shader.TileMode.CLAMP)
        canvas.drawPath(streak, paint)

        val gloss = Path().apply {
            moveTo(rect.left + rect.width() * .08f, rect.top + rect.height() * .48f)
            cubicTo(rect.left + rect.width() * .32f, rect.top + rect.height() * .33f,
                rect.left + rect.width() * .52f, rect.top + rect.height() * .53f,
                rect.right - rect.width() * .04f, rect.top + rect.height() * .35f)
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1f, 1.1f * density)
        paint.strokeCap = Paint.Cap.ROUND
        paint.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(0x007DC9F9, 0x30DFF7FF, 0x007DC9F9), null, Shader.TileMode.CLAMP)
        canvas.drawPath(gloss, paint)

        // A fine inner rim with a brighter upper edge gives the surface its glass thickness.
        paint.shader = LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(0x99DBF3FF.toInt(), 0x365A90B7, 0x152E5272, 0x668BC6E8),
            floatArrayOf(0f, .34f, .73f, 1f), Shader.TileMode.CLAMP)
        paint.strokeWidth = max(1f, density)
        canvas.drawRoundRect(rect, radius, radius, paint)
        val inner = RectF(rect).apply { inset(.8f * density, .8f * density) }
        paint.shader = LinearGradient(inner.left, inner.top, inner.right, inner.bottom,
            intArrayOf(0x2ADDF4FF, 0x08152940, 0x1B8FC6E8), null, Shader.TileMode.CLAMP)
        paint.strokeWidth = max(.7f, .7f * density)
        canvas.drawRoundRect(inner, max(0f, radius - density), max(0f, radius - density), paint)
        paint.shader = null
        paint.style = Paint.Style.FILL
        canvas.restoreToCount(save)
    }

    private var runtimeShaderObject: Any? = null
    private var runtimeShaderTheme: WidgetTheme? = null
    private val runtimePaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** Android 13+ AGSL adds flowing luminance/refraction bands to hardware-rendered app surfaces. */
    fun drawRuntimeGlass(canvas: Canvas, rect: RectF, radius: Float, theme: WidgetTheme) {
        if (Build.VERSION.SDK_INT < 33 || !canvas.isHardwareAccelerated) return
        runCatching {
            val existing = if (runtimeShaderTheme == theme) runtimeShaderObject as? RuntimeShader else null
            val shader = existing ?: RuntimeShader(AGSL).also { runtimeShaderObject = it; runtimeShaderTheme = theme }
            val width = rect.width().coerceAtLeast(1f)
            val height = rect.height().coerceAtLeast(1f)
            val accent = accentColor(theme)
            shader.setFloatUniform("uResolution", width, height)
            shader.setFloatUniform("uAccent", Color.red(accent) / 255f, Color.green(accent) / 255f, Color.blue(accent) / 255f)
            runtimePaint.shader = shader
            runtimePaint.alpha = 210
            canvas.drawRoundRect(rect, radius, radius, runtimePaint)
            runtimePaint.shader = null
            runtimePaint.alpha = 255
        }.onFailure {
            runtimePaint.shader = null
            runtimePaint.alpha = 255
        }
    }

    private const val AGSL = """
        uniform float2 uResolution;
        uniform float3 uAccent;
        half4 main(float2 p) {
            float2 uv = p / uResolution;
            float wave = sin(uv.y * 13.0 + sin(uv.x * 7.5) * 2.2);
            float lens = exp(-pow((uv.y - (0.16 + 0.035 * wave)) * 19.0, 2.0));
            float caustic = exp(-pow((uv.y - (0.46 + 0.055 * sin(uv.x * 5.5))) * 54.0, 2.0));
            float edge = 1.0 - smoothstep(0.0, 0.075, min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y)));
            float flow = 0.5 + 0.5 * sin((uv.x * 1.3 + uv.y * 0.8 + wave * 0.04) * 6.283);
            float glow = 0.035 + lens * 0.12 + caustic * 0.31 + edge * 0.08 + flow * 0.035;
            return half4(half3(uAccent * glow), half(0.12 + caustic * 0.25 + edge * 0.08));
        }
    """

    fun bitmap(width: Int, height: Int, density: Float, theme: WidgetTheme): Bitmap {
        val bitmap = Bitmap.createBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawSurface(canvas, RectF(0f, 0f, width.toFloat(), height.toFloat()), 24f * density, density, theme)
        return bitmap
    }

    fun accentColor(theme: WidgetTheme): Int = when (theme) {
        WidgetTheme.LIQUID_GLASS -> 0xFF8DD7FF.toInt()
        WidgetTheme.MIDNIGHT -> 0xFF9BBDEB.toInt()
        WidgetTheme.NEON -> 0xFFC293FF.toInt()
        WidgetTheme.AURORA -> 0xFF7DE5C2.toInt()
        WidgetTheme.ROSE_QUARTZ -> 0xFFFFA6D1.toInt()
        WidgetTheme.ARCTIC -> 0xFFA5E8F5.toInt()
    }

    private fun withAlpha(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)
}

class LiquidBackdropDrawable(private val density: Float, private val theme: WidgetTheme) : Drawable() {
    override fun draw(canvas: Canvas) = LiquidGlassRenderer.drawBackdrop(canvas, bounds.width().toFloat(), bounds.height().toFloat(), density, theme)
    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) = Unit
    @Suppress("DEPRECATION") override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
}
