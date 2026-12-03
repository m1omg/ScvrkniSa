package io.github.m1omg.shrink.android.media;

import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.os.Build;

import androidx.media3.common.MimeTypes;

import io.github.m1omg.shrink.core.model.AudioCodec;
import io.github.m1omg.shrink.core.model.Container;
import io.github.m1omg.shrink.core.model.VideoCodec;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Which codecs this phone can encode (hardware or software MediaCodec encoders), and how. */
public final class EncoderSupport {

    private static Set<String> encoderTypes;

    private EncoderSupport() {
    }

    private static synchronized Set<String> types() {
        if (encoderTypes == null) {
            Set<String> set = new HashSet<>();
            for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                if (!info.isEncoder()) {
                    continue;
                }
                for (String type : info.getSupportedTypes()) {
                    set.add(type.toLowerCase(Locale.ROOT));
                }
            }
            encoderTypes = set;
        }
        return encoderTypes;
    }

    /**
     * Whether to ask for a constant bitrate (CBR) when encoding {@code mime}.
     * Encoders keep to a constant bitrate much more strictly than to the default
     * variable one, which matters when a size is promised. Asked only when a
     * hardware encoder offers it (a software encoder would be slow), and not on
     * phones with a MediaTek chip: some of their encoders are reported to handle
     * it badly, so Shrink! keeps the variable bitrate there to be safe.
     */
    public static boolean constantBitrateAdvisable(String mime) {
        return !isMediaTek() && hardwareConstantBitrate(mime);
    }

    /** Whether a hardware encoder for {@code mime} (not a MediaTek one) offers constant bitrate. */
    static boolean hardwareConstantBitrate(String mime) {
        for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
            if (!info.isEncoder() || info.isSoftwareOnly() || isMediaTekCodec(info.getName())) {
                continue;
            }
            for (String type : info.getSupportedTypes()) {
                if (!type.equalsIgnoreCase(mime)) {
                    continue;
                }
                try {
                    MediaCodecInfo.EncoderCapabilities caps = info.getCapabilitiesForType(type).getEncoderCapabilities();
                    if (caps != null && caps.isBitrateModeSupported(
                            MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_CBR)) {
                        return true;
                    }
                } catch (IllegalArgumentException ignored) {
                    // this encoder cannot describe itself; try the next one
                }
            }
        }
        return false;
    }

    private static Boolean mediaTek;

    /** Whether this phone is built on a MediaTek chip. */
    public static synchronized boolean isMediaTek() {
        if (mediaTek == null) {
            boolean found = false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                found = isMediaTekName(Build.SOC_MANUFACTURER) || isMediaTekName(Build.SOC_MODEL);
            }
            found = found || isMediaTekName(Build.HARDWARE) || isMediaTekName(Build.BOARD);
            if (!found) {
                for (MediaCodecInfo info : new MediaCodecList(MediaCodecList.REGULAR_CODECS).getCodecInfos()) {
                    if (info.isEncoder() && isMediaTekCodec(info.getName())) {
                        found = true;
                        break;
                    }
                }
            }
            mediaTek = found;
        }
        return mediaTek;
    }

    /** "MediaTek", "mt6789", "MT6877V/ZA"... */
    static boolean isMediaTekName(String name) {
        if (name == null) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        return n.contains("mediatek") || n.matches("mt\\d{4}.*");
    }

    /** MediaTek's own codecs are named c2.mtk.* or OMX.MTK.*. */
    static boolean isMediaTekCodec(String codecName) {
        String n = codecName == null ? "" : codecName.toLowerCase(Locale.ROOT);
        return n.startsWith("c2.mtk.") || n.startsWith("omx.mtk.");
    }

    public static String mimeOf(VideoCodec codec) {
        switch (codec) {
            case H265:
                return MimeTypes.VIDEO_H265;
            case VP9:
                return MimeTypes.VIDEO_VP9;
            case AV1:
                return MimeTypes.VIDEO_AV1;
            case H264:
            default:
                return MimeTypes.VIDEO_H264;
        }
    }

    public static String mimeOf(AudioCodec codec) {
        switch (codec) {
            case OPUS:
                return MimeTypes.AUDIO_OPUS;
            case MP3:
                return MimeTypes.AUDIO_MPEG;
            case AAC:
            default:
                return MimeTypes.AUDIO_AAC;
        }
    }

    public static boolean canEncode(VideoCodec codec) {
        return types().contains(mimeOf(codec));
    }

    public static boolean canEncode(AudioCodec codec) {
        if (codec == AudioCodec.MP3) {
            return true; // our own encoder
        }
        return types().contains(mimeOf(codec));
    }

    /** Video codecs that can be encoded, H.264 first. */
    public static List<VideoCodec> videoCodecs() {
        List<VideoCodec> list = new ArrayList<>();
        for (VideoCodec c : VideoCodec.values()) {
            if (canEncode(c)) {
                list.add(c);
            }
        }
        if (list.isEmpty()) {
            list.add(VideoCodec.H264);
        }
        return list;
    }

    /** Containers Shrink! can write on this phone. WEBM needs VP9 (or VP8) and Opus encoders. */
    public static boolean canWrite(Container container) {
        if (container == Container.WEBM) {
            return (canEncode(VideoCodec.VP9) || types().contains(MimeTypes.VIDEO_VP8)) && canEncode(AudioCodec.OPUS);
        }
        return true;
    }
}
