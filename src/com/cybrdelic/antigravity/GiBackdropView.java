package com.cybrdelic.antigravity;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.view.View;

/**
 * Calm, matte studio backdrop.
 * Renders a quiet, distraction-free surface with an ultra-subtle top-down tonal shift
 * (or pure #000 on OLED themes), with zero animated waves, spotlight blobs, or neon glow.
 */
final class GiBackdropView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private LinearGradient cachedGrad;
    private int cachedW = -1;
    private int cachedH = -1;

    private int bgColor = 0xFF0C0D0F;
    private int topTintColor = 0xFF121419;
    private boolean pureBlack = false;
    private boolean translucentMode = false;
    private float intensity = 1.0f;

    GiBackdropView(Context ctx) {
        super(ctx);
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    void applyTheme(Theme theme) {
        if (theme == null) return;
        this.bgColor = theme.BG;
        this.topTintColor = theme.pureBlack ? theme.BG : theme.GI_KEY;
        this.pureBlack = theme.pureBlack;
        this.cachedGrad = null;
        invalidate();
    }

    void setIntensity(float intensity) {
        this.intensity = Math.max(0f, Math.min(1f, intensity));
        this.cachedGrad = null;
        invalidate();
    }

    void setTranslucentMode(boolean translucent, boolean blurAvailable) {
        if (this.translucentMode == translucent) return;
        this.translucentMode = translucent;
        this.cachedGrad = null;
        invalidate();
    }

    void setScrollParallax(float scrollY) {
        // Intentionally quiet — no animated background drift
    }

    void setAgentActive(boolean active) {
        // Intentionally quiet — agent status lives in the canonical header indicator
    }

    void setTouchPoint(float x, float y, boolean down) {
        // Intentionally quiet — no finger-spotlight glow blobs
    }

    void setPaused(boolean paused) {
        // Static backdrop needs no frame loop
    }

    void drawStaticInto(Canvas canvas) {
        if (translucentMode) {
            canvas.drawColor(Color.TRANSPARENT);
        } else {
            canvas.drawColor(bgColor);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (translucentMode) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (pureBlack || intensity <= 0.05f || topTintColor == bgColor) {
            canvas.drawColor(bgColor);
            return;
        }
        if (cachedGrad == null || cachedW != w || cachedH != h) {
            cachedW = w;
            cachedH = h;
            int topCol = Theme.blendRgb(bgColor, topTintColor, 0.22f * intensity);
            cachedGrad = new LinearGradient(
                0f, 0f, 0f, h * 0.45f,
                topCol, bgColor, Shader.TileMode.CLAMP);
            paint.setShader(cachedGrad);
        }
        canvas.drawRect(0f, 0f, w, h, paint);
    }
}
