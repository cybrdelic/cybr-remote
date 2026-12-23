package com.cybrdelic.antigravity.core.design

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.min

/**
 * Shared GPU RenderNode backdrop holder for real-time refractive Liquid Glass overlays.
 * Zero bitmap allocations: records the scrollable screen content once into a hardware
 * [GraphicsLayer] and lets floating glass chrome sample, blur, and refract its exact live slice.
 */
@Stable
class CybrGlassBackdropState(
    val layer: GraphicsLayer,
    var scrollReadTrigger: () -> Unit = {},
) {
    var rootOffset: Offset = Offset.Zero
    var hasRecorded: Boolean = false
}

val LocalCybrGlassBackdrop = compositionLocalOf<CybrGlassBackdropState?> { null }

/**
 * Wraps a screen that contains floating [cybrLiquidGlass] overlays.
 * Put your scrollable content inside [backdropContent] and floating glass bars/orbs inside [overlayContent].
 */
@Composable
fun CybrGlassScene(
    modifier: Modifier = Modifier,
    scrollReadTrigger: () -> Unit = {},
    backdropContent: @Composable BoxScope.() -> Unit,
    overlayContent: @Composable BoxScope.() -> Unit,
) {
    val backdropLayer = rememberGraphicsLayer()
    val state = remember(backdropLayer) { CybrGlassBackdropState(backdropLayer) }
    state.scrollReadTrigger = scrollReadTrigger

    CompositionLocalProvider(LocalCybrGlassBackdrop provides state) {
        Box(modifier = modifier) {
            // 1. Live scrollable backdrop captured into GPU GraphicsLayer once per frame
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .onGloballyPositioned { coords ->
                        state.rootOffset = coords.positionInRoot()
                    }
                    .drawWithContent {
                        if (size.width >= 1f && size.height >= 1f) {
                            backdropLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            state.hasRecorded = true
                            drawLayer(backdropLayer)
                        } else {
                            drawContent()
                        }
                    },
                content = backdropContent,
            )

            // 2. Floating refractive Liquid Glass chrome drawn above backdrop
            overlayContent()
        }
    }
}

/**
 * Physically clean, real-time GPU refractive Liquid Glass modifier (API 33+):
 * - Samples the live scrolling pixels directly behind this pill/composer via [LocalCybrGlassBackdrop]
 * - Chains hardware GPU Gaussian blur + SDF meniscus edge refraction AGSL RuntimeShader
 * - Adds smoked-obsidian / luminous-white optical glaze + directional 1px neutral Fresnel rim
 * - ZERO rainbow chromatic aberration, ZERO oil-slick slop, ZERO scroll-frame recomposition
 */
