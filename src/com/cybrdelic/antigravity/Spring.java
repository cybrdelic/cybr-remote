package com.cybrdelic.antigravity;

import android.view.Choreographer;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import java.util.WeakHashMap;

/**
 * 120 Hz Choreographer-driven damped harmonic spring animations for scale, translation,
 * alpha, rotation, 3D card flips, layout width/height, and tactile press springs.
 */
final class Spring {
    private static final WeakHashMap<View, State> STATES = new WeakHashMap<>();

    private static final class State {
        int scaleGen, transGen, alphaGen, rotGen, rotYGen, widthGen, heightGen;
        float sxVel, syVel, txVel, tyVel, alphaVel, rotVel, ryVel, widthVel, heightVel;
    }

    private Spring() {}

    private static State state(View v) {
        State s = STATES.get(v);
        if (s == null) { s = new State(); STATES.put(v, s); }
        return s;
    }

    static void cancelAll(View v) {
        if (v == null) return;
        State s = STATES.get(v);
        if (s == null) return;
        s.scaleGen++;
        s.transGen++;
        s.alphaGen++;
        s.rotGen++;
        s.rotYGen++;
        s.widthGen++;
        s.heightGen++;
        s.sxVel = s.syVel = s.txVel = s.tyVel = s.alphaVel = s.rotVel = s.ryVel = s.widthVel = s.heightVel = 0f;
    }

    static void pop(View v, float startScale) {
        pop(v, startScale, 820f, 30f);
    }

    static void pop(View v, float startScale, float stiffness, float damping) {
        if (v == null) return;
        v.setScaleX(startScale);
        v.setScaleY(startScale);
        springScale(v, 1f, stiffness, damping);
    }

    static void springScale(final View v, final float target, final float stiffness, final float damping) {
        springScaleXY(v, target, target, stiffness, damping);
    }

    private static float frameDt(long[] lastNanos, long frameTimeNanos) {
        long prev = lastNanos[0];
        lastNanos[0] = frameTimeNanos;
        if (prev <= 0L) return 0.016f;
        return Math.min(0.032f, Math.max(0.001f, (frameTimeNanos - prev) / 1_000_000_000f));
    }

