package com.cybrdelic.antigravity;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.util.StateSet;

/**
 * Antigravity App multi-theme visual tokens:
 * - Black & Dark presets (Obsidian, OLED Pure Black, Black + Neon/Crimson/Emerald/Violet/Gold)
 * - Colored GUI themes (Midnight Blue, Aurora Teal, Emerald Pine, Amethyst Dusk, Crimson Velvet, Espresso, Nordic, Cyber)
 * - Light & Tinted Paper themes (Clean Paper, Warm Sand, Sky Mist, Mint Dew, Lavender, Rose Quartz)
 * - Independent GUI Accent override (Auto, Cobalt, Cyan, Emerald, Violet, Rose, Amber, Coral, Mint, Red, Monochrome)
 */
final class Theme {
    static final String CAT_ALL = "all";
    static final String CAT_BLACK = "black";
    static final String CAT_COLOR = "color";
    static final String CAT_LIGHT = "light";

    static final class ThemeSpec {
        final String id;
        final String name;
        final String subtitle;
        final String category;
        final boolean lightMode;
        final boolean pureBlack;
        final int bg;
        final int sidebarBg;
        final int surface;
        final int surfaceAlt;
        final int surfaceHover;
        final int chipBg;
        final int border;
        final int borderSubtle;
        final int ink;
        final int muted;
        final int faint;
        final String defaultAccentId;

        ThemeSpec(String id, String name, String subtitle, String category,
                  boolean lightMode, boolean pureBlack,
                  int bg, int sidebarBg, int surface, int surfaceAlt, int surfaceHover, int chipBg,
                  int border, int borderSubtle, int ink, int muted, int faint, String defaultAccentId) {
            this.id = id;
            this.name = name;
            this.subtitle = subtitle;
            this.category = category;
            this.lightMode = lightMode;
            this.pureBlack = pureBlack;
            this.bg = bg;
            this.sidebarBg = sidebarBg;
            this.surface = surface;
            this.surfaceAlt = surfaceAlt;
            this.surfaceHover = surfaceHover;
            this.chipBg = chipBg;
            this.border = border;
            this.borderSubtle = borderSubtle;
            this.ink = ink;
            this.muted = muted;
            this.faint = faint;
            this.defaultAccentId = defaultAccentId;
        }
    }

    static final class AccentSpec {
        final String id;
        final String name;
        final int darkFill;
        final int darkText;
        final int darkSubtle;
        final int lightFill;
        final int lightText;
        final int lightSubtle;

        AccentSpec(String id, String name,
                   int darkFill, int darkText, int darkSubtle,
                   int lightFill, int lightText, int lightSubtle) {
            this.id = id;
            this.name = name;
            this.darkFill = darkFill;
            this.darkText = darkText;
            this.darkSubtle = darkSubtle;
            this.lightFill = lightFill;
            this.lightText = lightText;
            this.lightSubtle = lightSubtle;
        }
    }

