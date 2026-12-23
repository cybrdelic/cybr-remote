package com.cybrdelic.antigravity;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.view.View;
import android.view.ViewTreeObserver;

/**
 * Restrained, physically clean Apple-style refractive Liquid Glass lens View.
 * Samples live backdrop pixels behind floating chrome and applies:
 *  - Soft GPU blur via scaled RenderNode (API 31+)
 *  - Gentle neutral meniscus refraction (zero RGB color fringing or oil-slick rainbows)
 *  - Clean smoked-obsidian / luminous-white glaze + directional 1px neutral specular rim
 *  - Valid premultiplied translucent compositing for optional transparent-launcher mode
 */
final class LiquidGlassLensView extends View {
    private static final String AGSL_LIQUID_LENS =
        "uniform shader uContent;\n" +
        "uniform float2 uSize;\n" +
        "uniform float4 uRadii;\n" + // tl, tr, br, bl
        "uniform float4 uTint;\n" +
        "uniform float4 uAccent;\n" +
        "uniform float  uDensity;\n" +
        "uniform float  uRefractPx;\n" +
        "uniform float  uPressed;\n" +
        "uniform float  uLightMode;\n" +
        "uniform float  uTranslucent;\n" +
        "\n" +
        "float sdRoundBox(float2 p, float2 b, float4 r) {\n" +
        "    float2 rSide = (p.x > 0.0) ? float2(r.y, r.z) : float2(r.x, r.w);\n" +
        "    float rad = (p.y > 0.0) ? rSide.y : rSide.x;\n" +
        "    float2 q = abs(p) - b + rad;\n" +
        "    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - rad;\n" +
        "}\n" +
        "\n" +
        "half4 main(float2 fragCoord) {\n" +
        "    float2 size = max(uSize, float2(2.0, 2.0));\n" +
        "    float2 halfSize = size * 0.5;\n" +
        "    float2 p = fragCoord - halfSize;\n" +
        "    float maxR = min(halfSize.x, halfSize.y);\n" +
        "    float4 rr = clamp(uRadii, 0.0, maxR);\n" +
        "    float d = sdRoundBox(p, halfSize, rr);\n" +
        "\n" +
        "    float aa = smoothstep(0.9, -0.75, d);\n" +
        "    if (aa <= 0.001) return half4(0.0);\n" +
        "\n" +
        "    float2 uv = fragCoord / size;\n" +
        "    float rimDepth = max(0.0, -d);\n" +
        "    float bevelW = clamp(10.0 * uDensity, 3.0, maxR * 0.42);\n" +
        "    float t = clamp(rimDepth / max(bevelW, 1.0), 0.0, 1.0);\n" +
        "    float edgeFactor = 1.0 - t;\n" +
        "\n" +
        "    float eps = 1.5;\n" +
        "    float dx = sdRoundBox(p + float2(eps, 0.0), halfSize, rr) - sdRoundBox(p - float2(eps, 0.0), halfSize, rr);\n" +
        "    float dy = sdRoundBox(p + float2(0.0, eps), halfSize, rr) - sdRoundBox(p - float2(0.0, eps), halfSize, rr);\n" +
        "    float2 g = float2(dx, dy);\n" +
        "    float2 grad = g / max(length(g), 0.0001);\n" +
        "\n" +
        "    // 1. Clean neutral optical edge refraction (zero chromatic RGB split)\n" +
        "    float2 minCoord = float2(1.5, 1.5);\n" +
        "    float2 maxCoord = max(size - float2(1.5, 1.5), minCoord);\n" +
        "    float bend = pow(edgeFactor, 1.8) * (uRefractPx * (1.0 + uPressed * 0.18));\n" +
        "    float2 sampleCoord = clamp(fragCoord - grad * bend, minCoord, maxCoord);\n" +
        "    half4 sampled = uContent.eval(sampleCoord);\n" +
        "    float3 transmitted = float3(sampled.rgb) * (uLightMode > 0.5 ? 1.0 : 0.84);\n" +
        "\n" +
        "    // 2. Subtle top-lit depth + razor-clean 1px neutral Fresnel rim\n" +
        "    float topLight = clamp(1.0 - uv.y * 1.15, 0.0, 1.0);\n" +
        "    float sheen = pow(topLight, 2.2) * (uLightMode > 0.5 ? 0.08 : 0.035);\n" +
        "    float strokeMask = smoothstep(0.95 * uDensity, 0.0, rimDepth);\n" +
        "    float rimDir = clamp(1.0 - (uv.x * 0.25 + uv.y * 0.85), 0.16, 1.0);\n" +
        "    float3 rimCol = uLightMode > 0.5\n" +
        "        ? mix(float3(0.84, 0.86, 0.90), float3(1.0, 1.0, 1.0), rimDir)\n" +
        "        : mix(float3(0.24, 0.26, 0.30), float3(0.76, 0.80, 0.86), rimDir * 0.65);\n" +
        "    float rimAmt = strokeMask * (uLightMode > 0.5 ? mix(0.24, 0.68, rimDir) : mix(0.10, 0.26, rimDir));\n" +
        "\n" +
        "    if (uTranslucent > 0.5) {\n" +
        "        float contentA = clamp(float(sampled.a), 0.0, 1.0);\n" +
        "        float glassA = clamp(uTint.a + uPressed * 0.06, 0.0, 0.92);\n" +
        "        float3 premulRgb = transmitted * (1.0 - glassA) + uTint.rgb * glassA;\n" +
        "        float outA = clamp(glassA + contentA * (1.0 - glassA), 0.0, 0.95);\n" +
        "        premulRgb += float3(1.0) * (sheen * outA);\n" +
        "        premulRgb = premulRgb * (1.0 - rimAmt) + rimCol * rimAmt;\n" +
        "        outA = clamp(outA * (1.0 - rimAmt) + rimAmt, 0.0, 0.98);\n" +
        "        premulRgb = min(clamp(premulRgb, 0.0, 1.0), float3(outA));\n" +
        "        return half4(half3(premulRgb * aa), half(outA * aa));\n" +
        "    }\n" +
        "\n" +
        "    float3 col = mix(transmitted, uTint.rgb, clamp(uTint.a + uPressed * 0.06, 0.0, 0.94));\n" +
        "    col += float3(1.0) * sheen;\n" +
        "    col = mix(col, rimCol, rimAmt);\n" +
        "    col = clamp(col, 0.0, 1.0);\n" +
        "    return half4(half3(col * aa), half(aa));\n" +
        "}\n";

