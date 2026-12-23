package com.cybrdelic.antigravity;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RecordingCanvas;
import android.graphics.RenderNode;
import android.graphics.RuntimeShader;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.view.View;

/**
 * Full-screen volumetric Global Illumination backdrop.
 * Uses GPU AGSL RuntimeShader on Android 13+ (API 33+) with soft radial/linear
 * multi-pass illumination fallback on API 29-32.
 */
final class GiBackdropView extends View {
    private static final String AGSL_GI =
        "uniform float2 uResolution;\n" +
        "uniform float  uTime;\n" +
        "uniform float  uScroll;\n" +
        "uniform float2 uTouch;\n" +
        "uniform float  uTouchStrength;\n" +
        "uniform float  uActiveBoost;\n" +
        "uniform float  uIntensity;\n" +
        "uniform float4 uBg;\n" +
        "uniform float4 uKey;\n" +
        "uniform float4 uBounce;\n" +
        "uniform float4 uAmbient;\n" +
        "uniform float  uLightMode;\n" +
        "uniform float  uBaseAlpha;\n" +
        "\n" +
        "half4 main(float2 fragCoord) {\n" +
        "    float2 res = max(uResolution, float2(1.0, 1.0));\n" +
        "    float2 uv = fragCoord / res;\n" +
        "    float aspect = res.x / res.y;\n" +
        "    float2 p = float2((uv.x - 0.5) * aspect, uv.y - 0.5);\n" +
        "\n" +
        "    float breath = 0.03 * sin(uTime * 0.40);\n" +
        "    float drift = 0.025 * cos(uTime * 0.27);\n" +
        "    float parallax = clamp(uScroll * 0.00014, -0.14, 0.14);\n" +
        "\n" +
        "    // 1. Luminous studio skylight & calm atmospheric depth behind floating Liquid Glass\n" +
        "    float w1 = sin(p.x * 3.2 + uTime * 0.25);\n" +
        "    float w2 = cos(p.x * 2.1 - uTime * 0.18 + uv.y * 2.0);\n" +
        "    float softWave = 0.5 + 0.5 * (w1 * w2);\n" +
        "    float horizonLum = exp(-uv.y * 4.2) * (0.62 + 0.38 * softWave + breath);\n" +
        "\n" +
        "    // 2. Soft upper-left & upper-right studio key illumination for glass refraction\n" +
        "    float2 keyPos = float2(-0.34 * aspect + drift, -0.44 + parallax * 0.35);\n" +
        "    float2 dKey = p - keyPos;\n" +
        "    float keyLum = exp(-dot(dKey, dKey) * 4.6) * 0.92;\n" +
        "\n" +
        "    // 3. Soft lower-dock radiosity bounce (illuminates floating bottom Liquid Glass dock)\n" +
        "    float bncMask = exp(-(1.0 - uv.y) * 4.6) * exp(-p.x * p.x * 1.9);\n" +
        "    float bncLum = bncMask * (0.62 + uActiveBoost * 0.45);\n" +
        "\n" +
        "    // 4. Crisp localized reactive touch illumination\n" +
        "    float2 tUv = uTouch / res;\n" +
        "    float2 dTouch = float2((uv.x - tUv.x) * aspect, uv.y - tUv.y);\n" +
        "    float touchLum = uTouchStrength * exp(-dot(dTouch, dTouch) * 14.0) * 0.45;\n" +
        "\n" +
        "    float scale = uIntensity * mix(0.115, 0.105, uLightMode);\n" +
        "    float3 base = uBg.rgb;\n" +
        "    float3 light = uKey.rgb * (keyLum * 0.82 + horizonLum * 0.46 + touchLum * 0.72)\n" +
        "                 + uBounce.rgb * (bncLum * 0.64)\n" +
        "                 + uAmbient.rgb * (horizonLum * 0.48);\n" +
        "\n" +
        "    float vignette = 1.0 - 0.10 * clamp(dot(p, p), 0.0, 1.0);\n" +
        "    float3 col;\n" +
        "    float outA;\n" +
        "    if (uBaseAlpha < 0.05) {\n" +
        "        // Window background already owns the hardware-blurred frosted veil; add whisper skylight glow only\n" +
        "        float glowMag = clamp((keyLum * 0.42 + horizonLum * 0.30 + bncLum * 0.34 + touchLum * 0.55) * uIntensity, 0.0, 1.0);\n" +
        "        col = clamp(light * 1.15, 0.0, 1.0);\n" +
        "        outA = glowMag * (uLightMode > 0.5 ? 0.08 : 0.14);\n" +
        "        return half4(half3(col * outA), half(outA));\n" +
        "    }\n" +
        "    if (uLightMode > 0.5) {\n" +
        "        col = mix(base, base + light * 0.18 - float3(0.015) * bncLum, clamp(scale * 1.6, 0.0, 0.40));\n" +
        "    } else {\n" +
        "        col = base * vignette + light * scale;\n" +
        "    }\n" +
        "\n" +
        "    // Sub-LSB ordered noise to prevent OLED banding\n" +
        "    float dither = (fract(sin(dot(fragCoord, float2(12.9898, 78.233))) * 43758.5453) - 0.5) * (1.5 / 255.0);\n" +
        "    col = clamp(col + float3(dither), 0.0, 1.0);\n" +
        "    outA = clamp(uBaseAlpha, 0.0, 1.0);\n" +
        "    return half4(half3(col * outA), half(outA));\n" +
        "}\n";