    static final ThemeSpec[] PRESETS = {
        // ---- Black & Matte Dark ("black with the GUI") ----
        new ThemeSpec("obsidian", "Obsidian", "Matte dark", CAT_BLACK, false, false,
            0xFF0C0D0F, 0xFF101215, 0xFF15171B, 0xFF1B1E24, 0xFF232730, 0xFF21252D,
            0xFF2B303B, 0xFF1E222B, 0xFFF2F3F5, 0xFF9EA6B5, 0xFF727B8C, "cobalt"),

        new ThemeSpec("oled_black", "Pure Black", "True OLED #000", CAT_BLACK, false, true,
            0xFF000000, 0xFF060609, 0xFF0E0F13, 0xFF0A0B0E, 0xFF191A21, 0xFF1A1B22,
            0xFF252630, 0xFF171820, 0xFFF3F4F6, 0xFFA4ABB7, 0xFF838B99, "cobalt"),

        new ThemeSpec("black_cyan", "Black \u00b7 Cyan", "OLED + cyan", CAT_BLACK, false, true,
            0xFF000000, 0xFF030709, 0xFF09141A, 0xFF060F14, 0xFF10242D, 0xFF122730,
            0xFF1A3A49, 0xFF10252F, 0xFFE8FBFC, 0xFF94C0C8, 0xFF6B99A2, "cyan"),

        new ThemeSpec("black_crimson", "Black \u00b7 Crimson", "OLED + crimson", CAT_BLACK, false, true,
            0xFF000000, 0xFF080305, 0xFF14090D, 0xFF0E0609, 0xFF241017, 0xFF271119,
            0xFF3E1B28, 0xFF240F17, 0xFFFFF0F3, 0xFFD098A9, 0xFFA67383, "rose"),

        new ThemeSpec("black_emerald", "Black \u00b7 Emerald", "OLED + emerald", CAT_BLACK, false, true,
            0xFF000000, 0xFF030805, 0xFF09160E, 0xFF06100A, 0xFF10271A, 0xFF122B1D,
            0xFF1B432D, 0xFF10281A, 0xFFECFCF2, 0xFF92C2A6, 0xFF6A9C7F, "emerald"),

        new ThemeSpec("black_violet", "Black \u00b7 Violet", "OLED + violet", CAT_BLACK, false, true,
            0xFF000000, 0xFF06030A, 0xFF120B1E, 0xFF0C0715, 0xFF1E1334, 0xFF211538,
            0xFF36235B, 0xFF1E1332, 0xFFF5EEFF, 0xFFB8A5DD, 0xFF907CB7, "violet"),

        new ThemeSpec("black_amber", "Black \u00b7 Gold", "OLED + warm gold", CAT_BLACK, false, true,
            0xFF000000, 0xFF080602, 0xFF151006, 0xFF0F0B04, 0xFF251B0B, 0xFF281E0C,
            0xFF403116, 0xFF251C0B, 0xFFFFF7EA, 0xFFD0B892, 0xFFA58E69, "amber"),

        // ---- Colored GUI Themes ("colors with the GUI") ----
        new ThemeSpec("midnight", "Midnight Blue", "Deep sapphire UI", CAT_COLOR, false, false,
            0xFF09111F, 0xFF0C1628, 0xFF122038, 0xFF0F1C32, 0xFF1D3256, 0xFF1F355C,
            0xFF2C487A, 0xFF1B2D4E, 0xFFEDF4FF, 0xFF9DBAE2, 0xFF7999C3, "cobalt"),

        new ThemeSpec("aurora", "Aurora Teal", "Oceanic cyan UI", CAT_COLOR, false, false,
            0xFF051418, 0xFF071C22, 0xFF0B272F, 0xFF092229, 0xFF143D49, 0xFF16424F,
            0xFF215A6B, 0xFF123641, 0xFFE7FBF9, 0xFF92C4CA, 0xFF6EA3AA, "cyan"),

        new ThemeSpec("forest", "Emerald Pine", "Deep forest UI", CAT_COLOR, false, false,
            0xFF07140D, 0xFF091C12, 0xFF0F271A, 0xFF0C2116, 0xFF173D2A, 0xFF1A422D,
            0xFF265C40, 0xFF153624, 0xFFE9FAF0, 0xFF95C4AA, 0xFF71A186, "emerald"),

        new ThemeSpec("amethyst", "Amethyst Dusk", "Rich plum UI", CAT_COLOR, false, false,
            0xFF110A1E, 0xFF160D26, 0xFF1F1436, 0xFF1A102F, 0xFF2E1F4F, 0xFF322255,
            0xFF493279, 0xFF2A1C4A, 0xFFF4EDFF, 0xFFC0ABE3, 0xFF9882BF, "violet"),

        new ThemeSpec("crimson", "Crimson Velvet", "Burgundy noir UI", CAT_COLOR, false, false,
            0xFF17090D, 0xFF1F0C12, 0xFF2A121A, 0xFF230F16, 0xFF3E1C28, 0xFF441E2C,
            0xFF602A3E, 0xFF371823, 0xFFFFECF1, 0xFFD9A3B3, 0xFFB27C8C, "rose"),

        new ThemeSpec("espresso", "Espresso Gold", "Warm roast UI", CAT_COLOR, false, false,
            0xFF140F0A, 0xFF1B140E, 0xFF251B12, 0xFF201710, 0xFF382B1E, 0xFF3D2E20,
            0xFF57422D, 0xFF32261A, 0xFFFDF5E8, 0xFFD1BA9E, 0xFFA89176, "amber"),

        new ThemeSpec("nord", "Nordic Slate", "Arctic steel UI", CAT_COLOR, false, false,
            0xFF161B24, 0xFF1B212D, 0xFF222A39, 0xFF1E2635, 0xFF2E394E, 0xFF323E54,
            0xFF445270, 0xFF2B3549, 0xFFECEFF4, 0xFFA9B4CA, 0xFF8895AE, "cobalt"),

        new ThemeSpec("synthwave", "Deep Indigo", "Indigo slate UI", CAT_COLOR, false, false,
            0xFF0C0818, 0xFF100B21, 0xFF181031, 0xFF140E2A, 0xFF261A4D, 0xFF2A1C54,
            0xFF412C7F, 0xFF231746, 0xFFF2EEFF, 0xFFB3AAE7, 0xFF8E81C6, "cyan"),

        // ---- Light & Tinted Paper Themes (distinct surface progression + AA contrast) ----
        new ThemeSpec("light", "Clean Paper", "Studio white UI", CAT_LIGHT, true, false,
            0xFFFCFCFD, 0xFFF6F7FA, 0xFFF1F3F7, 0xFFE9ECF2, 0xFFDBE0EA, 0xFFE3E7F0,
            0xFFD3D8E4, 0xFFE4E7F0, 0xFF101216, 0xFF4B5160, 0xFF636A7A, "cobalt"),

        new ThemeSpec("warm_paper", "Warm Sand", "Cream sepia UI", CAT_LIGHT, true, false,
            0xFFFAF5EB, 0xFFF3ECE0, 0xFFEEE4D2, 0xFFE8DEC9, 0xFFD6C6AA, 0xFFE1D4BC,
            0xFFCDBDA0, 0xFFE1D5BF, 0xFF231C14, 0xFF5A4B38, 0xFF6E5D48, "amber"),

        new ThemeSpec("sky_mist", "Sky Mist", "Ice blue UI", CAT_LIGHT, true, false,
            0xFFF2F7FF, 0xFFEBF2FE, 0xFFE4EDFD, 0xFFDCE7FC, 0xFFC2D7FA, 0xFFD1E1FB,
            0xFFB5CCF3, 0xFFD1E0FA, 0xFF0F1A2E, 0xFF3C5275, 0xFF4D658C, "cobalt"),

        new ThemeSpec("mint_dew", "Mint Dew", "Botanical light UI", CAT_LIGHT, true, false,
            0xFFF1FBF6, 0xFFE7F6EE, 0xFFDFF1E7, 0xFFD5EBDF, 0xFFB8DFC9, 0xFFC8E5D5,
            0xFFAAD5BC, 0xFFC8E4D4, 0xFF0D2419, 0xFF325A46, 0xFF436D57, "emerald"),

        new ThemeSpec("lavender", "Lavender", "Soft lilac UI", CAT_LIGHT, true, false,
            0xFFF7F3FF, 0xFFEFE9FE, 0xFFE7DDF9, 0xFFE0D5F8, 0xFFC8B6F1, 0xFFD5C6F5,
            0xFFBBA5EA, 0xFFD9CCF5, 0xFF1C1230, 0xFF4D3D6C, 0xFF5F4E80, "violet"),

        new ThemeSpec("rose_quartz", "Rose Quartz", "Blush paper UI", CAT_LIGHT, true, false,
            0xFFFFF4F6, 0xFFFDECEF, 0xFFF9E0E6, 0xFFF4D5DD, 0xFFE6B9C5, 0xFFEFCCD5,
            0xFFDDA8B7, 0xFFF0CFD8, 0xFF2A1118, 0xFF663B46, 0xFF794A56, "rose")
    };

