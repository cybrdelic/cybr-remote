package com.cybrdelic.antigravity;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * Clean architectural glass surface Drawable.
 * Renders a restrained translucent fill with subtle vertical tone and a crisp 1px
 * directional rim (zero Web-2.0 multi-pass sheen, cartoon meniscus arcs, or bounce glow).
 */
final class GlassSurfaceDrawable extends Drawable {
    private final int fillColor;
    private final int rimTopColor;
    private final int rimBotColor;
    private final float strokeWidthPx;
    private final float[] cornerRadii;
    private final boolean lightMode;

    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rimPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clipPath = new Path();
    private final Path rimPath = new Path();
    private final RectF boundsF = new RectF();
    private final RectF rimBoundsF = new RectF();

    private boolean pressed = false;
    private int lastW = -1;
    private int lastH = -1;
    private int currentAlpha = 255;

    private GlassSurfaceDrawable(Context ctx,
                                 Theme th,
                                 int fillColor,
                                 int rimTopColor,
                                 int rimBotColor,
                                 float strokeDp,
                                 float[] radiiPx) {
        float density = ctx.getResources().getDisplayMetrics().density;
        this.lightMode = th.lightMode;
        this.fillColor = fillColor;
        this.rimTopColor = rimTopColor;
        this.rimBotColor = rimBotColor;
        this.strokeWidthPx = Math.max(1f, strokeDp * density);
        this.cornerRadii = radiiPx;

        this.fillPaint.setStyle(Paint.Style.FILL);
        this.rimPaint.setStyle(Paint.Style.STROKE);
        this.rimPaint.setStrokeWidth(this.strokeWidthPx);
    }

    static GlassSurfaceDrawable pill(Context ctx, Theme th, float radiusDp, boolean accentHalo) {
        float r = Theme.dp(ctx, radiusDp);
        int fill = th.translucentSurface();
        int topRim = accentHalo ? Theme.withAlpha(th.BLUE, 140) : th.GLASS_RIM_TOP;
        int botRim = accentHalo ? Theme.withAlpha(th.BLUE, 72) : th.GLASS_RIM_BOT;
        return new GlassSurfaceDrawable(ctx, th, fill, topRim, botRim, 0.85f,
            new float[]{r, r, r, r, r, r, r, r});
    }

    static GlassSurfaceDrawable capsule(Context ctx, Theme th, boolean accentHalo) {
        return pill(ctx, th, Theme.R_CAPSULE, accentHalo);
    }

    static GlassSurfaceDrawable floatingComposer(Context ctx, Theme th, float radiusDp, boolean accentHalo) {
        float r = Theme.dp(ctx, radiusDp);
        int fill = Theme.withAlpha(th.GLASS_SHEET, th.lightMode ? 228 : 212);
        int topRim = accentHalo ? Theme.withAlpha(th.BLUE, 140) : th.GLASS_RIM_TOP;
        return new GlassSurfaceDrawable(ctx, th, fill, topRim, th.GLASS_RIM_BOT, 0.85f,
            new float[]{r, r, r, r, r, r, r, r});
    }

    static GlassSurfaceDrawable card(Context ctx, Theme th, float radiusDp, int accentBorderOrZero) {
        float r = Theme.dp(ctx, radiusDp);
        int fill = th.translucentSurface();
        int topRim = accentBorderOrZero != 0 ? Theme.withAlpha(accentBorderOrZero, 115) : th.GLASS_RIM_TOP;
        int botRim = accentBorderOrZero != 0 ? Theme.withAlpha(accentBorderOrZero, 64) : th.GLASS_RIM_BOT;
        return new GlassSurfaceDrawable(ctx, th, fill, topRim, botRim, 0.85f,
            new float[]{r, r, r, r, r, r, r, r});
    }

    static GlassSurfaceDrawable sheet(Context ctx, Theme th, float radiusDp) {
        float r = Theme.dp(ctx, radiusDp);
        return new GlassSurfaceDrawable(ctx, th, th.GLASS_SHEET, th.GLASS_RIM_TOP, th.GLASS_RIM_BOT, 0.85f,
            new float[]{r, r, r, r, r, r, r, r});
    }

