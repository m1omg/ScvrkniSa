package io.github.m1omg.shrink.desktop.engine;

import io.github.m1omg.shrink.core.model.AudioStream;
import io.github.m1omg.shrink.core.model.CompressionPreset;
import io.github.m1omg.shrink.core.model.Container;
import io.github.m1omg.shrink.core.model.Job;
import io.github.m1omg.shrink.core.model.MediaInfo;
import io.github.m1omg.shrink.core.model.VideoStream;
import io.github.m1omg.shrink.core.plan.CompressionRequest;
import io.github.m1omg.shrink.core.plan.EncodingDefaults;
import io.github.m1omg.shrink.core.plan.JobPlanner;
import io.github.m1omg.shrink.core.plan.Plan;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CommandBuilderTest {

    @Test
    void displayRotationIsCounterClockwise() {
        assertEquals(0, CommandBuilder.displayRotation(0));
        assertEquals(-90, CommandBuilder.displayRotation(90));
        assertEquals(180, CommandBuilder.displayRotation(180));
        assertEquals(90, CommandBuilder.displayRotation(270));
    }

    @Test
    void frameRatesUseExactFractions() {
        assertEquals("30000/1001", CommandBuilder.frameRateExpression(29.97));
        assertEquals("24000/1001", CommandBuilder.frameRateExpression(23.976));
        assertEquals("30", CommandBuilder.frameRateExpression(30));
        assertEquals("12.500", CommandBuilder.frameRateExpression(12.5));
    }

    @Test
    void secondsNeverUseLocaleCommas() {
        java.util.Locale previous = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("sk-SK"));
            assertEquals("12.500", CommandBuilder.seconds(12.5));
        } finally {
            java.util.Locale.setDefault(previous);
        }
    }

    @Test
    void rotationFilters() {
        assertEquals("transpose=clock", CommandBuilder.rotationFilter(90));
        assertEquals("transpose=cclock", CommandBuilder.rotationFilter(270));
        assertEquals("hflip,vflip", CommandBuilder.rotationFilter(180));
    }

    @Test
    void probeRotationAndFractions() {
        Map<String, Object> stream = new HashMap<>();
        Map<String, Object> side = new HashMap<>();
        side.put("rotation", -90L);
        stream.put("side_data_list", Arrays.<Object>asList(side));
        assertEquals(90, ProbeParser.rotation(stream, new HashMap<>()));
        side.put("rotation", 90L);
        assertEquals(270, ProbeParser.rotation(stream, new HashMap<>()));
        Map<String, Object> tags = new HashMap<>();
        tags.put("rotate", "180");
        assertEquals(180, ProbeParser.rotation(new HashMap<>(), tags));
        assertEquals(29.97, ProbeParser.fraction("30000/1001"), 0.001);
        assertEquals(0, ProbeParser.fraction("0/0"), 0);
    }

    @Test
    void parsesEncoderAndFilterLists() {
        List<String> encoders = Arrays.asList("Encoders:", " V..... = Video", " ------",
                " V....D libx264              libx264 H.264 / AVC", " A....D aac                  AAC");
        assertEquals(2, FfmpegLocator.parseCodecList(encoders).size());
        List<String> filters = Arrays.asList("Filters:", "  T.. = Timeline support", "  A = Audio input/output",
                " ..C zscale            V->V       Apply resizing", " T.C hflip             V->V       Flip");
        assertEquals(2, FfmpegLocator.parseFilterList(filters).size());
    }

    private static FfmpegTools tools(String... filters) {
        return new FfmpegTools(Path.of("/f"), Path.of("/p"), FfmpegTools.Source.BUNDLED, "7.1",
                new HashSet<>(Arrays.asList("libx264", "libvpx-vp9", "libopus", "aac", "libmp3lame")),
                new HashSet<>(Arrays.asList(filters)), new HashSet<>(), null);
    }

    private static MediaInfo surroundClip() {
        return MediaInfo.builder().fileName("clip.mkv").location("/v/clip.mkv").sizeBytes(80_000_000)
                .durationSeconds(30).formatName("matroska,webm")
                .video(VideoStream.builder().index(0).codecName("h264").width(1920).height(1080).frameRate(25)
                        .bitrate(20_000_000).build())
                .addAudio(AudioStream.builder().index(1).codecName("ac3").sampleRate(48_000).channels(6)
                        .bitrate(448_000).build())
                .build();
    }

    private static List<String> lastPass(FfmpegTools tools, Job job) throws Exception {
        CommandBuilder.Commands c = new CommandBuilder(tools).build(job, Path.of("/v/clip.mkv"),
                Path.of("/v/out"), false);
        return c.passes().get(c.passes().size() - 1).args();
    }

    @Test
    void volumeGoesIntoTheOneAudioFilterChain() throws Exception {
        JobPlanner planner = new JobPlanner(EncodingDefaults.standard());
        Plan webm = planner.convert(surroundClip(), Container.WEBM);
        String surround = "aformat=channel_layouts=7.1|5.1|stereo|mono";

        List<String> louder = lastPass(tools("alimiter"), JobPlanner.withAudioVolume(webm, 1.5).job());
        assertEquals(1, Collections.frequency(louder, "-af"), "ffmpeg takes only one -af");
        assertEquals(surround + ",volume=1.50,alimiter=limit=0.891:level=0", louder.get(louder.indexOf("-af") + 1));

        List<String> quieter = lastPass(tools("alimiter"), JobPlanner.withAudioVolume(webm, 0.25).job());
        assertEquals(surround + ",volume=0.25", quieter.get(quieter.indexOf("-af") + 1), "no limiter when quieter");

        List<String> noLimiter = lastPass(tools(), JobPlanner.withAudioVolume(webm, 2.0).job());
        assertEquals(surround + ",volume=2.00", noLimiter.get(noLimiter.indexOf("-af") + 1));

        List<String> unchanged = lastPass(tools("alimiter"), webm.job());
        assertEquals(surround, unchanged.get(unchanged.indexOf("-af") + 1));
    }

    @Test
    void volumeNeverUsesLocaleCommas() throws Exception {
        java.util.Locale previous = java.util.Locale.getDefault();
        try {
            java.util.Locale.setDefault(java.util.Locale.forLanguageTag("sk-SK"));
            Plan mp4 = new JobPlanner(EncodingDefaults.standard()).compress(surroundClip(),
                    CompressionRequest.of(CompressionPreset.BALANCED));
            List<String> args = lastPass(tools("alimiter"), JobPlanner.withAudioVolume(mp4, 0.75).job());
            assertEquals("volume=0.75", args.get(args.indexOf("-af") + 1));
        } finally {
            java.util.Locale.setDefault(previous);
        }
    }
}