    static final AccentSpec[] ACCENTS = {
        new AccentSpec("auto", "Auto", 0, 0, 0, 0, 0, 0),
        new AccentSpec("cobalt", "Cobalt", 0xFF2563EB, 0xFF60A5FA, 0x243B82F6, 0xFF2563EB, 0xFF1D4ED8, 0x1A2563EB),
        new AccentSpec("cyan", "Cyan", 0xFF06B6D4, 0xFF22D3EE, 0x2406B6D4, 0xFF0891B2, 0xFF0E7490, 0x1A0891B2),
        new AccentSpec("emerald", "Emerald", 0xFF10B981, 0xFF34D399, 0x2410B981, 0xFF059669, 0xFF047857, 0x1A059669),
        new AccentSpec("violet", "Violet", 0xFF7C3AED, 0xFFA78BFA, 0x248B5CF6, 0xFF7C3AED, 0xFF6D28D9, 0x1A7C3AED),
        new AccentSpec("rose", "Rose", 0xFFE11D48, 0xFFFB7185, 0x24F43F5E, 0xFFE11D48, 0xFFBE123C, 0x1AE11D48),
        new AccentSpec("amber", "Amber", 0xFFF59E0B, 0xFFFBBF24, 0x24F59E0B, 0xFFD97706, 0xFF92400E, 0x1AD97706),
        new AccentSpec("coral", "Coral", 0xFFF97316, 0xFFFB923C, 0x24F97316, 0xFFEA580C, 0xFFC2410C, 0x1AEA580C),
        new AccentSpec("mint", "Mint", 0xFF14B8A6, 0xFF2DD4BF, 0x2414B8A6, 0xFF0D9488, 0xFF0F766E, 0x1A0D9488),
        new AccentSpec("red", "Crimson", 0xFFDC2626, 0xFFF87171, 0x24EF4444, 0xFFDC2626, 0xFFB91C1C, 0x1ADC2626),
        new AccentSpec("mono", "Mono", 0xFFECECEE, 0xFFE5E7EB, 0x20FFFFFF, 0xFF111113, 0xFF111113, 0x14000000)
    };

