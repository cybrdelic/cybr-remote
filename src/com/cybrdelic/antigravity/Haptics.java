package com.cybrdelic.antigravity;

import android.content.Context;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.os.VibratorManager;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * Composed linear-actuator haptic signatures matching Opportunity Radar.
 */
final class Haptics {
    private final Vibrator vibrator;
    private final boolean hasClick;
    private final boolean hasTick;
    private final boolean hasLowTick;
    private final boolean hasQuickRise;
    private final boolean hasQuickFall;

    Haptics(Context ctx) {
        Vibrator v = null;
        if (Build.VERSION.SDK_INT >= 31) {
            VibratorManager vm = (VibratorManager) ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE);
            if (vm != null) v = vm.getDefaultVibrator();
        } else {
            v = resolveLegacyVibrator(ctx);
        }
        vibrator = (v != null && v.hasVibrator()) ? v : null;
        boolean click = false, tick = false, lowTick = false, qRise = false, qFall = false;
        if (vibrator != null && Build.VERSION.SDK_INT >= 30) {
            try {
                if (Build.VERSION.SDK_INT >= 31) {
                    boolean[] sup = vibrator.arePrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_CLICK,
                        VibrationEffect.Composition.PRIMITIVE_TICK,
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                        VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                        VibrationEffect.Composition.PRIMITIVE_QUICK_FALL);
                    if (sup != null && sup.length >= 5) {
                        click = sup[0]; tick = sup[1]; lowTick = sup[2]; qRise = sup[3]; qFall = sup[4];
                    }
                } else {
                    boolean[] sup = vibrator.arePrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_CLICK,
                        VibrationEffect.Composition.PRIMITIVE_TICK,
                        VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                        VibrationEffect.Composition.PRIMITIVE_QUICK_FALL);
                    if (sup != null && sup.length >= 4) {
                        click = sup[0]; tick = sup[1]; qRise = sup[2]; qFall = sup[3];
                    }
                }
            } catch (Exception ignored) {}
        }
        hasClick = click;
        hasTick = tick;
        hasLowTick = lowTick;
        hasQuickRise = qRise;
        hasQuickFall = qFall;
    }

    void touchDown(View v) {
        int prim = hasLowTick ? VibrationEffect.Composition.PRIMITIVE_LOW_TICK
            : (hasTick ? VibrationEffect.Composition.PRIMITIVE_TICK : -1);
        if (prim < 0 || !playPrimitive(prim, hasLowTick ? 0.34f : 0.25f)) {
            fallback(v, HapticFeedbackConstants.CLOCK_TICK);
        }
    }

    void tick(View v) {
        int prim = hasTick ? VibrationEffect.Composition.PRIMITIVE_TICK
            : (hasClick ? VibrationEffect.Composition.PRIMITIVE_CLICK : -1);
        if (prim < 0 || !playPrimitive(prim, hasTick ? 0.56f : 0.35f)) {
            fallback(v, HapticFeedbackConstants.VIRTUAL_KEY);
        }
    }

    void confirm(View v) {
        if (vibrator != null && Build.VERSION.SDK_INT >= 30) {
            int p1 = hasLowTick ? VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                : (hasTick ? VibrationEffect.Composition.PRIMITIVE_TICK : -1);
            int p2 = hasQuickRise ? VibrationEffect.Composition.PRIMITIVE_QUICK_RISE
                : (hasClick ? VibrationEffect.Composition.PRIMITIVE_CLICK : -1);
            if (p1 >= 0 && p2 >= 0) {
                try {
                    VibrationEffect.Composition c = VibrationEffect.startComposition();
                    c.addPrimitive(p1, 0.45f, 0);
                    c.addPrimitive(p2, 0.65f, 18);
                    vibrate(c.compose());
                    return;
                } catch (Exception ignored) {}
            }
        }
        fallback(v, HapticFeedbackConstants.CONFIRM);
    }

    void dismiss(View v) {
        if (vibrator != null && Build.VERSION.SDK_INT >= 30) {
            int p1 = hasQuickFall ? VibrationEffect.Composition.PRIMITIVE_QUICK_FALL
                : (hasTick ? VibrationEffect.Composition.PRIMITIVE_TICK : -1);
            int p2 = hasLowTick ? VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                : (hasTick ? VibrationEffect.Composition.PRIMITIVE_TICK : -1);
            if (p1 >= 0 && p2 >= 0) {
                try {
                    VibrationEffect.Composition c = VibrationEffect.startComposition();
                    c.addPrimitive(p1, 0.52f, 0);
                    c.addPrimitive(p2, 0.36f, 14);
                    vibrate(c.compose());
                    return;
                } catch (Exception ignored) {}
            }
        }
        fallback(v, HapticFeedbackConstants.VIRTUAL_KEY);
    }

    void connected(View v) {
        if (vibrator != null && Build.VERSION.SDK_INT >= 30) {
            int p1 = hasLowTick ? VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                : (hasTick ? VibrationEffect.Composition.PRIMITIVE_TICK : -1);
            int p2 = hasTick ? VibrationEffect.Composition.PRIMITIVE_TICK
                : (hasClick ? VibrationEffect.Composition.PRIMITIVE_CLICK : -1);
            if (p1 >= 0 && p2 >= 0) {
                try {
                    VibrationEffect.Composition c = VibrationEffect.startComposition();
                    c.addPrimitive(p1, 0.35f, 0);
                    c.addPrimitive(p2, 0.62f, 24);
                    vibrate(c.compose());
                    return;
                } catch (Exception ignored) {}
            }
        }
        fallback(v, HapticFeedbackConstants.CONFIRM);
    }

    void launch(View v) {
        if (vibrator != null && hasTick && hasClick && Build.VERSION.SDK_INT >= 30) {
            try {
                VibrationEffect.Composition c = VibrationEffect.startComposition();
                c.addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.48f, 0);
                c.addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.66f, 16);
                vibrate(c.compose());
                return;
            } catch (Exception ignored) {}
        }
        fallback(v, HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private boolean playPrimitive(int primitive, float scale) {
        if (vibrator == null || Build.VERSION.SDK_INT < 30) return false;
        try {
            VibrationEffect fx = VibrationEffect.startComposition()
                .addPrimitive(primitive, Math.max(0.1f, Math.min(1f, scale)), 0)
                .compose();
            vibrate(fx);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private void vibrate(VibrationEffect fx) {
        if (vibrator == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                vibrator.vibrate(fx, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
            } else {
                vibrator.vibrate(fx);
            }
        } catch (Exception ignored) {}
    }

    @SuppressWarnings("deprecation")
    private static Vibrator resolveLegacyVibrator(Context ctx) {
        return (Vibrator) ctx.getSystemService(Context.VIBRATOR_SERVICE);
    }

    private void fallback(View v, int code) {
        if (v != null) {
            v.performHapticFeedback(code, HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING);
        }
    }
}
