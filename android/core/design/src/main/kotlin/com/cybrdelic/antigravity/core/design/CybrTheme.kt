package com.cybrdelic.antigravity.core.design

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/** Strict 4-tier corner radius grammar enforced across the entire CybrRemote UI. */
object CybrRadius {
    val Capsule = 99.dp
    val Sheet = 24.dp
    val Surface = 14.dp
    val Micro = 6.dp
}

object CybrShapes {
    val Capsule = RoundedCornerShape(CybrRadius.Capsule)
    val SheetTop = RoundedCornerShape(topStart = CybrRadius.Sheet, topEnd = CybrRadius.Sheet)
    val Sheet = RoundedCornerShape(CybrRadius.Sheet)
    val Surface = RoundedCornerShape(CybrRadius.Surface)
    val Micro = RoundedCornerShape(CybrRadius.Micro)
}

@Immutable
data class ThemePresetSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val category: String,
    val lightMode: Boolean,
    val pureBlack: Boolean,
    val bg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val border: Color,
    val ink: Color,
    val muted: Color,
    val faint: Color,
    val defaultAccent: Color,
)

@Immutable
data class AccentSpec(
    val id: String,
    val name: String,
    val darkColor: Color?,
    val lightColor: Color?,
)

@Immutable
data class CybrPalette(
    val themeId: String,
    val themeName: String,
    val accentId: String,
    val lightMode: Boolean,
    val pureBlack: Boolean,
    val glassMode: String,
    val transparentGlass: Boolean,
    val bg: Color,
    val canvasBg: Color,
    val surface: Color,
    val surfaceAlt: Color,
    val surfaceHover: Color,
    val sheetBg: Color,
    val border: Color,
    val borderSubtle: Color,
    val hairline: Color,
    val ink: Color,
    val muted: Color,
    val faint: Color,
    val accent: Color,
    val accentText: Color,
    val accentSubtle: Color,
    val onAccent: Color,
    val green: Color,
    val greenBg: Color,
    val amber: Color,
    val amberBg: Color,
    val red: Color,
    val redBg: Color,
    val stopped: Color,
    val stoppedBg: Color,
    val glassFill: Color,
    val glassRim: Color,
)

object CybrThemeCatalog {
    const val CAT_ALL = "all"
    const val CAT_BLACK = "black"
    const val CAT_COLOR = "color"
    const val CAT_LIGHT = "light"

