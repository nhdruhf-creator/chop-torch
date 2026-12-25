import cn.chop.torch.ChopDetector;

/** Synthetic-trace checks for the double-chop detector. Run: see build.sh test step. */
public class DetectorTest {
    static int triggers;
    static int pulses;

    static ChopDetector newDetector(int sensitivity) {
        triggers = 0;
        pulses = 0;
        ChopDetector d = new ChopDetector(new ChopDetector.Listener() {
            public void onPulse(long t, float a, float g) { pulses++; }
            public void onDoubleChop(long t) { triggers++; }
        });
        d.setSensitivity(sensitivity);
        // Settle gravity: phone held still, gravity on +Y.
        for (int i = 0; i < 50; i++) {
            d.onGyro(0, 0, 0);
            d.onAccel(i * 20_000_000L, 0, 9.8f, 0);
        }
        return d;
    }

    /** One chop pulse starting at t0 (ns): 160 ms burst peaking at peakAccel. */
    static void chop(ChopDetector d, long t0, float peakAccel, float peakGyro) {
        for (int i = 0; i <= 12; i++) {
            long t = t0 + i * 20_000_000L;
            double phase = Math.PI * i / 12.0;
            float lin = (float) (peakAccel * Math.sin(phase));
            d.onGyro((float) (peakGyro * Math.sin(phase)), 0, 0);
            d.onAccel(t, 0, 9.8f, lin);
        }
        // Quiet gap so the pulse closes.
        for (int i = 13; i <= 16; i++) {
            d.onGyro(0, 0, 0);
            d.onAccel(t0 + i * 20_000_000L, 0, 9.8f, 0);
        }
    }

    static void check(String name, boolean cond) {
        System.out.println((cond ? "PASS " : "FAIL ") + name
                + " (pulses=" + pulses + " triggers=" + triggers + ")");
        if (!cond) System.exit(1);
    }

    public static void main(String[] args) {
        long s = 2_000_000_000L;

        ChopDetector d = newDetector(1);
        chop(d, s, 30, 6);
        chop(d, s + 450_000_000L, 30, 6);
        check("standard double chop triggers once", triggers == 1 && pulses == 2);

        d = newDetector(1);
        chop(d, s, 30, 6);
        check("single chop does not trigger", triggers == 0 && pulses == 1);

        d = newDetector(1);
        chop(d, s, 30, 6);
        chop(d, s + 1_600_000_000L, 30, 6);
        check("two chops too far apart do not trigger", triggers == 0);

        d = newDetector(1);
        chop(d, s, 10, 2);
        chop(d, s + 450_000_000L, 10, 2);
        check("gentle movement below threshold ignored", triggers == 0 && pulses == 0);

        d = newDetector(1);
        chop(d, s, 30, 0.5f);
        chop(d, s + 450_000_000L, 30, 0.5f);
        check("shake without rotation is not a chop", triggers == 0);

        d = newDetector(2);
        chop(d, s, 16, 3.2f);
        chop(d, s + 450_000_000L, 16, 3.2f);
        check("sensitive preset catches softer chop", triggers == 1);

        d = newDetector(0);
        chop(d, s, 20, 4.2f);
        chop(d, s + 450_000_000L, 20, 4.2f);
        check("anti-false preset rejects medium chop", triggers == 0);

        // Screen-off power-saving rate: same chop sampled at 25 Hz.
        d = newDetector(1);
        for (int rep = 0; rep < 2; rep++) {
            long t0 = s + rep * 500_000_000L;
            for (int i = 0; i <= 6; i++) {
                double phase = Math.PI * i / 6.0;
                d.onGyro((float) (6 * Math.sin(phase)), 0, 0);
                d.onAccel(t0 + i * 40_000_000L, 0, 9.8f, (float) (30 * Math.sin(phase)));
            }
            for (int i = 7; i <= 9; i++) {
                d.onGyro(0, 0, 0);
                d.onAccel(t0 + i * 40_000_000L, 0, 9.8f, 0);
            }
        }
        check("25 Hz screen-off sampling still triggers", triggers == 1);

        // Early trigger: fires as the second chop crosses the threshold,
        // before that pulse has finished.
        d = newDetector(1);
        chop(d, s, 30, 6);
        long t0 = s + 450_000_000L;
        for (int i = 0; i <= 4; i++) {
            double phase = Math.PI * i / 12.0;
            d.onGyro((float) (6 * Math.sin(phase)), 0, 0);
            d.onAccel(t0 + i * 20_000_000L, 0, 9.8f, (float) (30 * Math.sin(phase)));
        }
        check("early trigger fires mid-second-chop", triggers == 1);


        System.out.println("ALL TESTS PASS");
    }
}
