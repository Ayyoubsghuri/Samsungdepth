package com.depthclock.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import kotlin.math.max
import kotlin.math.min

/**
 * iOS 26-style "Liquid Glass" numerals, drawn with a GPU shader (Android 13+).
 *
 * Each numeral is treated as a thick, clear glass slab with rounded edges: a signed distance
 * field of the numerals gives every pixel its distance to the edge and the edge direction, which
 * the shader uses to bend (refract) the photo near the rims, add specular highlights on the
 * lit edges, shade the far edges for thickness and lightly frost the middle.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class LiquidGlass {

    private val shader = RuntimeShader(AGSL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = this@LiquidGlass.shader }

    private var sdf: Bitmap? = null
    private val sdfMatrix = Matrix()
    private var range = 1f
    private var bevel = 1f
    private var pathKey: Any? = null

    /** Rebuilds the distance field when the numerals' outline changes (once a minute, or while editing). */
    fun prepare(path: Path, bounds: RectF, key: Any) {
        if (key == pathKey) return
        pathKey = key
        val q = 1f / 2f                    // field resolution relative to the screen
        val pad = 8
        val w = (bounds.width() * q).toInt() + pad * 2
        val h = (bounds.height() * q).toInt() + pad * 2
        if (w <= 2 || h <= 2) return

        // Rasterise the outline at low resolution.
        val mask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8)
        val c = Canvas(mask)
        c.translate(pad.toFloat(), pad.toFloat())
        c.scale(q, q)
        c.translate(-bounds.left, -bounds.top)
        c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG))
        val bytes = ByteArray(w * h)
        mask.copyPixelsToBuffer(java.nio.ByteBuffer.wrap(bytes))
        mask.recycle()

        val inf = 1e9f
        val dIn = FloatArray(w * h)
        val dOut = FloatArray(w * h)
        for (i in bytes.indices) {
            val inside = (bytes[i].toInt() and 0xFF) >= 128
            dIn[i] = if (inside) inf else 0f
            dOut[i] = if (inside) 0f else inf
        }
        chamfer(dIn, w, h)
        chamfer(dOut, w, h)

        var maxIn = 1f
        for (v in dIn) if (v < inf && v > maxIn) maxIn = v
        // In screen pixels.
        val maxInside = maxIn / q
        range = maxInside + 6f / q
        bevel = maxInside

        val sd = FloatArray(w * h)
        for (i in sd.indices) sd[i] = (if (dIn[i] > 0f) dIn[i] - 0.5f else -(dOut[i] - 0.5f)) / q
        // Smooth the field so edge normals curve cleanly (no stair-step ribbing).
        repeat(2) { boxBlur(sd, w, h, 2) }

        // Half-float storage: 8-bit levels would show as ripples in the highlights.
        val buf = java.nio.ByteBuffer.allocateDirect(w * h * 8).order(java.nio.ByteOrder.nativeOrder())
        val sb = buf.asShortBuffer()
        val one = android.util.Half.toHalf(1f)
        for (i in sd.indices) {
            val v = android.util.Half.toHalf((0.5f + sd[i] / (2f * range)).coerceIn(0f, 1f))
            sb.put(v); sb.put(v); sb.put(v); sb.put(one)
        }
        buf.rewind()
        sdf?.recycle()
        sdf = Bitmap.createBitmap(w, h, Bitmap.Config.RGBA_F16).apply { copyPixelsFromBuffer(buf) }

        // Maps field pixels back to screen space.
        sdfMatrix.reset()
        sdfMatrix.setTranslate(-pad.toFloat(), -pad.toFloat())
        sdfMatrix.postScale(1f / q, 1f / q)
        sdfMatrix.postTranslate(bounds.left, bounds.top)
    }

    /**
     * Fills [path] with liquid glass. [photo] is the sharp wallpaper drawn at [photoRect];
     * [blur] is a screen-sized blurred backdrop drawn at [blurRect].
     */
    fun draw(
        canvas: Canvas, path: Path,
        photo: Bitmap, photoRect: RectF,
        blur: Bitmap, blurRect: RectF,
        tint: Int, tintAmount: Float, light: Boolean,
    ) {
        val field = sdf ?: return
        shader.setInputShader("sdf", BitmapShader(field, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(sdfMatrix)
        })
        shader.setInputShader("photo", BitmapShader(photo, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setRectToRect(RectF(0f, 0f, photo.width.toFloat(), photo.height.toFloat()), photoRect, Matrix.ScaleToFit.FILL)
            })
        })
        shader.setInputShader("blur", BitmapShader(blur, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setRectToRect(RectF(0f, 0f, blur.width.toFloat(), blur.height.toFloat()), blurRect, Matrix.ScaleToFit.FILL)
            })
        })
        shader.setFloatUniform("range", range)
        shader.setFloatUniform("bevel", max(bevel, 2f))
        shader.setFloatUniform("eps", 3f)
        shader.setFloatUniform("refraction", min(bevel * 1.7f, 90f))
        shader.setFloatUniform(
            "tint", Color.red(tint) / 255f, Color.green(tint) / 255f, Color.blue(tint) / 255f, tintAmount,
        )
        shader.setFloatUniform("lightBg", if (light) 1f else 0f)
        canvas.drawPath(path, paint)
    }

    private fun boxBlur(f: FloatArray, w: Int, h: Int, r: Int) {
        val tmp = FloatArray(f.size)
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (k in -r..r) { val xx = x + k; if (xx in 0 until w) { s += f[y * w + xx]; n++ } }
            tmp[y * w + x] = s / n
        }
        for (y in 0 until h) for (x in 0 until w) {
            var s = 0f; var n = 0
            for (k in -r..r) { val yy = y + k; if (yy in 0 until h) { s += tmp[yy * w + x]; n++ } }
            f[y * w + x] = s / n
        }
    }

    private fun chamfer(f: FloatArray, w: Int, h: Int) {
        val a = 1f
        val b = 1.4142f
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            var v = f[i]
            if (v == 0f) continue
            if (x > 0) v = min(v, f[i - 1] + a)
            if (y > 0) {
                v = min(v, f[i - w] + a)
                if (x > 0) v = min(v, f[i - w - 1] + b)
                if (x < w - 1) v = min(v, f[i - w + 1] + b)
            }
            f[i] = v
        }
        for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
            val i = y * w + x
            var v = f[i]
            if (v == 0f) continue
            if (x < w - 1) v = min(v, f[i + 1] + a)
            if (y < h - 1) {
                v = min(v, f[i + w] + a)
                if (x < w - 1) v = min(v, f[i + w + 1] + b)
                if (x > 0) v = min(v, f[i + w - 1] + b)
            }
            f[i] = v
        }
    }

    private companion object {
        const val AGSL = """
uniform shader sdf;
uniform shader photo;
uniform shader blur;
uniform float range;
uniform float bevel;
uniform float eps;
uniform float refraction;
uniform float4 tint;
uniform float lightBg;

float dist(float2 p) { return (float(sdf.eval(p).r) - 0.5) * 2.0 * range; }

half4 main(float2 p) {
    float sd = dist(p);
    float gx = dist(p + float2(eps, 0.0)) - dist(p - float2(eps, 0.0));
    float gy = dist(p + float2(0.0, eps)) - dist(p - float2(0.0, eps));
    float gl = max(length(float2(gx, gy)), 0.0001);
    float2 n = -float2(gx, gy) / gl;                     // points out of the glass

    float t = clamp(sd / bevel, 0.0, 1.0);               // 0 at the rim, 1 in the middle
    float edge = 1.0 - t;
    float curve = edge * edge;                           // rounded-slab profile

    // Refraction near the rim, with a slight colour split like real glass.
    float2 off = n * refraction * curve;
    float3 bg = float3(
        float(photo.eval(p + off).r),
        float(photo.eval(p + off * 1.06).g),
        float(photo.eval(p + off * 1.12).b));
    float3 frost = float3(blur.eval(p + off).rgb);
    float3 col = mix(bg, frost, 0.35);

    col = mix(col, tint.rgb, tint.a);
    col = mix(col * 0.94 + 0.05, col, lightBg);

    float shade = pow(edge, 1.6) * mix(0.22, 0.18, lightBg);
    col = col * (1.0 - shade);

    float2 L = normalize(float2(-0.55, -0.85));
    float k = mix(1.0, 0.4, lightBg);
    float spec = pow(max(dot(n, L), 0.0), 2.0) * pow(edge, 5.0) * 1.1 * k;
    float bounce = pow(max(dot(n, -L), 0.0), 2.0) * pow(edge, 7.0) * 0.45 * k;
    float rimLine = (1.0 - smoothstep(0.0, 2.5, sd)) * 0.35 * k;
    col = col + (spec + bounce + rimLine);

    return half4(half3(clamp(col, 0.0, 1.0)), 1.0);
}
"""
    }
}