    static GlassSurfaceDrawable drawer(Context ctx, Theme th, float rightRadiusDp) {
        float r = Theme.dp(ctx, rightRadiusDp);
        return new GlassSurfaceDrawable(ctx, th, th.GLASS_SHEET, th.GLASS_RIM_TOP, th.GLASS_RIM_BOT, 0.85f,
            new float[]{0f, 0f, r, r, r, r, 0f, 0f});
    }

    static Drawable floatingBar(Context ctx, final Theme th, final boolean topFade) {
        return new Drawable() {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private int prevH = -1;

            @Override
            public void draw(Canvas canvas) {
                Rect b = getBounds();
                if (b.width() <= 0 || b.height() <= 0) return;
                if (prevH != b.height()) {
                    prevH = b.height();
                    int cSolid = Theme.withAlpha(th.BG, topFade ? 242 : 210);
                    int cMid = Theme.withAlpha(th.BG, topFade ? 170 : 120);
                    int cEdge = Theme.withAlpha(th.BG, 0);
                    if (topFade) {
                        p.setShader(new LinearGradient(
                            0f, b.top, 0f, b.bottom,
                            new int[]{cSolid, cMid, cEdge},
                            new float[]{0f, 0.58f, 1f}, Shader.TileMode.CLAMP));
                    } else {
                        p.setShader(new LinearGradient(
                            0f, b.top, 0f, b.bottom,
                            new int[]{cEdge, cMid, cSolid},
                            new float[]{0f, 0.42f, 1f}, Shader.TileMode.CLAMP));
                    }
                }
                canvas.drawRect(b, p);
            }

            @Override public void setAlpha(int alpha) { p.setAlpha(alpha); }
            @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); }
            @SuppressWarnings("deprecation")
            @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
        };
    }

    @Override
    public boolean isStateful() {
        return true;
    }

    @Override
    protected boolean onStateChange(int[] state) {
        boolean isPressed = false;
        if (state != null) {
            for (int s : state) {
                if (s == android.R.attr.state_pressed) {
                    isPressed = true;
                    break;
                }
            }
        }
        if (isPressed != pressed) {
            pressed = isPressed;
            lastW = -1;
            invalidateSelf();
            return true;
        }
        return false;
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        lastW = -1;
        lastH = -1;
    }

    private void rebuildPaths(int w, int h) {
        lastW = w;
        lastH = h;
        boundsF.set(0f, 0f, w, h);
        clipPath.reset();
        clipPath.addRoundRect(boundsF, cornerRadii, Path.Direction.CW);

        float halfStroke = strokeWidthPx * 0.5f;
        rimBoundsF.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke);
        rimPath.reset();
        rimPath.addRoundRect(rimBoundsF, cornerRadii, Path.Direction.CW);

        int baseA = Math.min(255, Color.alpha(fillColor) + (pressed ? 18 : 0));
        int topCol = Theme.withAlpha(
            lightMode ? Theme.blendRgb(fillColor, 0xFFFFFFFF, 0.14f) : Theme.blendRgb(fillColor, 0xFFFFFFFF, 0.03f),
            baseA);
        int botCol = Theme.withAlpha(fillColor, baseA);
        fillPaint.setShader(new LinearGradient(0f, 0f, 0f, h, topCol, botCol, Shader.TileMode.CLAMP));

        rimPaint.setShader(new LinearGradient(0f, 0f, 0f, h, rimTopColor, rimBotColor, Shader.TileMode.CLAMP));
    }

    @Override
    public void draw(Canvas canvas) {
        Rect b = getBounds();
        int w = b.width();
        int h = b.height();
        if (w <= 0 || h <= 0) return;

        if (w != lastW || h != lastH) {
            rebuildPaths(w, h);
        }

        int save = canvas.save();
        canvas.translate(b.left, b.top);
        fillPaint.setAlpha(currentAlpha);
        canvas.drawPath(clipPath, fillPaint);
        rimPaint.setAlpha(currentAlpha);
        canvas.drawPath(rimPath, rimPaint);
        canvas.restoreToCount(save);
    }

    @Override public void setAlpha(int alpha) {
        if (currentAlpha == alpha) return;
        currentAlpha = alpha;
        invalidateSelf();
    }

    @Override public void setColorFilter(ColorFilter cf) {
        fillPaint.setColorFilter(cf);
        rimPaint.setColorFilter(cf);
        invalidateSelf();
    }

    @SuppressWarnings("deprecation")
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
