package io.github.m1omg.shrink.android.media;

import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;

import io.github.m1omg.shrink.core.audio.VolumeLimiter;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Makes the sound louder or quieter in a Media3 export. Louder sound goes
 * through {@link VolumeLimiter}, so its peaks are held at -1 dB instead of
 * being clipped. Works with every little-endian PCM format a decoder gives.
 */
@OptIn(markerClass = UnstableApi.class)
final class VolumeAudioProcessor extends BaseAudioProcessor {

    private final double volume;
    private VolumeLimiter limiter;
    private float[] frame = new float[0];

    VolumeAudioProcessor(double volume) {
        this.volume = volume;
    }

    @Override
    protected AudioProcessor.AudioFormat onConfigure(AudioProcessor.AudioFormat input)
            throws AudioProcessor.UnhandledAudioFormatException {
        if (!VolumeLimiter.changes(volume)) {
            return AudioProcessor.AudioFormat.NOT_SET;
        }
        switch (input.encoding) {
            case C.ENCODING_PCM_8BIT:
            case C.ENCODING_PCM_16BIT:
            case C.ENCODING_PCM_24BIT:
            case C.ENCODING_PCM_32BIT:
            case C.ENCODING_PCM_FLOAT:
                return input;
            default:
                throw new AudioProcessor.UnhandledAudioFormatException(input);
        }
    }

    @Override
    protected void onFlush(AudioProcessor.StreamMetadata streamMetadata) {
        limiter = new VolumeLimiter(volume, inputAudioFormat.sampleRate);
        if (frame.length < inputAudioFormat.channelCount) {
            frame = new float[inputAudioFormat.channelCount];
        }
    }

    @Override
    public void queueInput(ByteBuffer inputBuffer) {
        int bytesPerFrame = inputAudioFormat.bytesPerFrame;
        int frames = inputBuffer.remaining() / bytesPerFrame;
        if (frames == 0) {
            return;
        }
        if (limiter == null) {
            onFlush(AudioProcessor.StreamMetadata.DEFAULT);
        }
        int channels = inputAudioFormat.channelCount;
        int encoding = inputAudioFormat.encoding;
        ByteBuffer in = inputBuffer.slice().order(ByteOrder.LITTLE_ENDIAN);
        ByteBuffer out = replaceOutputBuffer(frames * bytesPerFrame).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < frames; i++) {
            for (int c = 0; c < channels; c++) {
                frame[c] = read(in, encoding);
            }
            limiter.apply(frame, channels);
            for (int c = 0; c < channels; c++) {
                write(out, encoding, frame[c]);
            }
        }
        inputBuffer.position(inputBuffer.position() + frames * bytesPerFrame);
        out.flip();
    }

    @Override
    protected void onReset() {
        limiter = null;
    }

    private static float read(ByteBuffer in, int encoding) {
        switch (encoding) {
            case C.ENCODING_PCM_8BIT:
                return ((in.get() & 0xFF) - 128) / 128f;
            case C.ENCODING_PCM_24BIT: {
                int low = in.get() & 0xFF;
                int mid = in.get() & 0xFF;
                int high = in.get(); // keeps the sign
                return ((high << 16) | (mid << 8) | low) / 8_388_608f;
            }
            case C.ENCODING_PCM_32BIT:
                return (float) (in.getInt() / 2_147_483_648.0);
            case C.ENCODING_PCM_FLOAT:
                return in.getFloat();
            case C.ENCODING_PCM_16BIT:
            default:
                return in.getShort() / 32_768f;
        }
    }

    private static void write(ByteBuffer out, int encoding, float value) {
        switch (encoding) {
            case C.ENCODING_PCM_8BIT:
                out.put((byte) (clamp(Math.round(value * 128f), -128, 127) + 128));
                break;
            case C.ENCODING_PCM_24BIT: {
                int s = clamp(Math.round(value * 8_388_608f), -8_388_608, 8_388_607);
                out.put((byte) s);
                out.put((byte) (s >> 8));
                out.put((byte) (s >> 16));
                break;
            }
            case C.ENCODING_PCM_32BIT:
                out.putInt((int) Math.max(Integer.MIN_VALUE,
                        Math.min(Integer.MAX_VALUE, Math.round(value * 2_147_483_648.0))));
                break;
            case C.ENCODING_PCM_FLOAT:
                out.putFloat(value);
                break;
            case C.ENCODING_PCM_16BIT:
            default:
                out.putShort((short) clamp(Math.round(value * 32_768f), -32_768, 32_767));
                break;
        }
    }

    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }
}
