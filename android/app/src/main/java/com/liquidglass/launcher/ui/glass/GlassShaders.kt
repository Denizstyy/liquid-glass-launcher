package com.liquidglass.launcher.ui.glass

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/**
 * AGSL glass optics. The shader runs as a RenderEffect on a layer that contains the backdrop
 * (already blurred by a chained blur effect), so `content` is the frosted image behind the
 * glass. It adds:
 *  - lens refraction at the bezel (samples inward along the rounded-rect SDF normal),
 *  - chromatic dispersion near the rim,
 *  - a tint, a directional specular rim and a soft inner glow,
 *  - a touch bulge / highlight that follows the finger, with a subtle time ripple.
 */
object GlassShaders {

    const val GLASS_SHADER_SRC: String = """
uniform shader content;
uniform float2 uSize;
uniform float2 uInset;
uniform float uCornerRadius;
uniform float uRefractionStrength;
uniform float2 uTouchPos;
uniform float uTouchStrength;
uniform float uTime;
uniform float uRimIntensity;
layout(color) uniform half4 uTintColor;

float sdRoundRect(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r, r);
    return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 fragCoord) {
    float2 halfSize = uSize * 0.5;
    float2 local = fragCoord - uInset;
    float2 p = local - halfSize;
    float r = min(uCornerRadius, min(halfSize.x, halfSize.y));
    float d = sdRoundRect(p, halfSize, r);
    float inside = -d;

    float2 grad = float2(
        sdRoundRect(p + float2(1.0, 0.0), halfSize, r) - sdRoundRect(p - float2(1.0, 0.0), halfSize, r),
        sdRoundRect(p + float2(0.0, 1.0), halfSize, r) - sdRoundRect(p - float2(0.0, 1.0), halfSize, r)
    );
    float gl = length(grad);
    float2 n = gl > 0.0001 ? grad / gl : float2(0.0, -1.0);

    float bezel = max(min(halfSize.x, halfSize.y) * 0.42, 10.0);
    float t = clamp(1.0 - inside / bezel, 0.0, 1.0);
    float lens = t * t * (3.0 - 2.0 * t);

    float2 toTouch = local - uTouchPos;
    float touchRadius = min(uSize.x, uSize.y) * 0.55 + 36.0;
    float touch = exp(-dot(toTouch, toTouch) / (touchRadius * touchRadius)) * uTouchStrength;
    float ripple = sin(uTime * 7.0 - length(toTouch) * 0.06) * 0.25 * uTouchStrength;

    float2 offset = -n * lens * lens * uRefractionStrength * bezel * 0.6;
    offset -= toTouch * touch * (0.10 + ripple * 0.05) * uRefractionStrength;
    float2 base = fragCoord + offset;

    float dispersion = (lens * 3.0 + touch * 1.5) * uRefractionStrength;
    half4 cR = content.eval(base + n * dispersion);
    half4 cG = content.eval(base);
    half4 cB = content.eval(base - n * dispersion);
    float3 col = float3(float(cR.r), float(cG.g), float(cB.b));

    col = mix(col, float3(uTintColor.rgb), float(uTintColor.a));

    float2 lightDir = normalize(float2(-0.55, -0.85));
    float facing = clamp(dot(n, lightDir), 0.0, 1.0);
    float backFacing = clamp(dot(n, -lightDir), 0.0, 1.0);
    float rimLine = 1.0 - smoothstep(0.0, 2.5, inside);
    float rimGlow = 1.0 - smoothstep(0.0, bezel * 0.6, inside);
    float spec = rimLine * (0.35 + 0.65 * facing) + rimLine * 0.35 * backFacing + rimGlow * 0.22 * facing;
    spec = spec * uRimIntensity + touch * 0.18;
    col = clamp(col + float3(spec, spec, spec), 0.0, 1.0);
    return half4(half3(col), 1.0);
}
"""

    @Volatile
    private var availability: Boolean? = null

    /** Compiles the shader once to find out whether the device's AGSL compiler accepts it. */
    val isAvailable: Boolean
        get() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
            availability?.let { return it }
            val ok = try {
                RuntimeShader(GLASS_SHADER_SRC)
                true
            } catch (t: Throwable) {
                Log.w(TAG, "Glass shader unavailable, falling back to blur", t)
                false
            }
            availability = ok
            return ok
        }

    @RequiresApi(Build.VERSION_CODES.S)
    fun blurEffect(radiusPx: Float): RenderEffect? =
        if (radiusPx < 0.5f) null else RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP)

    private const val TAG = "GlassShaders"
}

/** Per-surface shader instance; uniforms are rewritten each time a new effect is built. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class GlassShaderHolder private constructor(private val shader: RuntimeShader) {

    fun effect(
        surfaceWidth: Float,
        surfaceHeight: Float,
        insetPx: Float,
        cornerRadiusPx: Float,
        refraction: Float,
        touchX: Float,
        touchY: Float,
        touchStrength: Float,
        timeSeconds: Float,
        rimIntensity: Float,
        tintArgb: Int,
        blurRadiusPx: Float,
    ): RenderEffect? = try {
        shader.setFloatUniform("uSize", surfaceWidth, surfaceHeight)
        shader.setFloatUniform("uInset", insetPx, insetPx)
        shader.setFloatUniform("uCornerRadius", cornerRadiusPx)
        shader.setFloatUniform("uRefractionStrength", refraction)
        shader.setFloatUniform("uTouchPos", touchX, touchY)
        shader.setFloatUniform("uTouchStrength", touchStrength)
        shader.setFloatUniform("uTime", timeSeconds)
        shader.setFloatUniform("uRimIntensity", rimIntensity)
        shader.setColorUniform("uTintColor", tintArgb)
        val optics = RenderEffect.createRuntimeShaderEffect(shader, "content")
        val blur = GlassShaders.blurEffect(blurRadiusPx)
        if (blur != null) RenderEffect.createChainEffect(optics, blur) else optics
    } catch (e: RuntimeException) {
        Log.w("GlassShaderHolder", "Failed to build glass effect", e)
        GlassShaders.blurEffect(blurRadiusPx)
    }

    companion object {
        fun createOrNull(): GlassShaderHolder? {
            if (!GlassShaders.isAvailable) return null
            return try {
                GlassShaderHolder(RuntimeShader(GlassShaders.GLASS_SHADER_SRC))
            } catch (t: Throwable) {
                null
            }
        }
    }
}