    String themeId = "obsidian";
    String accentId = "auto";
    String themeName = "Obsidian";
    boolean lightMode;
    boolean pureBlack;

    int BG;
    int SIDEBAR_BG;
    int SURFACE;
    int SURFACE_ALT;
    int SURFACE_HOVER;
    int CHIP_BG;
    int BORDER;
    int BORDER_SUBTLE;
    int INK;
    int ON_BLUE;
    int MUTED;
    int FAINT;
    int BLUE;
    int BLUE_TEXT;
    int BLUE_SUBTLE;
    int GREEN;
    int GREEN_BG;
    int RED;
    int RED_BG;
    int AMBER;
    int AMBER_BG;
    int STOPPED;
    int STOPPED_BG;
    int STOPPED_BORDER;
    int PURPLE;
    int PURPLE_BG;
    int ORANGE;
    int SCRIM;
    int SEND_BG;
    int SEND_FG;

    // Liquid Glass & Global Illumination tokens
    int GLASS_FILL;
    int GLASS_SHEET;
    int GLASS_BAR;
    int GLASS_RIM_TOP;
    int GLASS_RIM_BOT;
    int GLASS_HIGHLIGHT;
    int GI_KEY;
    int GI_BOUNCE;
    int GI_AMBIENT;

    Theme(boolean lightMode) {
        setTheme(lightMode ? "light" : "obsidian", "auto");
    }

    Theme(String themeId, String accentId) {
        setTheme(themeId, accentId);
    }

    static ThemeSpec findPreset(String id) {
        if (id != null) {
            for (ThemeSpec s : PRESETS) {
                if (s.id.equals(id)) return s;
            }
        }
        return PRESETS[0];
    }

    static AccentSpec findAccent(String id) {
        if (id != null) {
            for (AccentSpec a : ACCENTS) {
                if (a.id.equals(id)) return a;
            }
        }
        return ACCENTS[0];
    }

    void setLightMode(boolean light) {
        setTheme(light ? "light" : "obsidian", accentId);
    }

