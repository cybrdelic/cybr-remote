package com.cybrdelic.antigravity;

import android.content.Context;
import android.widget.FrameLayout;

/**
 * Floating Liquid Glass capsule host with clean outline clipping and zero HWUI shadow mud
 * behind translucent crystal surfaces. Uses 0x0 initial LayoutParams on the lens child and
 * sizes it strictly to the measured content bounds so WRAP_CONTENT glass pills never expand.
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
        super.addView(lens, 0, new LayoutParams(0, 0));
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

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (lens != null) {
            lens.layout(0, 0, right - left, bottom - top);
        }
    }
}