    val presets: List<ThemePresetSpec> = listOf(
        ThemePresetSpec("obsidian", "Obsidian", "Refined dark studio", CAT_BLACK, false, false, Color(0xFF0C0E12), Color(0xFF14171F), Color(0xFF1B1F2A), Color(0xFF272C3A), Color(0xFFF3F4F6), Color(0xFF9CA3AF), Color(0xFF6B7280), Color(0xFF3B82F6)),
        ThemePresetSpec("oled_black", "OLED Pure", "True #000 black", CAT_BLACK, false, true, Color(0xFF000000), Color(0xFF0E1015), Color(0xFF161922), Color(0xFF232734), Color(0xFFF4F4F5), Color(0xFFA1A1AA), Color(0xFF71717A), Color(0xFF3B82F6)),
        ThemePresetSpec("black_cyan", "Pitch Cyan", "OLED + electric cyan", CAT_BLACK, false, true, Color(0xFF000000), Color(0xFF0C1216), Color(0xFF131D24), Color(0xFF1E2F3A), Color(0xFFF0FDFA), Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF06B6D4)),
        ThemePresetSpec("black_crimson", "Pitch Crimson", "OLED + deep crimson", CAT_BLACK, false, true, Color(0xFF000000), Color(0xFF140D10), Color(0xFF1E1318), Color(0xFF332028), Color(0xFFFFF1F2), Color(0xFFA8A29E), Color(0xFF78716C), Color(0xFFE11D48)),
        ThemePresetSpec("black_emerald", "Pitch Emerald", "OLED + emerald", CAT_BLACK, false, true, Color(0xFF000000), Color(0xFF0B1410), Color(0xFF12201A), Color(0xFF1E332A), Color(0xFFECFDF5), Color(0xFF9CA3AF), Color(0xFF6B7280), Color(0xFF10B981)),
        ThemePresetSpec("black_violet", "Pitch Violet", "OLED + violet", CAT_BLACK, false, true, Color(0xFF000000), Color(0xFF110E18), Color(0xFF1A1525), Color(0xFF2C243D), Color(0xFFF5F3FF), Color(0xFFA1A1AA), Color(0xFF71717A), Color(0xFF8B5CF6)),
        ThemePresetSpec("black_gold", "Pitch Gold", "OLED + warm gold", CAT_BLACK, false, true, Color(0xFF000000), Color(0xFF14110B), Color(0xFF1F1A11), Color(0xFF332B1C), Color(0xFFFFFBEB), Color(0xFFA8A29E), Color(0xFF78716C), Color(0xFFF59E0B)),
        ThemePresetSpec("midnight", "Midnight", "Deep slate blue", CAT_COLOR, false, false, Color(0xFF0B1120), Color(0xFF131C31), Color(0xFF1B2742), Color(0xFF283655), Color(0xFFF1F5F9), Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF60A5FA)),
        ThemePresetSpec("aurora", "Aurora", "Nordic teal", CAT_COLOR, false, false, Color(0xFF081418), Color(0xFF102026), Color(0xFF162C34), Color(0xFF223E48), Color(0xFFECFEFF), Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF2DD4BF)),
        ThemePresetSpec("forest", "Forest", "Deep pine dark", CAT_COLOR, false, false, Color(0xFF09130E), Color(0xFF112018), Color(0xFF182C22), Color(0xFF253F32), Color(0xFFECFDF5), Color(0xFF9CA3AF), Color(0xFF6B7280), Color(0xFF34D399)),
        ThemePresetSpec("amethyst", "Amethyst", "Plum dusk", CAT_COLOR, false, false, Color(0xFF110D1B), Color(0xFF1B152A), Color(0xFF241C38), Color(0xFF342A4F), Color(0xFFF5F3FF), Color(0xFFA7A2B8), Color(0xFF756F8A), Color(0xFFA78BFA)),
        ThemePresetSpec("crimson", "Velvet", "Warm burgundy dark", CAT_COLOR, false, false, Color(0xFF160B0F), Color(0xFF221218), Color(0xFF2E1921), Color(0xFF422430), Color(0xFFFFF1F2), Color(0xFFB59FA5), Color(0xFF826C73), Color(0xFFFB7185)),
        ThemePresetSpec("espresso", "Espresso", "Roasted cocoa", CAT_COLOR, false, false, Color(0xFF130F0C), Color(0xFF1E1814), Color(0xFF29211B), Color(0xFF3D3229), Color(0xFFFAF5F0), Color(0xFFB0A398), Color(0xFF7D7167), Color(0xFFF59E0B)),
        ThemePresetSpec("nordic", "Nordic", "Arctic slate", CAT_COLOR, false, false, Color(0xFF1A1E26), Color(0xFF232833), Color(0xFF2B313F), Color(0xFF3B4354), Color(0xFFECEFF4), Color(0xFFA5B1C2), Color(0xFF7B889E), Color(0xFF88C0D0)),
        ThemePresetSpec("cyber", "Cyber", "Indigo night", CAT_COLOR, false, false, Color(0xFF0A0D1A), Color(0xFF12172B), Color(0xFF1A213C), Color(0xFF2A3459), Color(0xFFEEF2FF), Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF38BDF8)),
        ThemePresetSpec("light", "Clean Paper", "Crisp studio light", CAT_LIGHT, true, false, Color(0xFFF8F9FB), Color(0xFFFFFFFF), Color(0xFFF1F3F7), Color(0xFFE2E6EE), Color(0xFF111827), Color(0xFF4B5563), Color(0xFF6B7280), Color(0xFF2563EB)),
        ThemePresetSpec("warm_paper", "Warm Sand", "Editorial warm white", CAT_LIGHT, true, false, Color(0xFFFAF7F2), Color(0xFFFFFDF9), Color(0xFFF3EEE6), Color(0xFFE5DDD0), Color(0xFF1C1917), Color(0xFF57534E), Color(0xFF78716C), Color(0xFFD97706)),
        ThemePresetSpec("sky_mist", "Sky Mist", "Cool daylight", CAT_LIGHT, true, false, Color(0xFFF3F8FD), Color(0xFFFFFFFF), Color(0xFFE8F1FA), Color(0xFFD4E3F2), Color(0xFF0F172A), Color(0xFF475569), Color(0xFF64748B), Color(0xFF0284C7)),
        ThemePresetSpec("mint_dew", "Mint Dew", "Soft sage paper", CAT_LIGHT, true, false, Color(0xFFF2FAF6), Color(0xFFFFFFFF), Color(0xFFE6F4EC), Color(0xFFD0E7DA), Color(0xFF064E3B), Color(0xFF3F6258), Color(0xFF648278), Color(0xFF059669)),
        ThemePresetSpec("lavender", "Lavender", "Soft lilac paper", CAT_LIGHT, true, false, Color(0xFFF6F4FC), Color(0xFFFFFFFF), Color(0xFFECE8F8), Color(0xFFDDD6F0), Color(0xFF1E1B4B), Color(0xFF524D75), Color(0xFF777299), Color(0xFF7C3AED)),
        ThemePresetSpec("rose_quartz", "Rose Quartz", "Blush light", CAT_LIGHT, true, false, Color(0xFFFCF4F6), Color(0xFFFFFFFF), Color(0xFFF7E9ED), Color(0xFFEBD4DB), Color(0xFF3B1522), Color(0xFF6E4B57), Color(0xFF946E7A), Color(0xFFE11D48)),
    )

    val accents: List<AccentSpec> = listOf(
        AccentSpec("auto", "Auto", null, null),
        AccentSpec("cobalt", "Cobalt", Color(0xFF3B82F6), Color(0xFF2563EB)),
        AccentSpec("cyan", "Cyan", Color(0xFF06B6D4), Color(0xFF0891B2)),
        AccentSpec("emerald", "Emerald", Color(0xFF10B981), Color(0xFF059669)),
        AccentSpec("violet", "Violet", Color(0xFF8B5CF6), Color(0xFF7C3AED)),
        AccentSpec("rose", "Rose", Color(0xFFF43F5E), Color(0xFFE11D48)),
        AccentSpec("amber", "Amber", Color(0xFFF59E0B), Color(0xFFD97706)),
        AccentSpec("coral", "Coral", Color(0xFFF97316), Color(0xFFEA580C)),
        AccentSpec("mint", "Mint", Color(0xFF2DD4BF), Color(0xFF0D9488)),
        AccentSpec("red", "Red", Color(0xFFEF4444), Color(0xFFDC2626)),
        AccentSpec("mono", "Mono", Color(0xFFE4E4E7), Color(0xFF18181B)),
    )

    fun findPreset(id: String): ThemePresetSpec = presets.firstOrNull { it.id == id } ?: presets.first()
    fun findAccent(id: String): AccentSpec = accents.firstOrNull { it.id == id } ?: accents.first()

    fun buildPalette(
        themeId: String = "obsidian",
        accentId: String = "auto",
        glassMode: String = "full",
        transparentGlass: Boolean = false,
    ): CybrPalette {
        val spec = findPreset(themeId)
        val accSpec = findAccent(accentId)
        val accent = when {
            accSpec.id == "auto" -> spec.defaultAccent
            spec.lightMode -> accSpec.lightColor ?: spec.defaultAccent
            else -> accSpec.darkColor ?: spec.defaultAccent
        }
        val onAccent = if (accent.luminance() > 0.52f) Color(0xFF0B0D11) else Color(0xFFFFFFFF)
        val accentText = if (spec.lightMode) accent else lerpColor(accent, Color.White, 0.20f)
        val green = if (spec.lightMode) Color(0xFF15803D) else Color(0xFF34D399)
        val amber = if (spec.lightMode) Color(0xFFB45309) else Color(0xFFFBBF24)
        val red = if (spec.lightMode) Color(0xFFDC2626) else Color(0xFFF87171)
        val stopped = if (spec.lightMode) Color(0xFF6B7280) else Color(0xFF9CA3AF)

        val surface = if (transparentGlass) spec.surface.copy(alpha = if (spec.lightMode) 0.72f else 0.58f) else spec.surface
        val surfaceAlt = if (transparentGlass) spec.surfaceAlt.copy(alpha = if (spec.lightMode) 0.78f else 0.66f) else spec.surfaceAlt
        val sheetBg = if (transparentGlass) spec.surface.copy(alpha = if (spec.lightMode) 0.94f else 0.92f) else spec.surface
        val glassFill = when {
            transparentGlass && spec.lightMode -> Color(0xB8FFFFFF)
            transparentGlass -> Color(0x940D1017)
            spec.lightMode -> spec.surface.copy(alpha = 0.88f)
            else -> spec.surface.copy(alpha = 0.84f)
        }
        val glassRim = if (spec.lightMode) Color(0x28000000) else Color(0x26FFFFFF)

        return CybrPalette(
            themeId = spec.id,
            themeName = spec.name,
            accentId = accSpec.id,
            lightMode = spec.lightMode,
            pureBlack = spec.pureBlack,
            glassMode = glassMode,
            transparentGlass = transparentGlass,
            bg = spec.bg,
            canvasBg = if (transparentGlass) Color.Transparent else spec.bg,
            surface = surface,
            surfaceAlt = surfaceAlt,
            surfaceHover = if (spec.lightMode) Color(0x12000000) else Color(0x16FFFFFF),
            sheetBg = sheetBg,
            border = spec.border,
            borderSubtle = if (spec.lightMode) Color(0x14000000) else Color(0x18FFFFFF),
            hairline = if (spec.lightMode) Color(0x14000000) else Color(0x18FFFFFF),
            ink = spec.ink,
            muted = spec.muted,
            faint = spec.faint,
            accent = accent,
            accentText = accentText,
            accentSubtle = accent.copy(alpha = if (spec.lightMode) 0.12f else 0.18f),
            onAccent = onAccent,
            green = green,
            greenBg = green.copy(alpha = if (spec.lightMode) 0.12f else 0.16f),
            amber = amber,
            amberBg = amber.copy(alpha = if (spec.lightMode) 0.12f else 0.16f),
            red = red,
            redBg = red.copy(alpha = if (spec.lightMode) 0.12f else 0.16f),
            stopped = stopped,
            stoppedBg = stopped.copy(alpha = if (spec.lightMode) 0.12f else 0.16f),
            glassFill = glassFill,
            glassRim = glassRim,
        )
    }

    private fun lerpColor(a: Color, b: Color, t: Float): Color = Color(
        red = a.red + (b.red - a.red) * t,
        green = a.green + (b.green - a.green) * t,
        blue = a.blue + (b.blue - a.blue) * t,
        alpha = a.alpha + (b.alpha - a.alpha) * t,
    )
}

val LocalCybrPalette = staticCompositionLocalOf { CybrThemeCatalog.buildPalette() }

@Composable
fun CybrTheme(
    palette: CybrPalette = CybrThemeCatalog.buildPalette(),
    content: @Composable () -> Unit,
) {
    val m3Scheme = if (palette.lightMode) {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            error = palette.red,
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.bg,
            onBackground = palette.ink,
            surface = palette.surface,
            onSurface = palette.ink,
            error = palette.red,
        )
    }

    CompositionLocalProvider(LocalCybrPalette provides palette) {
        MaterialTheme(colorScheme = m3Scheme, content = content)
    }
}
