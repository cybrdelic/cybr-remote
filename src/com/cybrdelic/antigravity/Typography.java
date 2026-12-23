package com.cybrdelic.antigravity;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Typeface;
import android.os.Build;
import android.widget.TextView;

/**
 * Clean variable-font typography tokens:
 * - Inter (optical size + weight 400 / 500 / 600 / 700)
 * - JetBrains Mono (400 / 500) for code, diffs, terminal, and tabular counters
 */
final class Typography {
    private static volatile boolean initialized = false;
    private static volatile Typeface sDisplay;
    private static volatile Typeface sTitle;
    private static volatile Typeface sMedium;
    private static volatile Typeface sBody;
    private static volatile Typeface sMono;
    private static volatile Typeface sMonoMedium;

    private Typography() {}

    static void ensureInit(Context ctx) {
        if (initialized || ctx == null) return;
        synchronized (Typography.class) {
            if (initialized) return;
            AssetManager am = ctx.getApplicationContext() != null
                ? ctx.getApplicationContext().getAssets() : ctx.getAssets();
            sDisplay    = loadVar(am, "fonts/Inter-Variable.ttf", "'wght' 700, 'opsz' 26", Typeface.DEFAULT_BOLD);
            sTitle      = loadVar(am, "fonts/Inter-Variable.ttf", "'wght' 600, 'opsz' 18", Typeface.create("sans-serif-medium", Typeface.BOLD));
            sMedium     = loadVar(am, "fonts/Inter-Variable.ttf", "'wght' 500, 'opsz' 15", Typeface.create("sans-serif-medium", Typeface.NORMAL));
            sBody       = loadVar(am, "fonts/Inter-Variable.ttf", "'wght' 400, 'opsz' 15", Typeface.DEFAULT);
            sMono       = loadVar(am, "fonts/JetBrainsMono-Variable.ttf", "'wght' 400", Typeface.MONOSPACE);
            sMonoMedium = loadVar(am, "fonts/JetBrainsMono-Variable.ttf", "'wght' 500", Typeface.create(Typeface.MONOSPACE, Typeface.BOLD));
            initialized = true;
        }
    }

    private static Typeface loadVar(AssetManager am, String assetPath, String settings, Typeface fallback) {
        if (am == null) return fallback;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Typeface tf = new Typeface.Builder(am, assetPath)
                    .setFontVariationSettings(settings)
                    .build();
                if (tf != null) return tf;
            }
            return Typeface.createFromAsset(am, assetPath);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    static Typeface display(Context ctx)    { ensureInit(ctx); return sDisplay != null ? sDisplay : Typeface.DEFAULT_BOLD; }
    static Typeface title(Context ctx)      { ensureInit(ctx); return sTitle != null ? sTitle : Typeface.DEFAULT_BOLD; }
    static Typeface medium(Context ctx)     { ensureInit(ctx); return sMedium != null ? sMedium : Typeface.create("sans-serif-medium", Typeface.NORMAL); }
    static Typeface body(Context ctx)       { ensureInit(ctx); return sBody != null ? sBody : Typeface.DEFAULT; }
    static Typeface mono(Context ctx)       { ensureInit(ctx); return sMono != null ? sMono : Typeface.MONOSPACE; }
    static Typeface monoMedium(Context ctx) { ensureInit(ctx); return sMonoMedium != null ? sMonoMedium : Typeface.MONOSPACE; }

    static void styleDisplay(TextView tv) {
        if (tv == null) return;
        tv.setTypeface(display(tv.getContext()));
        tv.setLetterSpacing(-0.024f);
    }

    static void styleTitle(TextView tv) {
        if (tv == null) return;
        tv.setTypeface(title(tv.getContext()));
        tv.setLetterSpacing(-0.015f);
    }

    static void styleMedium(TextView tv) {
        if (tv == null) return;
        tv.setTypeface(medium(tv.getContext()));
        tv.setLetterSpacing(-0.006f);
    }

    static void styleBody(TextView tv) {
        if (tv == null) return;
        tv.setTypeface(body(tv.getContext()));
        tv.setLetterSpacing(-0.003f);
    }

    static void styleMono(TextView tv, boolean mediumWeight) {
        if (tv == null) return;
        tv.setTypeface(mediumWeight ? monoMedium(tv.getContext()) : mono(tv.getContext()));
        tv.setFontFeatureSettings("tnum");
    }
}
