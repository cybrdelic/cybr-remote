package com.cybrdelic.antigravity;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.ScrollView;

/**
 * Live hardware-accelerated backdrop blur surface placed behind floating Liquid Glass bars.
 * Captures the underlying backdrop into a cached downscaled RenderNode (API 31+) only when scroll
 * or content geometry changes, avoiding redundant draw commands and running GPU blur at ~1/9th pixels.
 */
final class LiveBlurBackdropView extends View {
    private static final float BLUR_DOWNSCALE = 0.35f;
    private static final String AGSL_FEATHER =
        "uniform shader uContent;\n" +
        "uniform float2 uResolution;\n" +
        "uniform float  uFadeBottom;\n" +
        "\n" +
        "half4 main(float2 fragCoord) {\n" +
        "    half4 c = uContent.eval(fragCoord);\n" +
        "    float h = max(uResolution.y, 1.0);\n" +
        "    float mask;\n" +
        "    if (uFadeBottom > 0.5) {\n" +
        "        mask = smoothstep(h, h * 0.54, fragCoord.y);\n" +
        "    } else {\n" +
        "        mask = smoothstep(0.0, h * 0.18, fragCoord.y);\n" +
        "    }\n" +
        "    half m = half(clamp(mask, 0.0, 1.0));\n" +
        "    return half4(c.rgb * m, c.a * m);\n" +
        "}\n";

    static int sCaptureDepth = 0;

    private GiBackdropView giSource;
    private View scrollSource;
    private boolean fadeBottomEdge = true;
    private float blurRadiusPx = 28f;
    private float appliedBlurPx = -1f;
    private boolean drawing = false;
    private boolean nodeDirty = true;

    private final int[] selfLoc = new int[2];
    private final int[] srcLoc = new int[2];
    private final int[] vpLoc = new int[2];
    private final int[] stateBuf = new int[4];
    private RuntimeShader featherShader;
    private RenderNode backdropNode;
    private int lastShaderW = -1;
    private int lastShaderH = -1;
    private int cachedNodeW = -1;
    private int cachedNodeH = -1;
    private int lastDrawnScrollY = Integer.MIN_VALUE;
    private int lastDrawnWinY = Integer.MIN_VALUE;
    private int lastDrawnContentH = Integer.MIN_VALUE;
    private int lastDrawnSelfY = Integer.MIN_VALUE;
    private long lastRecordAtMs = 0L;
    private boolean preDrawAttached = false;
    private boolean deferredScheduled = false;

    private final Runnable deferredRefresh = new Runnable() {
        @Override
        public void run() {
            deferredScheduled = false;
            if (!drawing && sCaptureDepth == 0 && isAttachedToWindow() && getVisibility() == VISIBLE) {
                invalidate();
            }
        }
    };

    static boolean hasBackdropMoved(View hostView, View scrollSource, int[] selfLoc, int[] srcLoc,
                                    int lastScrollY, int lastWinY, int lastContentH, int lastSelfY) {
        if (!hostView.isShown() || scrollSource == null || !scrollSource.isShown()) return false;
        if (scrollSource.getWidth() <= 0 || scrollSource.getHeight() <= 0) return false;
        View target = (scrollSource instanceof ScrollView && ((ViewGroup) scrollSource).getChildCount() > 0)
            ? ((ViewGroup) scrollSource).getChildAt(0)
            : scrollSource;
        hostView.getLocationInWindow(selfLoc);
        target.getLocationInWindow(srcLoc);
        int sy = scrollSource.getScrollY();
        int wy = srcLoc[1];
        int ch = target.getHeight();
        int sfy = selfLoc[1];
        return Math.abs(sy - lastScrollY) >= 4
            || Math.abs(wy - lastWinY) >= 4
            || ch != lastContentH
            || Math.abs(sfy - lastSelfY) >= 4;
    }

