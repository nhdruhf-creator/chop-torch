package cn.chop.torch;

/**
 * Pure-Java double-chop detector (no Android imports, unit-testable).
 *
 * A "chop pulse" is a sharp linear-acceleration peak (gravity removed)
 * together with a fast rotation (gyro). Two pulses 220-950 ms apart
 * count as one double-chop. A cooldown after each trigger and a
 * refractory gap between pulses guard against walking / shaking
 * being read as repeated chops.
 */
public final class ChopDetector {

    public interface Listener {
        void onPulse(long peakTimeNs, float peakAccel, float peakGyro);
        void onDoubleChop(long timeNs);
        default void onReject(String reason, float peakAccel, float peakGyro) {}
    }

    // Sensitivity presets: {accelThreshold m/s^2, gyroThreshold rad/s}
    public static final float[][] PRESETS = {
            {22f, 4.6f},   // 0 防误触
            {15f, 3.2f},   // 1 标准
            {9f, 1.8f},    // 2 灵敏
    };

    private static final long MIN_PULSE_GAP_NS = 120_000_000L;
    private static final long MIN_INTERVAL_NS = 160_000_000L;
    private static final long MAX_INTERVAL_NS = 1_100_000_000L;
    private static final long COOLDOWN_NS = 800_000_000L;
    private static final long PULSE_TIMEOUT_NS = 300_000_000L;
    // A real chop peaks fast; walking swing / pocket jostle rises slowly.
    private static final long MAX_RISE_NS = 320_000_000L;
    // Walking swing stays above half-threshold far longer than a chop.
    private static final long MAX_PULSE_WIDTH_NS = 520_000_000L;

    private final Listener listener;
    private float accelThreshold;
    private float gyroThreshold;
    private boolean gyroAvailable = true;

    // Gravity estimate (slow low-pass).
    private float gx, gy, gz;
    private boolean gravityInit;
    private long lastAccelNs = -1;

    // Latest gyro magnitude.
    private float gyroMag;
    private float gyroX, gyroY, gyroZ;
    private float pulseStartGx, pulseStartGy, pulseStartGz;
    private float peakPitchRatio;

    // Current pulse tracking.
    private boolean inPulse;
    private boolean triggeredThisPulse;
    private long pulseStartNs;
    private long peakTimeNs;
    private float peakAccel;
    private float peakGyro;

    private long lastPulsePeakNs = -1;
    private long cooldownUntilNs = -1;

    // Diagnostics for the UI.
    public volatile float lastLinearMag;
    public volatile float recentPeakAccel;
    public volatile float recentPeakGyro;
    public volatile int pulseCount;
    public volatile int triggerCount;
    private long lastDecayNs;

    public ChopDetector(Listener listener) {
        this.listener = listener;
        setSensitivity(1);
    }

    private int presetIndex = 1;
    // Self-learning: EMA of the user's successful chop peaks.
    public volatile float learnedAccel;
    public volatile float learnedGyro;
    public volatile int learnedSamples;
    public volatile boolean learning = true;

    public void setSensitivity(int preset) {
        presetIndex = Math.max(0, Math.min(PRESETS.length - 1, preset));
        applyThresholds();
    }