fun Modifier.cybrLiquidGlass(
    shape: Shape = CybrShapes.Capsule,
    cornerRadius: Dp = CybrRadius.Capsule,
    accentRim: Color? = null,
): Modifier = composed {
    val palette = LocalCybrPalette.current
    val backdrop = LocalCybrGlassBackdrop.current
    val density = LocalDensity.current.density
    val fullGlass = palette.glassMode != "subtle"

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && backdrop != null) {
        val lensLayer = rememberGraphicsLayer()
        val lensShader = remember { runCatching { RuntimeShader(AGSL_LIQUID_LENS) }.getOrNull() }
        val posHolder = remember { OffsetHolder() }
        val effectCache = remember { EffectCache() }

        this
            .clip(shape)
            .onGloballyPositioned { coords ->
                posHolder.rootOffset = coords.positionInRoot()
            }
            .drawWithContent {
                // Subscribe ONLY the draw phase (zero recomposition!) to scroll movement
                backdrop.scrollReadTrigger()

                val w = size.width
                val h = size.height
                if (lensShader != null && backdrop.hasRecorded && w >= 2f && h >= 2f) {
                    val maxR = min(w, h) * 0.5f
                    val rPx = min(cornerRadius.toPx(), maxR)
                    val blurPx = (if (fullGlass) 16f else 9f) * density
                    val refractPx = (if (fullGlass) 7.5f else 3.2f) * density
                    val tint = palette.glassFill
                    val rimTint = accentRim

                    val effectKey = EffectKey(
                        w = w.toInt(),
                        h = h.toInt(),
                        r = rPx.toInt(),
                        blur = blurPx.toInt(),
                        tint = tint,
                        accent = rimTint,
                        light = palette.lightMode,
                        translucent = palette.transparentGlass,
                    )
                    if (effectCache.key != effectKey) {
                        lensShader.setFloatUniform("uSize", w, h)
                        lensShader.setFloatUniform("uRadii", rPx, rPx, rPx, rPx)
                        lensShader.setFloatUniform("uTint", tint.red, tint.green, tint.blue, tint.alpha)
                        val acc = rimTint ?: palette.accent
                        lensShader.setFloatUniform("uAccent", acc.red, acc.green, acc.blue, if (rimTint != null) 0.42f else 0f)
                        lensShader.setFloatUniform("uDensity", density)
                        lensShader.setFloatUniform("uRefractPx", refractPx)
                        lensShader.setFloatUniform("uLightMode", if (palette.lightMode) 1f else 0f)
                        lensShader.setFloatUniform("uTranslucent", if (palette.transparentGlass) 1f else 0f)

                        val blurFx = AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
                        val shaderFx = AndroidRenderEffect.createRuntimeShaderEffect(lensShader, "uContent")
                        val chained = AndroidRenderEffect.createChainEffect(shaderFx, blurFx)
                        lensLayer.clip = true
                        lensLayer.renderEffect = chained.asComposeRenderEffect()
                        effectCache.key = effectKey
                    }

                    val dx = posHolder.rootOffset.x - backdrop.rootOffset.x
                    val dy = posHolder.rootOffset.y - backdrop.rootOffset.y
                    lensLayer.record {
                        translate(left = -dx, top = -dy) {
                            drawLayer(backdrop.layer)
                        }
                    }
                    drawLayer(lensLayer)
                } else {
                    drawRect(color = palette.glassFill)
                }

                // Draw crisp unblurred foreground text & icons on top of the optical lens
                drawContent()
            }
    } else {
        // Clean API 29-32 / non-backdrop fallback with directional top sheen & neutral hairline rim
        val rimTop = accentRim?.copy(alpha = 0.38f) ?: palette.glassRim
        val rimBottom = if (palette.lightMode) Color(0x0E000000) else Color(0x0CFFFFFF)
        this
            .clip(shape)
            .background(palette.glassFill, shape)
            .drawWithCache {
                val rPx = cornerRadius.toPx().coerceAtMost(size.minDimension * 0.5f)
                val sheenBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (palette.lightMode) 0.16f else 0.06f),
                        Color.Transparent,
                        Color.Black.copy(alpha = if (palette.lightMode) 0.03f else 0.08f),
                    ),
                )
                val rimBrush = Brush.linearGradient(
                    colors = listOf(rimTop, rimBottom),
                    start = Offset(0f, 0f),
                    end = Offset(0f, size.height),
                )
                onDrawBehind {
                    drawRoundRect(brush = sheenBrush, cornerRadius = CornerRadius(rPx, rPx))
                    drawRoundRect(
                        brush = rimBrush,
                        cornerRadius = CornerRadius(rPx, rPx),
                        style = Stroke(width = 0.85.dp.toPx().coerceAtLeast(1f)),
                    )
                }
            }
    }
}

private class OffsetHolder {
    var rootOffset: Offset = Offset.Zero
}

private data class EffectKey(
    val w: Int,
    val h: Int,
    val r: Int,
    val blur: Int,
    val tint: Color,
    val accent: Color?,
    val light: Boolean,
    val translucent: Boolean,
)

private class EffectCache {
    var key: EffectKey? = null
}

/** Subtle surface card with canonical 14dp radius and 0.75dp hairline border. */
fun Modifier.cybrSurface(
    background: Color,
    borderColor: Color,
    shape: Shape = CybrShapes.Surface,
): Modifier = this
    .clip(shape)
    .background(background, shape)
    .border(width = 0.75.dp, color = borderColor, shape = shape)

