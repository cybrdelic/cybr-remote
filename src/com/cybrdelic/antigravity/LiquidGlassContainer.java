package com.cybrdelic.antigravity;

import android.content.Context;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * Reusable Apple iOS 26 Floating Liquid Glass container.
 * Embeds a live refracting LiquidGlassLensView at child index 0 and guarantees
 * exact dimension synchronization during onMeasure (preventing AOSP FrameLayout
 * single-MATCH_PARENT 0x0 collapse on WRAP_CONTENT glass pills).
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
        super(ctx);
        float rPx = Theme.dp(ctx, radiusDp);
        setElevation(Theme.dp(ctx, lightMode ? 3.5f : 5.5f));
        setOutlineProvider(Theme.roundOutline(rPx));
        setClipToOutline(true);

        lens = new LiquidGlassLensView(ctx);
        lens.setSources(gi, backdropSource);
        lens.setOptics(radiusDp, radiusDp, radiusDp, radiusDp,
            blurPx, refractDp, 1.0f, tintColor, accentColor, lightMode);
        super.addView(lens, 0, new LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
    }

    LiquidGlassLensView getLens() {
        return lens;
    }

    void setTranslucentBackdrop(boolean translucent) {
        if (lens != null) lens.setTranslucentBackdrop(translucent);
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        int mw = getMeasuredWidth();
        int mh = getMeasuredHeight();
        if (lens != null && mw > 0 && mh > 0) {
            if (lens.getMeasuredWidth() != mw || lens.getMeasuredHeight() != mh) {
                lens.measure(
                    MeasureSpec.makeMeasureSpec(mw, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(mh, MeasureSpec.EXACTLY));
            }
        }
    }
}
