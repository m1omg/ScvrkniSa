package io.github.m1omg.shrink.android.media;

import androidx.annotation.OptIn;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.common.audio.ToInt16PcmAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import java.util.Arrays;
import java.util.List;

/**
 * Mixes sound down to fewer channels in a Media3 export: surround to stereo, or
 * stereo to mono for very small files. Never mixes up; sound that already has
 * few enough channels passes through untouched.
 */
@OptIn(markerClass = UnstableApi.class)
final class ChannelDownmix {

    /** Media3 knows the speaker layouts up to 5.1; wider ones are mixed evenly. */
    private static final int KNOWN_LAYOUTS = 6;
    private static final int MAX_CHANNELS = 8;

    private ChannelDownmix() {
    }

    /**
     * Processors that leave at most {@code channels} (1 or 2) channels. The mixer
     * needs 16-bit or float samples, so other sample formats are converted first.
     */
    static List<AudioProcessor> to(int channels) {
        ChannelMixingAudioProcessor mixer = new ChannelMixingAudioProcessor();
        for (int in = 1; in <= MAX_CHANNELS; in++) {
            mixer.putChannelMixingMatrix(matrix(in, Math.min(in, channels)));
        }
        return Arrays.asList(new ToInt16PcmAudioProcessor(), mixer);
    }

    /** How {@code in} channels become {@code out} channels (out ≤ in). */
    static ChannelMixingMatrix matrix(int in, int out) {
        if (in == out) {
            float[] identity = new float[in * in];
            for (int i = 0; i < in; i++) {
                identity[i * in + i] = 1f;
            }
            return new ChannelMixingMatrix(in, in, identity);
        }
        ChannelMixingMatrix mix;
        if (in <= KNOWN_LAYOUTS) {
            // The same weights Android uses when it plays surround sound on two speakers.
            mix = ChannelMixingMatrix.createForConstantPower(in, out);
        } else {
            float[] even = new float[in * out];
            Arrays.fill(even, 1f / in);
            mix = new ChannelMixingMatrix(in, out, even);
        }
        // Those weights add up to more than 1, so loud passages could clip in 16-bit
        // samples; scale them so an output channel never exceeds full scale.
        float loudest = 0f;
        for (int o = 0; o < out; o++) {
            float sum = 0f;
            for (int i = 0; i < in; i++) {
                sum += mix.getMixingCoefficient(i, o);
            }
            loudest = Math.max(loudest, sum);
        }
        return loudest > 1f ? mix.scaleBy(1f / loudest) : mix;
    }
}