    private final Paint shaderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fallbackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private RuntimeShader runtimeShader;
    private RenderNode lowResNode;
    private boolean useAgsl = false;
    private RadialGradient cachedKeyGrad;
    private RadialGradient cachedBounceGrad;
    private LinearGradient cachedAmbientGrad;
    private int cachedFbW = -1;
    private int cachedFbH = -1;
    private int cachedFbBncAlpha = -1;
    private long lastTouchInvalidateMs = 0L;

    private int bgColor = 0xFF0F0F10;
    private int keyColor = 0xFF28303D;
    private int bounceColor = 0xFF1F2229;
    private int ambientColor = 0xFF181A1F;
    private boolean lightMode = false;
    private boolean pureBlack = false;
    private boolean translucentMode = true;
    private boolean crossWindowBlurActive = true;

    private float intensity = 1.0f;
    private float scrollY = 0f;
    private float lastDrawnScrollY = Float.NaN;
    private float targetActive = 0f;
    private float activeBoost = 0f;
    private float touchX = 0f;
    private float touchY = 0f;
    private float touchStrength = 0f;
    private boolean touchDown = false;

    private boolean paused = false;
    private final long startMs = SystemClock.uptimeMillis();
    private long lastDrawMs = 0L;

    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            if (paused || !isAttachedToWindow() || !isShown()) return;
            invalidate();
        }
    };

    GiBackdropView(Context ctx) {
        super(ctx);
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                runtimeShader = new RuntimeShader(AGSL_GI);
                shaderPaint.setShader(runtimeShader);
                lowResNode = new RenderNode("cybr-gi-lowres");
                lowResNode.setUseCompositingLayer(true, null);
                useAgsl = true;
            } catch (Throwable t) {
                runtimeShader = null;
                lowResNode = null;
                useAgsl = false;
            }
        }
    }

    @Override
    public boolean hasOverlappingRendering() {
        return false;
    }

    void applyTheme(Theme theme) {
        if (theme == null) return;
        this.bgColor = theme.BG;
        this.keyColor = theme.GI_KEY;
        this.bounceColor = theme.GI_BOUNCE;
        this.ambientColor = theme.GI_AMBIENT;
        this.lightMode = theme.lightMode;
        this.pureBlack = theme.pureBlack;
        this.cachedFbW = -1;
        invalidate();
    }

    void setIntensity(float intensity) {
        this.intensity = Math.max(0f, Math.min(1.2f, intensity));
        this.cachedFbW = -1;
        invalidate();
    }

    void setTranslucentMode(boolean translucent, boolean blurAvailable) {
        if (this.translucentMode == translucent && this.crossWindowBlurActive == blurAvailable) return;
        this.translucentMode = translucent;
        this.crossWindowBlurActive = blurAvailable;
        this.cachedFbW = -1;
        invalidate();
    }

    private float resolvedBaseAlpha() {
        if (!translucentMode) return 1.0f;
        // On API 31+, DecorView's translucent windowBackground owns the frosted tint + hardware blur.
        return 0.0f;
    }

    void setScrollParallax(float scrollY) {
        this.scrollY = scrollY;
        if (Float.isNaN(lastDrawnScrollY) || Math.abs(scrollY - lastDrawnScrollY) >= 48f) {
            if (!paused && isAttachedToWindow() && isShown()) invalidate();
        }
    }

    void setAgentActive(boolean active) {
        float next = active ? 1f : 0f;
        if (Math.abs(next - this.targetActive) > 0.01f) {
            this.targetActive = next;
            if (!paused && isAttachedToWindow() && isShown()) invalidate();
        }
    }

    void setTouchPoint(float x, float y, boolean down) {
        if (paused || !isShown()) return;
        float eff = intensity * (pureBlack ? 0.45f : 1.0f);
        if (eff <= 0.01f) return;
        boolean stateChanged = (this.touchDown != down);
        this.touchX = x;
        this.touchY = y;
        this.touchDown = down;
        if (down && this.touchStrength < 0.85f) {
            this.touchStrength = 1f;
        }
        long now = SystemClock.uptimeMillis();
        if (stateChanged || (now - lastTouchInvalidateMs) >= 32L) {
            lastTouchInvalidateMs = now;
            invalidate();
        }
    }

    void setPaused(boolean paused) {
        this.paused = paused;
        removeCallbacks(tickRunnable);
        if (paused) {
            this.touchDown = false;
            this.touchStrength = 0f;
        } else if (isAttachedToWindow()) {
            postOnAnimation(tickRunnable);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (!paused) {
            removeCallbacks(tickRunnable);
            postOnAnimation(tickRunnable);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tickRunnable);
        if (Build.VERSION.SDK_INT >= 31 && lowResNode != null) {
            lowResNode.discardDisplayList();
        }
        super.onDetachedFromWindow();
    }

    void drawStaticInto(Canvas canvas) {
        // Fast low-frequency tint backing for blurred surfaces (keep clear in translucent launcher-glass mode)
        if (translucentMode) {
            canvas.drawColor(Color.TRANSPARENT);
        } else {
            canvas.drawColor(bgColor);
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) return;

        long now = SystemClock.uptimeMillis();
        float dt = lastDrawMs > 0 ? Math.min(0.05f, (now - lastDrawMs) / 1000f) : 0.016f;
        lastDrawMs = now;
        lastDrawnScrollY = scrollY;

        activeBoost += (targetActive - activeBoost) * Math.min(1f, dt * 4.5f);
        if (Math.abs(targetActive - activeBoost) <= 0.01f) activeBoost = targetActive;
        if (touchDown) {
            touchStrength = Math.min(1f, touchStrength + dt * 6f);
        } else {
            touchStrength = Math.max(0f, touchStrength - dt * 3.5f);
            if (touchStrength <= 0.01f) touchStrength = 0f;
        }

        float effectiveIntensity = intensity * (pureBlack ? 0.45f : 1.0f);
        if (effectiveIntensity <= 0.01f) {
            int a = Math.round(resolvedBaseAlpha() * 255f);
            canvas.drawColor(Theme.withAlpha(bgColor, a));
            return;
        }

        // Truly render ambient lighting at 0.25x resolution (~16x fewer fragment pixels) via composited RenderNode
        final float giScale = 0.25f;
        int sw = Math.max(2, Math.round(w * giScale));
        int sh = Math.max(2, Math.round(h * giScale));
        if (useAgsl && runtimeShader != null && lowResNode != null
                && Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated()) {
            lowResNode.setPosition(0, 0, sw, sh);
            RecordingCanvas rc = lowResNode.beginRecording(sw, sh);
            try {
                renderLayer(rc, sw, sh, now, effectiveIntensity);
            } finally {
                lowResNode.endRecording();
            }
            int save = canvas.save();
            canvas.scale(w / (float) sw, h / (float) sh);
            canvas.drawRenderNode(lowResNode);
            canvas.restoreToCount(save);
        } else {
            int save = canvas.save();
            canvas.scale(w / (float) sw, h / (float) sh);
            renderLayer(canvas, sw, sh, now, effectiveIntensity);
            canvas.restoreToCount(save);
        }

        boolean animating = touchDown || touchStrength > 0.01f || Math.abs(targetActive - activeBoost) > 0.01f;
        if (!paused && isShown() && animating) {
            removeCallbacks(tickRunnable);
            postOnAnimation(tickRunnable);
        }
    }

    private void renderLayer(Canvas canvas, int w, int h, long nowMs, float effectiveIntensity) {
        if (useAgsl && runtimeShader != null && Build.VERSION.SDK_INT >= 33) {
            try {
                float tSec = (nowMs - startMs) / 1000f;
                runtimeShader.setFloatUniform("uResolution", (float) w, (float) h);
                runtimeShader.setFloatUniform("uTime", tSec);
                runtimeShader.setFloatUniform("uScroll", scrollY);
                float touchScale = w / Math.max(1f, (float) getWidth());
                runtimeShader.setFloatUniform("uTouch", touchX > 0f ? touchX * touchScale : w * 0.5f,
                    touchY > 0f ? touchY * touchScale : h * 0.5f);
                runtimeShader.setFloatUniform("uTouchStrength", touchStrength);
                runtimeShader.setFloatUniform("uActiveBoost", activeBoost);
                runtimeShader.setFloatUniform("uIntensity", effectiveIntensity);
                setColorUniform("uBg", bgColor);
                setColorUniform("uKey", keyColor);
                setColorUniform("uBounce", bounceColor);
                setColorUniform("uAmbient", ambientColor);
                runtimeShader.setFloatUniform("uLightMode", lightMode ? 1f : 0f);
                runtimeShader.setFloatUniform("uBaseAlpha", resolvedBaseAlpha());
                canvas.drawRect(0f, 0f, w, h, shaderPaint);
                return;
            } catch (Throwable ignored) {}
        }
        drawFallbackCanvas(canvas, w, h, effectiveIntensity);
    }

    private void setColorUniform(String name, int color) {
        if (Build.VERSION.SDK_INT >= 33 && runtimeShader != null) {
            runtimeShader.setFloatUniform(
                name,
                Color.red(color) / 255f,
                Color.green(color) / 255f,
                Color.blue(color) / 255f,
                1f
            );
        }
    }

    private void drawFallbackCanvas(Canvas canvas, int w, int h, float effectiveIntensity) {
        int baseA = Math.round(resolvedBaseAlpha() * 255f);
        if (baseA > 0) canvas.drawColor(Theme.withAlpha(bgColor, baseA));
        int keyAlpha = Math.round((lightMode ? 20 : 22) * effectiveIntensity);
        int bncAlpha = Math.round((lightMode ? 14 : 18 + 14 * activeBoost) * effectiveIntensity);
        if (cachedFbW != w || cachedFbH != h || cachedFbBncAlpha != bncAlpha || cachedKeyGrad == null) {
            cachedFbW = w;
            cachedFbH = h;
            cachedFbBncAlpha = bncAlpha;
            cachedKeyGrad = new RadialGradient(
                w * 0.14f, h * 0.06f, Math.max(w, h) * 0.52f,
                Theme.withAlpha(keyColor, keyAlpha), Color.TRANSPARENT, Shader.TileMode.CLAMP);
            cachedBounceGrad = new RadialGradient(
                w * 0.50f, h * 0.96f, Math.max(w, h) * 0.46f,
                Theme.withAlpha(bounceColor, bncAlpha), Color.TRANSPARENT, Shader.TileMode.CLAMP);
            cachedAmbientGrad = new LinearGradient(
                0f, 0f, 0f, h * 0.24f,
                Theme.withAlpha(ambientColor, Math.round(12 * effectiveIntensity)), Color.TRANSPARENT,
                Shader.TileMode.CLAMP);
        }
        fallbackPaint.setShader(cachedKeyGrad);
        canvas.drawRect(0f, 0f, w, h, fallbackPaint);
        fallbackPaint.setShader(cachedBounceGrad);
        canvas.drawRect(0f, 0f, w, h, fallbackPaint);
        fallbackPaint.setShader(cachedAmbientGrad);
        canvas.drawRect(0f, 0f, w, h * 0.24f, fallbackPaint);
        fallbackPaint.setShader(null);
    }
}