    static boolean drawBackdropSlice(Canvas canvas, View hostView, int viewW, int viewH,
                                     int[] selfLoc, View backdropSource, int[] vpLoc, int[] srcLoc,
                                     int[] drawnStateOut) {
        if (backdropSource == null || !backdropSource.isShown()
                || backdropSource.getWidth() <= 0 || backdropSource.getHeight() <= 0) {
            return false;
        }
        View content = (backdropSource instanceof ScrollView && ((ViewGroup) backdropSource).getChildCount() > 0)
            ? ((ViewGroup) backdropSource).getChildAt(0)
            : backdropSource;
        backdropSource.getLocationInWindow(vpLoc);
        content.getLocationInWindow(srcLoc);
        drawnStateOut[0] = backdropSource.getScrollY();
        drawnStateOut[1] = srcLoc[1];
        drawnStateOut[2] = content.getHeight();
        drawnStateOut[3] = selfLoc[1];

        int vpL = vpLoc[0] - selfLoc[0];
        int vpT = vpLoc[1] - selfLoc[1];
        int vpR = vpL + backdropSource.getWidth();
        int vpB = vpT + backdropSource.getHeight();
        int clipL = Math.max(0, vpL);
        int clipT = Math.max(0, vpT);
        int clipR = Math.min(viewW, vpR);
        int clipB = Math.min(viewH, vpB);
        if (clipR <= clipL || clipB <= clipT) return true;

        int originX = srcLoc[0] - selfLoc[0];
        int originY = srcLoc[1] - selfLoc[1];
        int save = canvas.save();
        canvas.clipRect(clipL, clipT, clipR, clipB);
        canvas.translate(originX, originY);

        if (backdropSource instanceof ScrollView && content instanceof ViewGroup) {
            ViewGroup vg = (ViewGroup) content;
            int localTop = (clipT - originY) - 64;
            int localBot = (clipB - originY) + 64;
            for (int i = 0; i < vg.getChildCount(); i++) {
                View child = vg.getChildAt(i);
                if (child.getVisibility() != VISIBLE || child.getAlpha() <= 0.02f) continue;
                float cTop = child.getTop() + child.getTranslationY();
                float cBot = child.getBottom() + child.getTranslationY();
                if (cBot < localTop || cTop > localBot) continue;
                int cs = canvas.save();
                canvas.translate(child.getLeft() + child.getTranslationX(), child.getTop() + child.getTranslationY());
                child.draw(canvas);
                canvas.restoreToCount(cs);
            }
        } else {
            content.draw(canvas);
        }
        canvas.restoreToCount(save);
        return true;
    }

    private final ViewTreeObserver.OnPreDrawListener preDrawListener = new ViewTreeObserver.OnPreDrawListener() {
        @Override
        public boolean onPreDraw() {
            if (drawing || sCaptureDepth > 0 || Build.VERSION.SDK_INT < 31 || backdropNode == null) return true;
            if (hasBackdropMoved(LiveBlurBackdropView.this, scrollSource, selfLoc, srcLoc,
                    lastDrawnScrollY, lastDrawnWinY, lastDrawnContentH, lastDrawnSelfY)) {
                long nowMs = android.os.SystemClock.uptimeMillis();
                long elapsed = nowMs - lastRecordAtMs;
                if (elapsed >= 28L) {
                    invalidate();
                } else if (!deferredScheduled) {
                    deferredScheduled = true;
                    postDelayed(deferredRefresh, Math.max(4L, 28L - elapsed));
                }
            }
            return true;
        }
    };