    private void applyThresholds() {
        float baseA = PRESETS[presetIndex][0];
        float baseG = PRESETS[presetIndex][1];
        if (learning && learnedSamples >= 3 && learnedAccel > 0) {
            // Threshold at ~45% of the user's typical peak, bounded so
            // learning can never make it absurdly loose or tight.
            accelThreshold = clamp(learnedAccel * 0.45f, baseA * 0.55f, baseA * 1.15f);
            gyroThreshold = clamp(learnedGyro * 0.45f, baseG * 0.55f, baseG * 1.15f);
        } else {
            accelThreshold = baseA;
            gyroThreshold = baseG;
        }
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public float accelThreshold() { return accelThreshold; }
    public float gyroThreshold() { return gyroThreshold; }

    /** Record one successful chop pulse for self-learning. */
    public void learn(float peakA, float peakG) {
        if (!learning || peakA <= 0) return;
        float w = learnedSamples == 0 ? 1f : 0.25f;
        learnedAccel += w * (peakA - learnedAccel);
        learnedGyro += w * (peakG - learnedGyro);
        learnedSamples++;
        applyThresholds();
    }

    public void restoreLearned(float a, float g, int samples) {
        learnedAccel = a;
        learnedGyro = g;
        learnedSamples = samples;
        applyThresholds();
    }

    public void setGyroAvailable(boolean available) {
        gyroAvailable = available;
    }

    public void onGyro(float x, float y, float z) {
        gyroX = x; gyroY = y; gyroZ = z;
        gyroMag = (float) Math.sqrt(x * x + y * y + z * z);
    }

    // A chop pitches around the X axis (top of phone tilts forward/back).
    // Flipping the phone over rolls around Y or spins around Z.
    private boolean pitchDominant() {
        return !gyroAvailable || gyroMag < 0.1f
                || Math.abs(gyroX) >= gyroMag * 0.45f;
    }

    public void onAccel(long timeNs, float x, float y, float z) {
        if (!gravityInit) {
            gx = x; gy = y; gz = z;
            gravityInit = true;
            lastAccelNs = timeNs;
            return;
        }
        // Slow gravity tracking so a fast chop stays in the linear part.
        // Time-based so 50 Hz (screen on) and 25 Hz (screen off, power
        // saving) behave the same.
        double dt = lastAccelNs < 0 ? 0.02 : (timeNs - lastAccelNs) / 1e9;
        lastAccelNs = timeNs;
        dt = Math.max(0.001, Math.min(0.2, dt));
        float alpha = (float) (1 - Math.exp(-dt / 0.45));
        gx += alpha * (x - gx);
        gy += alpha * (y - gy);
        gz += alpha * (z - gz);
        float lx = x - gx, ly = y - gy, lz = z - gz;
        float mag = (float) Math.sqrt(lx * lx + ly * ly + lz * lz);
        lastLinearMag = mag;
        if (timeNs - lastDecayNs > 500_000_000L) {
            lastDecayNs = timeNs;
            recentPeakAccel *= 0.5f;
            recentPeakGyro *= 0.5f;
        }
        if (mag > recentPeakAccel) recentPeakAccel = mag;
        if (gyroMag > recentPeakGyro) recentPeakGyro = gyroMag;

        boolean gyroOk = !gyroAvailable || gyroMag >= gyroThreshold * 0.75f;

        if (!inPulse) {
            if (mag >= accelThreshold && gyroOk
                    && timeNs >= cooldownUntilNs
                    && (lastPulsePeakNs < 0 || timeNs - lastPulsePeakNs >= MIN_PULSE_GAP_NS)) {
                inPulse = true;
                triggeredThisPulse = false;
                pulseStartNs = timeNs;
                peakTimeNs = timeNs;
                peakAccel = mag;
                peakGyro = gyroMag;
                pulseStartGx = gx; pulseStartGy = gy; pulseStartGz = gz;
                peakPitchRatio = gyroMag > 0.1f
                        ? Math.abs(gyroX) / gyroMag : 1f;
                // Early trigger: a second pulse crossing the full threshold
                // with full rotation speed, inside the double-chop window,
                // is already a chop. Firing now instead of waiting for the
                // pulse to end cuts ~100-200 ms of felt delay.
                if (lastPulsePeakNs > 0 && gyroMag >= gyroThreshold && pitchDominant()) {
                    long sinceFirst = timeNs - lastPulsePeakNs;
                    if (sinceFirst >= 120_000_000L && sinceFirst <= 1_100_000_000L) {
                        triggeredThisPulse = true;
                        lastPulsePeakNs = -1;
                        cooldownUntilNs = timeNs + COOLDOWN_NS;
                        pulseCount++;
                        triggerCount++;
                        learn(mag, gyroMag);
                        listener.onPulse(timeNs, mag, gyroMag);
                        listener.onDoubleChop(timeNs);
                    }
                }
            }
            return;
        }

        if (mag > peakAccel) {
            peakAccel = mag;
            peakTimeNs = timeNs;
        }
        if (gyroMag > peakGyro) peakGyro = gyroMag;
        if (gyroMag > 0.1f) {
            float r = Math.abs(gyroX) / gyroMag;
            if (r > peakPitchRatio) peakPitchRatio = r;
        }

        boolean fell = mag < accelThreshold * 0.65f;
        boolean timedOut = timeNs - pulseStartNs > PULSE_TIMEOUT_NS;
        if (fell || timedOut) {
            inPulse = false;
            finishPulse(timeNs);
        }
    }

    private void finishPulse(long endNs) {
        if (triggeredThisPulse) {
            triggeredThisPulse = false;
            return;
        }
        // The rotation must also have been fast at some point in the pulse;
        // pure shaking / dropping without rotation is not a chop.
        if (gyroAvailable && peakPitchRatio < 0.45f) {
            listener.onReject("翻转动作", peakAccel, peakGyro);
            return;
        }
        // Gravity direction flipped during the pulse = phone turned over.
        float g0 = (float) Math.sqrt(pulseStartGx * pulseStartGx
                + pulseStartGy * pulseStartGy + pulseStartGz * pulseStartGz);
        float g1 = (float) Math.sqrt(gx * gx + gy * gy + gz * gz);
        if (g0 > 1f && g1 > 1f) {
            float dot = (pulseStartGx * gx + pulseStartGy * gy
                    + pulseStartGz * gz) / (g0 * g1);
            if (dot < 0.2f) {
                listener.onReject("翻转动作", peakAccel, peakGyro);
                return;
            }
        }
        if (gyroAvailable && peakGyro < gyroThreshold) {
            listener.onReject("旋转不够", peakAccel, peakGyro);
            return;
        }
        if (peakTimeNs - pulseStartNs > MAX_RISE_NS) {
            listener.onReject("上升太慢" + (peakTimeNs - pulseStartNs) / 1_000_000 + "ms",
                    peakAccel, peakGyro);
            return;
        }
        if (endNs - pulseStartNs > MAX_PULSE_WIDTH_NS) {
            listener.onReject("脉冲太宽" + (endNs - pulseStartNs) / 1_000_000 + "ms",
                    peakAccel, peakGyro);
            return;
        }
        pulseCount++;
        listener.onPulse(peakTimeNs, peakAccel, peakGyro);

        if (lastPulsePeakNs > 0) {
            long interval = peakTimeNs - lastPulsePeakNs;
            if (interval >= MIN_INTERVAL_NS && interval <= MAX_INTERVAL_NS) {
                lastPulsePeakNs = -1;
                cooldownUntilNs = peakTimeNs + COOLDOWN_NS;
                triggerCount++;
                learn(peakAccel, peakGyro);
                listener.onDoubleChop(peakTimeNs);
                return;
            }
        }
        lastPulsePeakNs = peakTimeNs;
    }

    /** Decay the diagnostic peaks so the UI shows recent, not all-time, values. */
    public void decayPeaks() {
        recentPeakAccel *= 0.85f;
        recentPeakGyro *= 0.85f;
    }
}