    static void springScaleXY(final View v, final float targetX, final float targetY,
                              final float stiffness, final float damping) {
        if (v == null) return;
        final State st = state(v);
        final int gen = ++st.scaleGen;
        final long[] last = { 0L };
        final boolean[] seenAttached = { v.isAttachedToWindow() };
        final int[] waitAttach = { 0 };
        Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            public void doFrame(long frameTimeNanos) {
                if (st.scaleGen != gen) return;
                if (!v.isAttachedToWindow()) {
                    if (seenAttached[0] || ++waitAttach[0] > 6) {
                        v.setScaleX(targetX);
                        v.setScaleY(targetY);
                        st.sxVel = 0f;
                        st.syVel = 0f;
                        return;
                    }
                    last[0] = frameTimeNanos;
                    Choreographer.getInstance().postFrameCallback(this);
                    return;
                }
                seenAttached[0] = true;
                float rem = frameDt(last, frameTimeNanos);
                float cx = v.getScaleX(), cy = v.getScaleY();
                while (rem > 0f) {
                    float step = Math.min(0.008f, rem);
                    float ax = -stiffness * (cx - targetX) - damping * st.sxVel;
                    float ay = -stiffness * (cy - targetY) - damping * st.syVel;
                    st.sxVel += ax * step;
                    st.syVel += ay * step;
                    cx += st.sxVel * step;
                    cy += st.syVel * step;
                    rem -= step;
                }
                v.setScaleX(cx);
                v.setScaleY(cy);
                if (Math.abs(cx - targetX) < 0.002f && Math.abs(cy - targetY) < 0.002f
                        && Math.abs(st.sxVel) < 0.02f && Math.abs(st.syVel) < 0.02f) {
                    v.setScaleX(targetX);
                    v.setScaleY(targetY);
                    st.sxVel = 0f;
                    st.syVel = 0f;
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
            }
        });
    }

    static void springTranslate(final View v, final float targetX, final float targetY,
                                final float stiffness, final float damping) {
        springTranslate(v, targetX, targetY, stiffness, damping, null);
    }

    static void springTranslate(final View v, final float targetX, final float targetY,
                                final float stiffness, final float damping, final Runnable onSettled) {
        if (v == null) return;
        final State st = state(v);
        final int gen = ++st.transGen;
        final long[] last = { 0L };
        final boolean[] seenAttached = { v.isAttachedToWindow() };
        final int[] waitAttach = { 0 };
        Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            public void doFrame(long frameTimeNanos) {
                if (st.transGen != gen) return;
                if (!v.isAttachedToWindow()) {
                    if (seenAttached[0] || ++waitAttach[0] > 6) {
                        v.setTranslationX(targetX);
                        v.setTranslationY(targetY);
                        st.txVel = 0f;
                        st.tyVel = 0f;
                        if (onSettled != null) onSettled.run();
                        return;
                    }
                    last[0] = frameTimeNanos;
                    Choreographer.getInstance().postFrameCallback(this);
                    return;
                }
                seenAttached[0] = true;
                float rem = frameDt(last, frameTimeNanos);
                float cx = v.getTranslationX(), cy = v.getTranslationY();
                while (rem > 0f) {
                    float step = Math.min(0.008f, rem);
                    float ax = -stiffness * (cx - targetX) - damping * st.txVel;
                    float ay = -stiffness * (cy - targetY) - damping * st.tyVel;
                    st.txVel += ax * step;
                    st.tyVel += ay * step;
                    cx += st.txVel * step;
                    cy += st.tyVel * step;
                    rem -= step;
                }
                v.setTranslationX(cx);
                v.setTranslationY(cy);
                if (Math.abs(cx - targetX) < 0.45f && Math.abs(cy - targetY) < 0.45f
                        && Math.abs(st.txVel) < 8f && Math.abs(st.tyVel) < 8f) {
                    v.setTranslationX(targetX);
                    v.setTranslationY(targetY);
                    st.txVel = 0f;
                    st.tyVel = 0f;
                    if (onSettled != null) onSettled.run();
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
            }
        });
    }

    static void springAlpha(final View v, final float targetAlpha, final float stiffness,
                            final float damping, final Runnable onSettled) {
        if (v == null) return;
        final State st = state(v);
        final int gen = ++st.alphaGen;
        final long[] last = { 0L };
        final boolean[] seenAttached = { v.isAttachedToWindow() };
        final int[] waitAttach = { 0 };
        Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            public void doFrame(long frameTimeNanos) {
                if (st.alphaGen != gen) return;
                if (!v.isAttachedToWindow()) {
                    if (seenAttached[0] || ++waitAttach[0] > 6) {
                        v.setAlpha(targetAlpha);
                        st.alphaVel = 0f;
                        if (onSettled != null) onSettled.run();
                        return;
                    }
                    last[0] = frameTimeNanos;
                    Choreographer.getInstance().postFrameCallback(this);
                    return;
                }
                seenAttached[0] = true;
                float rem = frameDt(last, frameTimeNanos);
                float cur = v.getAlpha();
                while (rem > 0f) {
                    float step = Math.min(0.008f, rem);
                    float a = -stiffness * (cur - targetAlpha) - damping * st.alphaVel;
                    st.alphaVel += a * step;
                    cur += st.alphaVel * step;
                    if (cur <= 0f) {
                        cur = 0f;
                        if (st.alphaVel < 0f) st.alphaVel = 0f;
                    } else if (cur >= 1f) {
                        cur = 1f;
                        if (st.alphaVel > 0f) st.alphaVel = 0f;
                    }
                    rem -= step;
                }
                v.setAlpha(cur);
                if (Math.abs(cur - targetAlpha) < 0.01f && Math.abs(st.alphaVel) < 0.08f) {
                    v.setAlpha(targetAlpha);
                    st.alphaVel = 0f;
                    if (onSettled != null) onSettled.run();
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
            }
        });
    }

    static void springRotation(final View v, final float targetDeg, final float stiffness, final float damping) {
        if (v == null) return;
        final State st = state(v);
        final int gen = ++st.rotGen;
        final long[] last = { 0L };
        final boolean[] seenAttached = { v.isAttachedToWindow() };
        final int[] waitAttach = { 0 };
        Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            public void doFrame(long frameTimeNanos) {
                if (st.rotGen != gen) return;
                if (!v.isAttachedToWindow()) {
                    if (seenAttached[0] || ++waitAttach[0] > 6) {
                        v.setRotation(targetDeg);
                        st.rotVel = 0f;
                        return;
                    }
                    last[0] = frameTimeNanos;
                    Choreographer.getInstance().postFrameCallback(this);
                    return;
                }
                seenAttached[0] = true;
                float rem = frameDt(last, frameTimeNanos);
                float cur = v.getRotation();
                while (rem > 0f) {
                    float step = Math.min(0.008f, rem);
                    float a = -stiffness * (cur - targetDeg) - damping * st.rotVel;
                    st.rotVel += a * step;
                    cur += st.rotVel * step;
                    rem -= step;
                }
                v.setRotation(cur);
                if (Math.abs(cur - targetDeg) < 0.35f && Math.abs(st.rotVel) < 5f) {
                    v.setRotation(targetDeg);
                    st.rotVel = 0f;
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
            }
        });
    }

    static void springRotationY(final View v, final float targetDeg, final float stiffness,
                                final float damping, final Runnable onSettled) {
        if (v == null) return;
        float dens = v.getResources().getDisplayMetrics().density;
        v.setCameraDistance(4200f * dens);
        final State st = state(v);
        final int gen = ++st.rotYGen;
        final long[] last = { 0L };
        final boolean[] seenAttached = { v.isAttachedToWindow() };
        final int[] waitAttach = { 0 };
        Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            public void doFrame(long frameTimeNanos) {
                if (st.rotYGen != gen) return;
                if (!v.isAttachedToWindow()) {
                    if (seenAttached[0] || ++waitAttach[0] > 6) {
                        v.setRotationY(targetDeg);
                        st.ryVel = 0f;
                        if (onSettled != null) onSettled.run();
                        return;
                    }
                    last[0] = frameTimeNanos;
                    Choreographer.getInstance().postFrameCallback(this);
                    return;
                }
                seenAttached[0] = true;
                float rem = frameDt(last, frameTimeNanos);
                float cur = v.getRotationY();
                while (rem > 0f) {
                    float step = Math.min(0.008f, rem);
                    float a = -stiffness * (cur - targetDeg) - damping * st.ryVel;
                    st.ryVel += a * step;
                    cur += st.ryVel * step;
                    rem -= step;
                }
                v.setRotationY(cur);
                if (Math.abs(cur - targetDeg) < 0.45f && Math.abs(st.ryVel) < 8f) {
                    v.setRotationY(targetDeg);
                    st.ryVel = 0f;
                    if (onSettled != null) onSettled.run();
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
            }
        });
    }

    /** Subtle 3D tilt-and-settle swap for pills, badges, and theme cards. */
    static void flipSwap(final View v, final Runnable midpointSwap) {
        if (v == null) {
            if (midpointSwap != null) midpointSwap.run();
            return;
        }
        v.setRotationY(-28f);
        if (midpointSwap != null) midpointSwap.run();
        v.setScaleX(0.95f);
        v.setScaleY(0.95f);
        springRotationY(v, 0f, 680f, 28f, null);
        springScale(v, 1f, 820f, 30f);
    }

    static void springWidth(final View v, final int targetPx, final float stiffness, final float damping) {
        if (v == null) return;
        ViewGroup.LayoutParams initLp = v.getLayoutParams();
        if (initLp == null) return;
        final State st = state(v);
        final int gen = ++st.widthGen;
        final float[] curW = { Math.max(0f, initLp.width >= 0 ? initLp.width : v.getWidth()) };
        final long[] last = { 0L };
        final boolean[] seenAttached = { v.isAttachedToWindow() };
        final int[] waitAttach = { 0 };
        Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            public void doFrame(long frameTimeNanos) {
                if (st.widthGen != gen) return;
                if (!v.isAttachedToWindow()) {
                    if (seenAttached[0] || ++waitAttach[0] > 6) {
                        ViewGroup.LayoutParams lp = v.getLayoutParams();
                        if (lp != null) { lp.width = targetPx; v.setLayoutParams(lp); }
                        st.widthVel = 0f;
                        return;
                    }
                    last[0] = frameTimeNanos;
                    Choreographer.getInstance().postFrameCallback(this);
                    return;
                }
                seenAttached[0] = true;
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                if (lp == null) return;
                float rem = frameDt(last, frameTimeNanos);
                while (rem > 0f) {
                    float step = Math.min(0.008f, rem);
                    float a = -stiffness * (curW[0] - targetPx) - damping * st.widthVel;
                    st.widthVel += a * step;
                    curW[0] += st.widthVel * step;
                    if (curW[0] <= 0f) {
                        curW[0] = 0f;
                        if (st.widthVel < 0f) st.widthVel = 0f;
                    }
                    rem -= step;
                }
                lp.width = Math.round(curW[0]);
                v.setLayoutParams(lp);
                if (Math.abs(curW[0] - targetPx) < 0.7f && Math.abs(st.widthVel) < 10f) {
                    lp.width = targetPx;
                    v.setLayoutParams(lp);
                    st.widthVel = 0f;
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
            }
        });
    }

    static void springHeight(final View v, final int targetPx, final float stiffness,
                             final float damping, final Runnable onSettled) {
        if (v == null) return;
        ViewGroup.LayoutParams initLp = v.getLayoutParams();
        if (initLp == null) return;
        final State st = state(v);
        final int gen = ++st.heightGen;
        final float[] curH = { Math.max(0f, initLp.height >= 0 ? initLp.height : v.getHeight()) };
        final long[] last = { 0L };
        final boolean[] seenAttached = { v.isAttachedToWindow() };
        final int[] waitAttach = { 0 };
        Choreographer.getInstance().postFrameCallback(new Choreographer.FrameCallback() {
            public void doFrame(long frameTimeNanos) {
                if (st.heightGen != gen) return;
                if (!v.isAttachedToWindow()) {
                    if (seenAttached[0] || ++waitAttach[0] > 6) {
                        ViewGroup.LayoutParams lp = v.getLayoutParams();
                        if (lp != null) { lp.height = targetPx; v.setLayoutParams(lp); }
                        st.heightVel = 0f;
                        if (onSettled != null) onSettled.run();
                        return;
                    }
                    last[0] = frameTimeNanos;
                    Choreographer.getInstance().postFrameCallback(this);
                    return;
                }
                seenAttached[0] = true;
                ViewGroup.LayoutParams lp = v.getLayoutParams();
                if (lp == null) return;
                float rem = frameDt(last, frameTimeNanos);
                while (rem > 0f) {
                    float step = Math.min(0.008f, rem);
                    float a = -stiffness * (curH[0] - targetPx) - damping * st.heightVel;
                    st.heightVel += a * step;
                    curH[0] += st.heightVel * step;
                    if (curH[0] <= 0f) {
                        curH[0] = 0f;
                        if (st.heightVel < 0f) st.heightVel = 0f;
                    }
                    rem -= step;
                }
                lp.height = Math.round(curH[0]);
                v.setLayoutParams(lp);
                if (Math.abs(curH[0] - targetPx) < 0.7f && Math.abs(st.heightVel) < 10f) {
                    lp.height = targetPx;
                    v.setLayoutParams(lp);
                    st.heightVel = 0f;
                    if (onSettled != null) onSettled.run();
                } else {
                    Choreographer.getInstance().postFrameCallback(this);
                }
            }
        });
    }

    /** Tactile 120Hz press-down & spring-release without stealing click or scroll events. */
    static void attachPressSpring(final View v) {
        attachPressSpring(v, 0.972f);
    }

    static void attachPressSpring(final View v, final float pressedScale) {
        if (v == null) return;
        v.setOnTouchListener((view, ev) -> {
            int action = ev.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                springScale(view, pressedScale, 1100f, 38f);
            } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                springScale(view, 1f, 880f, 32f);
            }
            return false;
        });
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {}
            @Override public void onViewDetachedFromWindow(View view) {
                if (view.getScaleX() != 1f || view.getScaleY() != 1f) {
                    view.setScaleX(1f);
                    view.setScaleY(1f);
                }
            }
        });
    }
}