    LiveBlurBackdropView(Context ctx) {
        super(ctx);
        setWillNotDraw(false);
        if (Build.VERSION.SDK_INT >= 31) {
            backdropNode = new RenderNode("cybr-live-blur");
        }
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                featherShader = new RuntimeShader(AGSL_FEATHER);
            } catch (Throwable ignored) {
                featherShader = null;
            }
        }
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    void setSources(GiBackdropView gi, View scrollContent, boolean fadeBottomEdge) {
        this.giSource = gi;
        this.scrollSource = scrollContent;
        this.fadeBottomEdge = fadeBottomEdge;
        this.appliedBlurPx = -1f;
        this.lastShaderW = -1;
        this.nodeDirty = true;
        updateRenderEffect(getWidth(), getHeight());
        invalidate();
    }

    void setBlurRadiusPx(float px) {
        float clamped = Math.max(0f, Math.min(48f, px));
        if (Math.abs(clamped - blurRadiusPx) >= 0.4f) {
            blurRadiusPx = clamped;
            appliedBlurPx = -1f;
            nodeDirty = true;
            updateRenderEffect(getWidth(), getHeight());
            invalidate();
        }
    }

    void requestRefresh() {
        if (!drawing && sCaptureDepth == 0 && getVisibility() == VISIBLE && isAttachedToWindow()) {
            nodeDirty = true;
            lastRecordAtMs = 0L;
            invalidate();
        }
    }

    void notifyScrollMoved() {
        if (drawing || sCaptureDepth > 0 || Build.VERSION.SDK_INT < 31 || getVisibility() != VISIBLE || !isAttachedToWindow()) return;
        long nowMs = android.os.SystemClock.uptimeMillis();
        long elapsed = nowMs - lastRecordAtMs;
        if (elapsed >= 28L) {
            invalidate();
        } else if (!deferredScheduled) {
            deferredScheduled = true;
            postDelayed(deferredRefresh, Math.max(4L, 28L - elapsed));
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!preDrawAttached && Build.VERSION.SDK_INT >= 31 && backdropNode != null) {
            getViewTreeObserver().addOnPreDrawListener(preDrawListener);
            preDrawAttached = true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(deferredRefresh);
        deferredScheduled = false;
        if (preDrawAttached) {
            getViewTreeObserver().removeOnPreDrawListener(preDrawListener);
            preDrawAttached = false;
        }
        if (Build.VERSION.SDK_INT >= 31 && backdropNode != null) {
            backdropNode.discardDisplayList();
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        setMeasuredDimension(
            resolveSizeAndState(0, widthMeasureSpec, 0),
            resolveSizeAndState(0, heightMeasureSpec, 0)
        );
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        nodeDirty = true;
        updateRenderEffect(w, h);
    }

    private void updateRenderEffect(int w, int h) {
        if (Build.VERSION.SDK_INT < 31 || backdropNode == null || w <= 0 || h <= 0) return;
        int sw = Math.max(2, Math.round(w * BLUR_DOWNSCALE));
        int sh = Math.max(2, Math.round(h * BLUR_DOWNSCALE));
        float q = Math.round(blurRadiusPx * 2f) / 2f;
        boolean sizeChanged = (sw != lastShaderW || sh != lastShaderH);
        if (!sizeChanged && Math.abs(q - appliedBlurPx) < 0.4f) return;

        appliedBlurPx = q;
        lastShaderW = sw;
        lastShaderH = sh;

        if (q <= 0.5f) {
            backdropNode.setRenderEffect(null);
            return;
        }

        ColorMatrix cm = new ColorMatrix();
        cm.setSaturation(1.38f);
        RenderEffect satFx = RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(cm));
        float scaledRadius = Math.max(1f, q * BLUR_DOWNSCALE);
        RenderEffect blurFx = RenderEffect.createBlurEffect(scaledRadius, scaledRadius, Shader.TileMode.CLAMP);
        RenderEffect chain = RenderEffect.createChainEffect(blurFx, satFx);

        if (Build.VERSION.SDK_INT >= 33 && featherShader != null && sw > 0 && sh > 0) {
            try {
                featherShader.setFloatUniform("uResolution", (float) sw, (float) sh);
                featherShader.setFloatUniform("uFadeBottom", fadeBottomEdge ? 1f : 0f);
                RenderEffect featherFx = RenderEffect.createRuntimeShaderEffect(featherShader, "uContent");
                backdropNode.setRenderEffect(RenderEffect.createChainEffect(featherFx, chain));
                return;
            } catch (Throwable ignored) {
                featherShader = null;
            }
        }
        backdropNode.setRenderEffect(chain);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (drawing || sCaptureDepth > 0) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (Build.VERSION.SDK_INT >= 31 && backdropNode != null && canvas.isHardwareAccelerated()) {
            int sw = Math.max(2, Math.round(w * BLUR_DOWNSCALE));
            int sh = Math.max(2, Math.round(h * BLUR_DOWNSCALE));
            long nowMs = android.os.SystemClock.uptimeMillis();
            boolean moved = hasBackdropMoved(this, scrollSource, selfLoc, srcLoc,
                lastDrawnScrollY, lastDrawnWinY, lastDrawnContentH, lastDrawnSelfY);
            boolean throttleOk = nodeDirty || cachedNodeW != sw || cachedNodeH != sh
                || !backdropNode.hasDisplayList() || (nowMs - lastRecordAtMs) >= 28L;
            if ((nodeDirty || moved || cachedNodeW != sw || cachedNodeH != sh || !backdropNode.hasDisplayList()) && throttleOk) {
                drawing = true;
                sCaptureDepth++;
                try {
                    updateRenderEffect(w, h);
                    backdropNode.setPosition(0, 0, sw, sh);
                    backdropNode.setClipToBounds(true);
                    RecordingCanvas rc = backdropNode.beginRecording(sw, sh);
                    try {
                        if (giSource != null) giSource.drawStaticInto(rc);
                        rc.scale(sw / (float) w, sh / (float) h);
                        if (scrollSource != null) {
                            getLocationInWindow(selfLoc);
                            if (drawBackdropSlice(rc, this, w, h, selfLoc, scrollSource, vpLoc, srcLoc, stateBuf)) {
                                lastDrawnScrollY = stateBuf[0];
                                lastDrawnWinY = stateBuf[1];
                                lastDrawnContentH = stateBuf[2];
                                lastDrawnSelfY = stateBuf[3];
                            }
                        }
                    } finally {
                        backdropNode.endRecording();
                    }
                    cachedNodeW = sw;
                    cachedNodeH = sh;
                    lastRecordAtMs = nowMs;
                    nodeDirty = false;
                } finally {
                    sCaptureDepth--;
                    drawing = false;
                }
            } else if (moved && !deferredScheduled) {
                deferredScheduled = true;
                postDelayed(deferredRefresh, Math.max(4L, 28L - (nowMs - lastRecordAtMs)));
            }
            int save = canvas.save();
            canvas.scale(w / (float) sw, h / (float) sh);
            canvas.drawRenderNode(backdropNode);
            canvas.restoreToCount(save);
        }
        // On API 29-30 or software canvases (e.g., theme-switch snapshot), omit unblurred double-draw;
        // the translucent GlassSurfaceDrawable.floatingBar covers the bar cleanly.
    }
}
