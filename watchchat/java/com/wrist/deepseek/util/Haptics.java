package com.wrist.deepseek.util;

import android.content.Context;
import android.os.Build;
import android.os.VibrationEffect;
import android.os.Vibrator;

/** Small, crisp haptics tuned for watch linear motors. */
public final class Haptics {
    private Haptics() {
    }

    public static void soft(Context c) {
        pulse(c, 5, 50);
    }

    /**
     * A crown-detent style tick: short, dry and granular, like one notch of a
     * rotating watch crown. CLOCK_TICK is the platform's own detent effect.
     */
    private static void pulse(Context c, int ms, int amp) {
        try {
            Vibrator v = vibrator(c);
            if (v == null) return;
            if (Build.VERSION.SDK_INT >= 26 && hasAmplitude(v)) {
                v.vibrate(VibrationEffect.createWaveform(new long[]{0, ms}, new int[]{0, amp}, -1));
            } else if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                v.vibrate(ms);
            }
        } catch (Throwable ignored) {
        }
    }

    private static Vibrator vibrator(Context c) {
        Vibrator v = (Vibrator) c.getSystemService(Context.VIBRATOR_SERVICE);
        return v != null && v.hasVibrator() ? v : null;
    }

    private static boolean hasAmplitude(Vibrator v) {
        try {
            return v.hasAmplitudeControl();
        } catch (Throwable t) {
            return false;
        }
    }
}