    void setTheme(String themeId, String accentId) {
        ThemeSpec spec = findPreset(themeId);
        AccentSpec reqAccent = findAccent(accentId);
        this.themeId = spec.id;
        this.accentId = reqAccent.id;
        this.themeName = spec.name;
        this.lightMode = spec.lightMode;
        this.pureBlack = spec.pureBlack;

        BG            = spec.bg;
        SIDEBAR_BG    = spec.sidebarBg;
        SURFACE       = spec.surface;
        SURFACE_ALT   = spec.surfaceAlt;
        SURFACE_HOVER = spec.surfaceHover;
        CHIP_BG       = spec.chipBg;
        BORDER        = spec.border;
        BORDER_SUBTLE = spec.borderSubtle;
        INK           = spec.ink;
        MUTED         = spec.muted;
        FAINT         = spec.faint;

        String resolvedAccId = "auto".equals(reqAccent.id) ? spec.defaultAccentId : reqAccent.id;
        AccentSpec acc = findAccent(resolvedAccId);
        if ("auto".equals(acc.id)) acc = findAccent("cobalt");

        if ("mono".equals(acc.id)) {
            BLUE        = lightMode ? 0xFF18181B : 0xFFECECEE;
            BLUE_TEXT   = lightMode ? 0xFF18181B : 0xFFF4F4F5;
            BLUE_SUBTLE = lightMode ? 0x16000000 : 0x22FFFFFF;
        } else {
            BLUE        = lightMode ? acc.lightFill : acc.darkFill;
            BLUE_TEXT   = lightMode ? acc.lightText : acc.darkText;
            BLUE_SUBTLE = lightMode ? acc.lightSubtle : acc.darkSubtle;
        }
        ON_BLUE = contrastOn(BLUE);

        // When explicit accent or colored/pure-black preset is used, send button embraces GUI accent!
        if ("mono".equals(acc.id) || ("obsidian".equals(spec.id) && "auto".equals(reqAccent.id))) {
            SEND_BG = INK;
            SEND_FG = BG;
        } else {
            SEND_BG = BLUE;
            SEND_FG = ON_BLUE;
        }

        if (lightMode) {
            GREEN          = 0xFF116932;
            GREEN_BG       = 0x1C15803D;
            RED            = 0xFFB91C1C;
            RED_BG         = 0x1ADC2626;
            AMBER          = 0xFF92400E;
            AMBER_BG       = 0x1CD97706;
            STOPPED        = 0xFF9A3412;
            STOPPED_BG     = 0x1CD97706;
            STOPPED_BORDER = 0x66B45309;
            PURPLE         = 0xFF6D28D9;
            PURPLE_BG      = 0x1A7C3AED;
            ORANGE         = 0xFFC2410C;
            SCRIM          = 0x48000000;
        } else {
            GREEN          = 0xFF4ADE80;
            GREEN_BG       = 0x1F4ADE80;
            RED            = 0xFFF87171;
            RED_BG         = 0x1FF87171;
            AMBER          = 0xFFEAB308;
            AMBER_BG       = 0x1FEAB308;
            STOPPED        = 0xFFF59E0B;
            STOPPED_BG     = 0x1AF59E0B;
            STOPPED_BORDER = 0x55F59E0B;
            PURPLE         = 0xFFA855F7;
            PURPLE_BG      = 0x1FA855F7;
            ORANGE         = 0xFFFB923C;
            SCRIM          = pureBlack ? 0xB8000000 : 0x99000000;
        }

        boolean isMono = "mono".equals(acc.id);
        int keyBase = isMono ? (lightMode ? 0xFF94A3B8 : 0xFF5B82C4) : BLUE;
        if (lightMode) {
            GLASS_FILL      = withAlpha(blendColor(SURFACE_ALT, 0xFFFFFFFF, 0.25f), 214);
            GLASS_SHEET     = withAlpha(blendColor(BG, 0xFFFFFFFF, 0.55f), 238);
            GLASS_BAR       = withAlpha(BG, 168);
            GLASS_RIM_TOP   = blendRgb(0xF5FFFFFF, keyBase, isMono ? 0.10f : 0.20f);
            GLASS_RIM_BOT   = withAlpha(BORDER, 210);
            GLASS_HIGHLIGHT = 0x72FFFFFF;
            GI_KEY          = blendColor(BG, keyBase, 0.20f);
            GI_BOUNCE       = blendColor(BG, isMono ? 0xFF64748B : BLUE_TEXT, 0.14f);
            GI_AMBIENT      = blendColor(BG, SURFACE, 0.36f);
        } else {
            GLASS_FILL      = withAlpha(blendColor(BG, SURFACE, pureBlack ? 0.52f : 0.42f), pureBlack ? 196 : 182);
            GLASS_SHEET     = withAlpha(blendColor(BG, SURFACE, pureBlack ? 0.58f : 0.50f), pureBlack ? 228 : 216);
            GLASS_BAR       = withAlpha(BG, pureBlack ? 178 : 162);
            GLASS_RIM_TOP   = blendRgb(0x38FFFFFF, keyBase, isMono ? 0.12f : 0.22f);
            GLASS_RIM_BOT   = withAlpha(0xFFFFFFFF, pureBlack ? 34 : 24);
            GLASS_HIGHLIGHT = 0x18FFFFFF;
            // Restrained neutral-tinted illumination — never inject gratuitous purple glow onto non-violet themes
            boolean explicitNeutral = ("obsidian".equals(spec.id) || "oled_black".equals(spec.id)) && "auto".equals(reqAccent.id);
            GI_KEY          = isMono || explicitNeutral ? blendColor(SURFACE_HOVER, keyBase, 0.32f) : blendColor(SURFACE_HOVER, BLUE, 0.52f);
            GI_BOUNCE       = isMono || explicitNeutral ? blendColor(SURFACE, SURFACE_HOVER, 0.60f) : blendColor(SURFACE_HOVER, BLUE, 0.26f);
            GI_AMBIENT      = isMono || explicitNeutral ? blendColor(BG, SURFACE_HOVER, 0.38f) : blendColor(BG, BLUE, 0.16f);
        }
    }

