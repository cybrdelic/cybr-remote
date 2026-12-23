package com.cybrdelic.antigravity;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Floating Liquid Glass capsule host with clean outline clipping and zero HWUI shadow mud
 * behind translucent crystal surfaces.
 */
final class LiquidGlassContainer extends FrameLayout {
    private final LiquidGlassLensView lens;

    LiquidGlassContainer(Context ctx,
                         GiBackdropView gi,
                         android.view.View backdropSource,
                         float radiusDp,
                         float blurPx,
                         float refractDp,
                         int tintColor,
                         int accentColor,
                         boolean lightMode) {
        this(ctx, gi, backdropSource, radiusDp, blurPx, refractDp, 4.2f, tintColor, accentColor, lightMode);
    }

    LiquidGlassContainer(Context ctx,
                         GiBackdropView gi,
                         android.view.View backdropSource,
                         float radiusDp,
                         float blurPx,
                         float refractDp,
                         float dispersionDp,
                         int tintColor,
                         int accentColor,
                         boolean lightMode) {
        super(ctx);
        float radiusPx = Theme.dp(ctx, radiusDp);
        setOutlineProvider(Theme.roundOutline(radiusPx));
        setClipToOutline(true);
        setElevation(0f);

        lens = new LiquidGlassLensView(ctx);
        lens.setSources(gi, backdropSource);
        lens.setOptics(radiusDp, radiusDp, radiusDp, radiusDp,
            blurPx, refractDp, dispersionDp, tintColor, accentColor, lightMode);
        super.addView(lens, 0, new LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    LiquidGlassLensView getLens() {
        return lens;
    }

    void setTranslucentBackdrop(boolean translucent) {
        if (lens != null) lens.setTranslucentBackdrop(translucent);
    }
}