    private float density;
    private GiBackdropView giSource;
    private View backdropSource;
    private float[] radiiPx = new float[]{48f, 48f, 48f, 48f};
    private final float[] fallbackRadii8 = new float[8];
    private float blurPx = 14f;
    private float refractDp = 6f;
    private int tintColor = 0x9015171B;
    private int accentColor = 0xFF60A5FA;
    private boolean lightMode = false;
    private boolean translucentBackdrop = false;
    private boolean pressedState = false;
    private boolean appliedPressed = false;
    private boolean effectDirty = true;

    private boolean drawing = false;
    private boolean nodeDirty = true;
    private float appliedBlurPx = -1f;
    private int lastW = -1;
    private int lastH = -1;
    private int cachedNodeW = -1;
    private int cachedNodeH = -1;
    private static final float BLUR_DOWNSCALE = 0.35f;

    private final int[] selfLoc = new int[2];
    private final int[] srcLoc = new int[2];
    private final int[] vpLoc = new int[2];
    private final int[] stateBuf = new int[4];
    private RuntimeShader lensShader;
    private RenderNode blurBackdropNode;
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
            if (!drawing && LiveBlurBackdropView.sCaptureDepth == 0 && isAttachedToWindow() && getVisibility() == VISIBLE) {
                invalidate();
            }
        }
    };

    private final ViewTreeObserver.OnPreDrawListener preDrawListener = new ViewTreeObserver.OnPreDrawListener() {
        @Override
        public boolean onPreDraw() {
            if (drawing || LiveBlurBackdropView.sCaptureDepth > 0 || Build.VERSION.SDK_INT < 33 || lensShader == null) {
                return true;
            }
            if (LiveBlurBackdropView.hasBackdropMoved(LiquidGlassLensView.this, backdropSource, selfLoc, srcLoc,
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

    private final Paint fallbackFillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackStrokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path fallbackPath = new Path();
    private final RectF fallbackBounds = new RectF();

    LiquidGlassLensView(Context ctx) {
        super(ctx);
        this.density = ctx.getResources().getDisplayMetrics().density;
        setWillNotDraw(false);
        this.fallbackStrokePaint.setStyle(Paint.Style.STROKE);
        this.fallbackStrokePaint.setStrokeWidth(Math.max(1f, 0.85f * density));
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                this.lensShader = new RuntimeShader(AGSL_LIQUID_LENS);
                this.blurBackdropNode = new RenderNode("cybr-lens-blur");
            } catch (Throwable ignored) {
                this.lensShader = null;
                this.blurBackdropNode = null;
            }
        }
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    void setSources(GiBackdropView gi, View backdropSource) {
        this.giSource = gi;
        this.backdropSource = backdropSource;
        this.nodeDirty = true;
        invalidate();
    }

    void setTranslucentBackdrop(boolean translucent) {
        if (this.translucentBackdrop != translucent) {
            this.translucentBackdrop = translucent;
            this.effectDirty = true;
            this.nodeDirty = true;
            updateRenderEffect(getWidth(), getHeight());
            invalidate();
        }
    }

    void setOptics(float tlDp, float trDp, float brDp, float blDp,
                   float blurPx, float refractDp, float dispersionDp,
                   int tintColor, int accentColor, boolean lightMode) {
        this.density = getResources().getDisplayMetrics().density;
        this.fallbackStrokePaint.setStrokeWidth(Math.max(1f, 0.85f * density));
        this.radiiPx = new float[]{
            tlDp * density, trDp * density, brDp * density, blDp * density
        };
        this.blurPx = Math.max(0f, Math.min(48f, blurPx));
        this.refractDp = Math.max(0f, Math.min(8f, refractDp));
        this.tintColor = tintColor;
        this.accentColor = accentColor;
        this.lightMode = lightMode;
        this.appliedBlurPx = -1f;
        this.lastW = -1;
        this.effectDirty = true;
        this.nodeDirty = true;
        updateRenderEffect(getWidth(), getHeight());
        invalidate();
    }

    void setBlurRadiusPx(float px) {
        float c = Math.max(0f, Math.min(48f, px));
        if (Math.abs(c - this.blurPx) > 0.5f) {
            this.blurPx = c;
            this.appliedBlurPx = -1f;
            this.effectDirty = true;
            updateRenderEffect(getWidth(), getHeight());
            invalidate();
        }
    }

    void setPressedState(boolean pressed) {
        if (this.pressedState != pressed) {
            this.pressedState = pressed;
            this.effectDirty = true;
            updateRenderEffect(getWidth(), getHeight());
            invalidate();
        }
    }

    void requestRefresh() {
        this.nodeDirty = true;
        if (!drawing) invalidate();
    }

    void notifyScrollMoved() {
        if (drawing || LiveBlurBackdropView.sCaptureDepth > 0 || Build.VERSION.SDK_INT < 33 || lensShader == null) return;
        if (!isAttachedToWindow() || getVisibility() != VISIBLE) return;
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
        if (!preDrawAttached && Build.VERSION.SDK_INT >= 33) {
            getViewTreeObserver().addOnPreDrawListener(preDrawListener);
            preDrawAttached = true;
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(deferredRefresh);
        deferredScheduled = false;
        if (preDrawAttached) {
            ViewTreeObserver vto = getViewTreeObserver();
            if (vto.isAlive()) vto.removeOnPreDrawListener(preDrawListener);
            preDrawAttached = false;
        }
        if (Build.VERSION.SDK_INT >= 31) {
            setRenderEffect(null);
            if (blurBackdropNode != null) blurBackdropNode.setRenderEffect(null);
        }
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w != oldw || h != oldh) {
            effectDirty = true;
            nodeDirty = true;
            updateRenderEffect(w, h);
        }
    }

    private static void setRgba(RuntimeShader sh, String name, int argb) {
        sh.setFloatUniform(name,
            Color.red(argb) / 255f,
            Color.green(argb) / 255f,
            Color.blue(argb) / 255f,
            Color.alpha(argb) / 255f);
    }

    private void updateRenderEffect(int w, int h) {
        if (Build.VERSION.SDK_INT < 33 || lensShader == null || w <= 0 || h <= 0) return;
        if (!effectDirty && w == lastW && h == lastH && appliedPressed == pressedState) return;
        lastW = w;
        lastH = h;
        appliedPressed = pressedState;
        effectDirty = false;
        try {
            if (blurBackdropNode != null && Math.abs(appliedBlurPx - blurPx) > 0.4f) {
                appliedBlurPx = blurPx;
                if (blurPx > 0.5f) {
                    float sb = Math.max(1f, blurPx * BLUR_DOWNSCALE);
                    blurBackdropNode.setRenderEffect(RenderEffect.createBlurEffect(sb, sb, Shader.TileMode.CLAMP));
                } else {
                    blurBackdropNode.setRenderEffect(null);
                }
            }
            lensShader.setFloatUniform("uSize", (float) w, (float) h);
            lensShader.setFloatUniform("uRadii", radiiPx[0], radiiPx[1], radiiPx[2], radiiPx[3]);
            setRgba(lensShader, "uTint", tintColor);
            setRgba(lensShader, "uAccent", accentColor);
            lensShader.setFloatUniform("uDensity", density);
            lensShader.setFloatUniform("uRefractPx", refractDp * density);
            lensShader.setFloatUniform("uPressed", pressedState ? 1f : 0f);
            lensShader.setFloatUniform("uLightMode", lightMode ? 1f : 0f);
            lensShader.setFloatUniform("uTranslucent", translucentBackdrop ? 1f : 0f);
            setRenderEffect(RenderEffect.createRuntimeShaderEffect(lensShader, "uContent"));
        } catch (Throwable ignored) {
            lensShader = null;
            setRenderEffect(null);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (drawing || LiveBlurBackdropView.sCaptureDepth > 0) return;
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        if (Build.VERSION.SDK_INT >= 33 && lensShader != null && blurBackdropNode != null && canvas.isHardwareAccelerated()) {
            int sw = Math.max(2, Math.round(w * BLUR_DOWNSCALE));
            int sh = Math.max(2, Math.round(h * BLUR_DOWNSCALE));
            long nowMs = android.os.SystemClock.uptimeMillis();
            boolean moved = LiveBlurBackdropView.hasBackdropMoved(
                this, backdropSource, selfLoc, srcLoc,
                lastDrawnScrollY, lastDrawnWinY, lastDrawnContentH, lastDrawnSelfY);
            boolean throttleOk = nodeDirty || cachedNodeW != sw || cachedNodeH != sh
                || !blurBackdropNode.hasDisplayList() || (nowMs - lastRecordAtMs) >= 28L;
            if ((nodeDirty || moved || cachedNodeW != sw || cachedNodeH != sh || !blurBackdropNode.hasDisplayList()) && throttleOk) {
                drawing = true;
                LiveBlurBackdropView.sCaptureDepth++;
                try {
                    if (effectDirty || w != lastW || h != lastH) {
                        updateRenderEffect(w, h);
                    }
                    blurBackdropNode.setPosition(0, 0, sw, sh);
                    blurBackdropNode.setClipToBounds(true);
                    RecordingCanvas rc = blurBackdropNode.beginRecording(sw, sh);
                    try {
                        if (!translucentBackdrop) {
                            if (giSource != null) {
                                giSource.drawStaticInto(rc);
                            } else {
                                rc.drawColor(lightMode ? 0xFFF5F5F7 : 0xFF0C0D0F);
                            }
                        }
                        rc.scale(sw / (float) w, sh / (float) h);
                        if (backdropSource != null) {
                            getLocationInWindow(selfLoc);
                            if (LiveBlurBackdropView.drawBackdropSlice(
                                    rc, this, w, h, selfLoc, backdropSource, vpLoc, srcLoc, stateBuf)) {
                                lastDrawnScrollY = stateBuf[0];
                                lastDrawnWinY = stateBuf[1];
                                lastDrawnContentH = stateBuf[2];
                                lastDrawnSelfY = stateBuf[3];
                            }
                        }
                    } finally {
                        blurBackdropNode.endRecording();
                    }
                    cachedNodeW = sw;
                    cachedNodeH = sh;
                    lastRecordAtMs = nowMs;
                    nodeDirty = false;
                } finally {
                    LiveBlurBackdropView.sCaptureDepth--;
                    drawing = false;
                }
            } else if (moved && !deferredScheduled) {
                deferredScheduled = true;
                postDelayed(deferredRefresh, Math.max(4L, 28L - (nowMs - lastRecordAtMs)));
            }
            int save = canvas.save();
            canvas.scale(w / (float) sw, h / (float) sh);
            canvas.drawRenderNode(blurBackdropNode);
            canvas.restoreToCount(save);
            return;
        }

        // Clean vector fallback on API 29-32 and software canvases
        fallbackBounds.set(0f, 0f, w, h);
        fallbackRadii8[0] = radiiPx[0]; fallbackRadii8[1] = radiiPx[0];
        fallbackRadii8[2] = radiiPx[1]; fallbackRadii8[3] = radiiPx[1];
        fallbackRadii8[4] = radiiPx[2]; fallbackRadii8[5] = radiiPx[2];
        fallbackRadii8[6] = radiiPx[3]; fallbackRadii8[7] = radiiPx[3];
        fallbackPath.reset();
        fallbackPath.addRoundRect(fallbackBounds, fallbackRadii8, Path.Direction.CW);
        fallbackFillPaint.setColor(tintColor);
        canvas.drawPath(fallbackPath, fallbackFillPaint);
        fallbackStrokePaint.setColor(lightMode ? 0x26000000 : 0x22FFFFFF);
        canvas.drawPath(fallbackPath, fallbackStrokePaint);
    }
}