    static int blendColor(int c1, int c2, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        int a = Math.round(Color.alpha(c1) + (Color.alpha(c2) - Color.alpha(c1)) * t);
        int r = Math.round(Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t);
        int g = Math.round(Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t);
        int b = Math.round(Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t);
        return Color.argb(a, r, g, b);
    }

    static int blendRgb(int c1, int c2, float ratio) {
        float t = Math.max(0f, Math.min(1f, ratio));
        int a = Color.alpha(c1);
        int r = Math.round(Color.red(c1) + (Color.red(c2) - Color.red(c1)) * t);
        int g = Math.round(Color.green(c1) + (Color.green(c2) - Color.green(c1)) * t);
        int b = Math.round(Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * t);
        return Color.argb(a, r, g, b);
    }

    static int accentSwatchColor(AccentSpec acc, boolean lightMode) {
        if ("auto".equals(acc.id)) return lightMode ? 0xFF64748B : 0xFF94A3B8;
        return lightMode ? acc.lightFill : acc.darkFill;
    }

    private static double srgbToLinear(int channel) {
        double c = channel / 255.0;
        return c <= 0.03928 ? (c / 12.92) : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    static int contrastOn(int bgColor) {
        double rl = srgbToLinear(Color.red(bgColor));
        double gl = srgbToLinear(Color.green(bgColor));
        double bl = srgbToLinear(Color.blue(bgColor));
        double relLum = 0.2126 * rl + 0.7152 * gl + 0.0722 * bl;
        return relLum > 0.179 ? 0xFF0A0B0D : 0xFFFFFFFF;
    }

    static android.view.ViewOutlineProvider roundOutline(final float radiusPx) {
        return new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(android.view.View view, android.graphics.Outline outline) {
                int w = view.getWidth();
                int h = view.getHeight();
                if (w > 0 && h > 0) {
                    float r = Math.min(radiusPx, Math.min(w, h) * 0.5f);
                    outline.setRoundRect(0, 0, w, h, r);
                }
            }
        };
    }

    // Unified 4-tier corner-radius scale (dp) across the entire app for strict visual cohesion
    static final float R_CAPSULE = 99f; // Floating Liquid Glass nav/header/dock pills & primary CTAs
    static final float R_SHEET   = 24f; // Bottom sheets & floating Composer island
    static final float R_SURFACE = 14f; // All content cards, bubbles, code/output blocks, alerts, tables
    static final float R_MICRO   = 6f;  // Subtle inline hover highlights & inline code spans

    int translucentSurface() {
        if (lightMode) return withAlpha(SURFACE, 224);
        return withAlpha(blendColor(SURFACE, SURFACE_ALT, 0.45f), 216);
    }

    int translucentSurfaceAlt() {
        if (lightMode) return withAlpha(SURFACE_ALT, 218);
        int deepWell = pureBlack ? 0xFF0A0B0E : blendColor(BG, 0xFF050608, 0.55f);
        return withAlpha(deepWell, 214);
    }

    int hairlineStroke() {
        return withAlpha(INK, lightMode ? 22 : 24);
    }

    static int withAlpha(int color, int alpha) {
        return Color.argb(Math.max(0, Math.min(255, alpha)),
            Color.red(color), Color.green(color), Color.blue(color));
    }

    static int dp(Context ctx, float d) {
        return Math.round(d * ctx.getResources().getDisplayMetrics().density);
    }

