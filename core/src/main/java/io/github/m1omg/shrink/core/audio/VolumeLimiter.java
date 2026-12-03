package io.github.m1omg.shrink.core.audio;

/**
 * Makes sound louder or quieter, one frame (one sample per channel) at a time.
 *
 * <p>When the sound gets louder, a limiter keeps the peaks at {@link #CEILING}
 * (-1 dB, the usual headroom for lossy audio) instead of letting them be cut
 * off at full scale: the gain drops at once when a peak would go over, is held
 * for a moment and then comes back smoothly. All channels share one gain, so
 * the stereo picture does not shift. The desktop app does the same with
 * FFmpeg's alimiter filter.
 *
 * <p>Timing is in seconds and converted with the sample rate, so it behaves
 * the same at any rate.
 */
public final class VolumeLimiter {

    /** -1 dB of full scale. */
    public static final float CEILING = 0.891f;

    private static final double HOLD_SECONDS = 0.02;
    private static final double RELEASE_SECONDS = 0.1;

    private final float volume;
    private final boolean limits;
    private final int holdFrames;
    private final double release;
    private double gain = 1.0;
    private int hold;

    /**
     * @param volume     1.0 keeps the loudness, 0.5 halves it, 2.0 doubles it
     * @param sampleRate frames per second
     */
    public VolumeLimiter(double volume, int sampleRate) {
        this.volume = (float) Math.max(0.0, volume);
        this.limits = volume > 1.0;
        int rate = Math.max(1, sampleRate);
        this.holdFrames = (int) Math.round(HOLD_SECONDS * rate);
        this.release = 1.0 - Math.exp(-1.0 / (RELEASE_SECONDS * rate));
    }

    /** Whether this changes the sound at all. */
    public static boolean changes(double volume) {
        return Math.abs(volume - 1.0) > 0.005;
    }

    /**
     * Applies the volume to one frame in place.
     *
     * @param frame    samples of one frame, full scale is -1..1
     * @param channels how many of the values in {@code frame} are used
     */
    public void apply(float[] frame, int channels) {
        if (!limits) {
            for (int c = 0; c < channels; c++) {
                frame[c] *= volume;
            }
            return;
        }
        float peak = 0;
        for (int c = 0; c < channels; c++) {
            peak = Math.max(peak, Math.abs(frame[c]));
        }
        double loud = (double) peak * volume;
        double needed = loud > CEILING ? CEILING / loud : 1.0;
        if (needed <= gain) {
            gain = needed;
            hold = holdFrames;
        } else if (hold > 0) {
            hold--;
        } else {
            gain += (needed - gain) * release;
        }
        float g = (float) (volume * gain);
        for (int c = 0; c < channels; c++) {
            frame[c] *= g;
        }
    }
}
