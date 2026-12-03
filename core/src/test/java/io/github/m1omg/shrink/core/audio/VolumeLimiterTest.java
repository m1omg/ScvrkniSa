package io.github.m1omg.shrink.core.audio;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VolumeLimiterTest {

    private static final int RATE = 48_000;

    /** A 440 Hz tone whose amplitude follows {@code envelope}, through the limiter; returns the output. */
    private static float[][] run(double volume, double seconds, java.util.function.DoubleUnaryOperator envelope) {
        VolumeLimiter limiter = new VolumeLimiter(volume, RATE);
        int n = (int) (seconds * RATE);
        float[][] out = new float[2][n];
        float[] frame = new float[2];
        for (int i = 0; i < n; i++) {
            double t = (double) i / RATE;
            float s = (float) (envelope.applyAsDouble(t) * Math.sin(2 * Math.PI * 440 * t));
            frame[0] = s;
            frame[1] = s * 0.5f;
            limiter.apply(frame, 2);
            out[0][i] = frame[0];
            out[1][i] = frame[1];
        }
        return out;
    }

    private static float peak(float[] samples, int from, int to) {
        float p = 0;
        for (int i = from; i < to; i++) {
            p = Math.max(p, Math.abs(samples[i]));
        }
        return p;
    }

    @Test
    void quieterIsAPlainMultiplication() {
        float[][] out = run(0.5, 0.5, t -> 0.8);
        float[][] in = run(1.0, 0.5, t -> 0.8);
        for (int i = 0; i < in[0].length; i++) {
            assertEquals(in[0][i] * 0.5f, out[0][i], 1e-6);
        }
        assertFalse(VolumeLimiter.changes(1.0));
        assertTrue(VolumeLimiter.changes(0.5));
    }

    @Test
    void quietSoundGetsTheFullBoost() {
        // 0.3 doubled is 0.6, well under the ceiling: no limiting at all.
        float[][] in = run(1.0, 0.5, t -> 0.3);
        float[][] out = run(2.0, 0.5, t -> 0.3);
        assertEquals(peak(in[0], 0, in[0].length) * 2, peak(out[0], 0, out[0].length), 1e-4);
    }

    @Test
    void loudPeaksNeverGoOverTheCeiling() {
        // Swells between 0.2 and 0.9 of full scale; doubled it would reach 1.8.
        float[][] out = run(2.0, 4, t -> 0.55 + 0.35 * Math.sin(Math.PI * t));
        for (float[] channel : out) {
            assertTrue(peak(channel, 0, channel.length) <= VolumeLimiter.CEILING + 1e-6);
        }
        // The quiet parts (around 1.5 s, amplitude 0.2) are still twice as loud.
        int from = (int) (1.45 * RATE);
        int to = (int) (1.55 * RATE);
        assertEquals(0.4, peak(out[0], from, to), 0.03);
        // Both channels get the same gain, so their balance stays.
        for (int i = 0; i < out[0].length; i += 997) {
            assertEquals(out[0][i] * 0.5f, out[1][i], 1e-5);
        }
    }

    @Test
    void gainComesBackAfterALoudMoment() {
        // Loud for 0.2 s, then quiet: within half a second the quiet part is at the full boost again.
        float[][] out = run(2.0, 1, t -> t < 0.2 ? 0.9 : 0.2);
        assertEquals(0.4, peak(out[0], (int) (0.75 * RATE), RATE), 0.01);
    }

    @Test
    void behavesTheSameAtAnySampleRate() {
        for (int rate : new int[] {22_050, 44_100, 48_000, 96_000}) {
            VolumeLimiter limiter = new VolumeLimiter(2.0, rate);
            float[] frame = new float[1];
            // 0.2 s of a loud tone, then 0.3 s of a quiet one.
            float last = 0;
            for (int i = 0; i < rate / 2; i++) {
                double t = (double) i / rate;
                frame[0] = (float) ((t < 0.2 ? 0.9 : 0.2) * Math.sin(2 * Math.PI * 440 * t));
                limiter.apply(frame, 1);
                if (t > 0.45) {
                    last = Math.max(last, Math.abs(frame[0]));
                }
            }
            assertEquals(0.4, last, 0.02, "rate " + rate);
        }
    }
}