    static GradientDrawable rect(int fill, int stroke, int strokeWidthPx, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        if (strokeWidthPx > 0 && stroke != Color.TRANSPARENT) {
            gd.setStroke(strokeWidthPx, stroke);
        }
        gd.setCornerRadius(radiusPx);
        return gd;
    }

    static GradientDrawable circle(int fill, int stroke, int strokeWidthPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(fill);
        if (strokeWidthPx > 0 && stroke != Color.TRANSPARENT) {
            gd.setStroke(strokeWidthPx, stroke);
        }
        return gd;
    }

    static StateListDrawable hoverBg(int normalColor, int pressedColor, float radiusPx) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, rect(pressedColor, Color.TRANSPARENT, 0, radiusPx));
        sld.addState(StateSet.WILD_CARD, rect(normalColor, Color.TRANSPARENT, 0, radiusPx));
        return sld;
    }

    static StateListDrawable hoverBorderedBg(int normalColor, int pressedColor, int strokeColor, int strokePx, float radiusPx) {
        StateListDrawable sld = new StateListDrawable();
        sld.addState(new int[]{android.R.attr.state_pressed}, rect(pressedColor, strokeColor, strokePx, radiusPx));
        sld.addState(StateSet.WILD_CARD, rect(normalColor, strokeColor, strokePx, radiusPx));
        return sld;
    }

    /** Borderless luminous inner lens for segmented controls inside a floating Liquid Glass capsule. */
    static GradientDrawable innerGlassLens(boolean lightMode, float radiusPx) {
        int top = lightMode ? 0xE6FFFFFF : 0x28FFFFFF;
        int bot = lightMode ? 0xC8FFFFFF : 0x15FFFFFF;
        GradientDrawable gd = new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bot});
        gd.setCornerRadius(radiusPx);
        return gd;
    }

    /** Top-rounded translucent header surface (e.g. frosted code-block headers). */
    static GradientDrawable topRoundedRect(int fill, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setColor(fill);
        gd.setCornerRadii(new float[]{radiusPx, radiusPx, radiusPx, radiusPx, 0f, 0f, 0f, 0f});
        return gd;
    }

    /**
     * Zero-bloat status dot drawable with an optional calm breathing halo ring.
     * Core dot stays crisp at 100% opacity while the soft concentric halo gently breathes.
     */
    static final class HaloDotDrawable extends Drawable {
        private final Paint corePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint haloPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int color;
        private boolean withHalo;
        private float pulsePhase = 0.35f;

        HaloDotDrawable(int color, boolean withHalo) {
            this.color = color;
            this.withHalo = withHalo;
            corePaint.setStyle(Paint.Style.FILL);
            haloPaint.setStyle(Paint.Style.FILL);
            corePaint.setColor(color);
        }

        void setDotColor(int color, boolean withHalo) {
            if (this.color == color && this.withHalo == withHalo) return;
            this.color = color;
            this.withHalo = withHalo;
            corePaint.setColor(color);
            invalidateSelf();
        }

        boolean isHaloActive() {
            return withHalo;
        }

        void setPulse(float phase) {
            if (!withHalo) return;
            float clamped = Math.max(0f, Math.min(1f, phase));
            if (Math.abs(clamped - pulsePhase) < 0.01f) return;
            pulsePhase = clamped;
            invalidateSelf();
        }

        @Override
        public void draw(Canvas canvas) {
            Rect b = getBounds();
            if (b.isEmpty()) return;
            float cx = b.exactCenterX();
            float cy = b.exactCenterY();
            float maxR = Math.min(b.width(), b.height()) * 0.5f;
            if (withHalo) {
                float haloR = maxR * (0.72f + 0.28f * pulsePhase);
                int haloAlpha = Math.round(78f - 48f * pulsePhase);
                haloPaint.setColor(withAlpha(color, haloAlpha));
                canvas.drawCircle(cx, cy, haloR, haloPaint);
                canvas.drawCircle(cx, cy, maxR * 0.48f, corePaint);
            } else {
                canvas.drawCircle(cx, cy, maxR * 0.52f, corePaint);
            }
        }

        @Override public void setAlpha(int alpha) { corePaint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { corePaint.setColorFilter(cf); haloPaint.setColorFilter(cf); invalidateSelf(); }
        @Override @SuppressWarnings("deprecation") public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
