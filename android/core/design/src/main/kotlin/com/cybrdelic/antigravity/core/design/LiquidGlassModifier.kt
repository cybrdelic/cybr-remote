package com.cybrdelic.antigravity.core.design

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Quiet, architectural Liquid Glass surface modifier (v5.0 de-slopped grammar):
 * - Neutral top-lit optical meniscus sheen + crisp 1px directional specular rim
 * - Optional Android 13+ AGSL RuntimeShader rim lighting
 * - ZERO rainbow RGB diffraction, ZERO chromatic color split, ZERO neon glow spam.
 */
fun Modifier.cybrLiquidGlass(
    shape: Shape = CybrShapes.Capsule,
    cornerRadius: Dp = CybrRadius.Capsule,
    accentRim: Color? = null,
): Modifier = composed {
    val palette = LocalCybrPalette.current
    val fullGlass = palette.glassMode != "subtle"
    val rimTop = accentRim?.copy(alpha = 0.35f) ?: palette.glassRim
    val rimBottom = if (palette.lightMode) Color(0x0E000000) else Color(0x0CFFFFFF)
    val shader = remember(fullGlass) {
        if (fullGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(QUIET_GLASS_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    this
        .clip(shape)
        .background(palette.glassFill, shape)
        .drawWithCache {
            val rPx = cornerRadius.toPx().coerceAtMost(size.minDimension * 0.5f)
            val sheenBrush = if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                shader.setFloatUniform("uSize", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                shader.setFloatUniform("uLight", if (palette.lightMode) 1f else 0f)
                ShaderBrush(shader)
            } else {
                Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (palette.lightMode) 0.16f else 0.06f),
                        Color.Transparent,
                        Color.Black.copy(alpha = if (palette.lightMode) 0.03f else 0.08f),
                    ),
                )
            }
            val rimBrush = Brush.linearGradient(
                colors = listOf(rimTop, rimBottom),
                start = Offset(0f, 0f),
                end = Offset(0f, size.height),
            )
            onDrawBehind {
                drawRoundRect(
                    brush = sheenBrush,
                    cornerRadius = CornerRadius(rPx, rPx),
                )
                drawRoundRect(
                    brush = rimBrush,
                    cornerRadius = CornerRadius(rPx, rPx),
                    style = Stroke(width = 0.85.dp.toPx().coerceAtLeast(1f)),
                )
            }
        }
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

// Pure neutral studio optical sheen shader — zero rainbow iridescence, zero chromatic aberration
private const val QUIET_GLASS_AGSL = """
uniform float2 uSize;
uniform float uLight;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uSize, float2(1.0));
    float topHighlight = smoothstep(0.45, 0.0, uv.y) * (uLight > 0.5 ? 0.14 : 0.065);
    float bottomShade = smoothstep(0.65, 1.0, uv.y) * (uLight > 0.5 ? 0.03 : 0.075);
    float edgeDist = min(min(uv.x, 1.0 - uv.x), min(uv.y, 1.0 - uv.y));
    float meniscus = smoothstep(0.10, 0.0, edgeDist) * (uLight > 0.5 ? 0.05 : 0.035);
    float alpha = clamp(topHighlight + meniscus - bottomShade, -0.08, 0.18);
    if (alpha >= 0.0) {
        return half4(1.0, 1.0, 1.0, half(alpha));
    } else {
        return half4(0.0, 0.0, 0.0, half(-alpha));
    }
}
"""