// Physically clean Apple-style SDF refractive Liquid Glass AGSL shader (zero rainbow diffraction / zero slop)
private const val AGSL_LIQUID_LENS = """
uniform shader uContent;
uniform float2 uSize;
uniform float4 uRadii;
uniform float4 uTint;
uniform float4 uAccent;
uniform float  uDensity;
uniform float  uRefractPx;
uniform float  uLightMode;
uniform float  uTranslucent;

float sdRoundBox(float2 p, float2 b, float4 r) {
    float2 rSide = (p.x > 0.0) ? float2(r.y, r.z) : float2(r.x, r.w);
    float rad = (p.y > 0.0) ? rSide.y : rSide.x;
    float2 q = abs(p) - b + rad;
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - rad;
}

half4 main(float2 fragCoord) {
    float2 size = max(uSize, float2(2.0, 2.0));
    float2 halfSize = size * 0.5;
    float2 p = fragCoord - halfSize;
    float maxR = min(halfSize.x, halfSize.y);
    float4 rr = clamp(uRadii, 0.0, maxR);
    float d = sdRoundBox(p, halfSize, rr);

    float aa = smoothstep(0.9, -0.75, d);
    if (aa <= 0.001) return half4(0.0);

    float2 uv = fragCoord / size;
    float rimDepth = max(0.0, -d);
    float bevelW = clamp(11.0 * uDensity, 3.0, maxR * 0.46);
    float t = clamp(rimDepth / max(bevelW, 1.0), 0.0, 1.0);
    float edgeFactor = 1.0 - t;

    float eps = 1.5;
    float dx = sdRoundBox(p + float2(eps, 0.0), halfSize, rr) - sdRoundBox(p - float2(eps, 0.0), halfSize, rr);
    float dy = sdRoundBox(p + float2(0.0, eps), halfSize, rr) - sdRoundBox(p - float2(0.0, eps), halfSize, rr);
    float2 g = float2(dx, dy);
    float2 grad = g / max(length(g), 0.0001);

    // 1. Clean neutral optical edge meniscus refraction (zero RGB chromatic split)
    float2 minCoord = float2(1.5, 1.5);
    float2 maxCoord = max(size - float2(1.5, 1.5), minCoord);
    float bend = pow(edgeFactor, 1.75) * uRefractPx;
    float2 sampleCoord = clamp(fragCoord - grad * bend, minCoord, maxCoord);
    half4 sampled = uContent.eval(sampleCoord);
    float3 transmitted = float3(sampled.rgb) * (uLightMode > 0.5 ? 1.0 : 0.88);

    // 2. Subtle top-lit optical meniscus sheen + crisp 1px directional Fresnel rim
    float topLight = clamp(1.0 - uv.y * 1.15, 0.0, 1.0);
    float sheen = pow(topLight, 2.2) * (uLightMode > 0.5 ? 0.11 : 0.05);
    float strokeMask = smoothstep(1.05 * uDensity, 0.0, rimDepth);
    float rimDir = clamp(1.0 - (uv.x * 0.25 + uv.y * 0.85), 0.18, 1.0);
    float3 baseRim = uLightMode > 0.5
        ? mix(float3(0.84, 0.86, 0.90), float3(1.0, 1.0, 1.0), rimDir)
        : mix(float3(0.28, 0.30, 0.35), float3(0.82, 0.86, 0.92), rimDir * 0.72);
    float3 rimCol = mix(baseRim, uAccent.rgb, clamp(uAccent.a, 0.0, 0.6));
    float rimAmt = strokeMask * (uLightMode > 0.5 ? mix(0.28, 0.76, rimDir) : mix(0.14, 0.36, rimDir));

    if (uTranslucent > 0.5) {
        float contentA = clamp(float(sampled.a), 0.0, 1.0);
        float glassA = clamp(uTint.a, 0.0, 0.88);
        float3 premulRgb = transmitted * (1.0 - glassA) + uTint.rgb * glassA;
        float outA = clamp(glassA + contentA * (1.0 - glassA), 0.0, 0.95);
        premulRgb += float3(1.0) * (sheen * outA);
        premulRgb = premulRgb * (1.0 - rimAmt) + rimCol * rimAmt;
        outA = clamp(outA * (1.0 - rimAmt) + rimAmt, 0.0, 0.98);
        premulRgb = min(clamp(premulRgb, 0.0, 1.0), float3(outA));
        return half4(half3(premulRgb * aa), half(outA * aa));
    }

    float3 col = mix(transmitted, uTint.rgb, clamp(uTint.a, 0.0, 0.90));
    col += float3(1.0) * sheen;
    col = mix(col, rimCol, rimAmt);
    col = clamp(col, 0.0, 1.0);
    return half4(half3(col * aa), half(aa));
}
"""
