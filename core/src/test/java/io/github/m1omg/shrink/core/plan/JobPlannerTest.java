package io.github.m1omg.shrink.core.plan;

import io.github.m1omg.shrink.core.model.AudioCodec;
import io.github.m1omg.shrink.core.model.AudioFileFormat;
import io.github.m1omg.shrink.core.model.CompressionPreset;
import io.github.m1omg.shrink.core.model.Container;
import io.github.m1omg.shrink.core.model.Job;
import io.github.m1omg.shrink.core.model.MediaInfo;
import io.github.m1omg.shrink.core.model.RateControl;
import io.github.m1omg.shrink.core.model.TimeRange;
import io.github.m1omg.shrink.core.model.VideoCodec;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class JobPlannerTest {

    private final JobPlanner planner = new JobPlanner(EncodingDefaults.standard());

    @Test
    void presetsAreOrderedAndSmallerThanTheOriginal() {
        MediaInfo src = TestMedia.example720p();
        List<Plan> plans = planner.presetPlans(src, 0, null);
        Plan high = plans.get(CompressionPreset.HIGH_QUALITY.ordinal());
        Plan balanced = plans.get(CompressionPreset.BALANCED.ordinal());
        Plan small = plans.get(CompressionPreset.SMALL_FILE.ordinal());

        assertTrue(high.estimatedBytes() < src.sizeBytes(), "high quality must still shrink the file");
        assertTrue(balanced.estimatedBytes() < high.estimatedBytes());
        assertTrue(small.estimatedBytes() < balanced.estimatedBytes());
        assertTrue(high.reductionPercent() > 10 && high.reductionPercent() < 50, "high: " + high.reductionPercent());
        assertTrue(balanced.reductionPercent() > 30 && balanced.reductionPercent() < 70,
                "balanced: " + balanced.reductionPercent());
        assertTrue(small.reductionPercent() > 55 && small.reductionPercent() < 92, "small: " + small.reductionPercent());
        assertEquals(RateControl.TWO_PASS, balanced.job().video().rateControl());
        assertEquals(VideoCodec.H264, balanced.job().video().codec());
        assertFalse(balanced.job().isScaled(), "720p stays 720p");
    }

    @Test
    void targetSizeIsHonoured() {
        MediaInfo src = TestMedia.example720p();
        long target = 2_000_000;
        Plan plan = planner.compress(src, CompressionRequest.targetSize(target));
        assertTrue(plan.feasible());
        assertTrue(plan.estimatedBytes() <= target, "estimate " + plan.estimatedBytes());
        assertTrue(plan.estimatedBytes() > target * 0.93, "estimate " + plan.estimatedBytes());
        assertEquals(RateControl.TWO_PASS, plan.job().video().rateControl());
    }

    @Test
    void impossibleTargetsAreReported() {
        MediaInfo src = TestMedia.example720p();
        Plan tooSmall = planner.compress(src, CompressionRequest.targetSize(60_000));
        assertFalse(tooSmall.feasible());
        assertTrue(tooSmall.has(PlanWarning.TARGET_TOO_SMALL));
        assertTrue(tooSmall.minimumBytes() > 60_000);

        Plan notSmaller = planner.compress(src, CompressionRequest.targetSize(5_000_000));
        assertFalse(notSmaller.feasible());
        assertTrue(notSmaller.has(PlanWarning.TARGET_NOT_SMALLER));
    }

    @Test
    void tightTargetsLowerTheResolution() {
        MediaInfo src = TestMedia.phone4kHevc();
        Plan plan = planner.compress(src, CompressionRequest.targetSize(25_000_000));
        assertTrue(plan.feasible());
        Job job = plan.job();
        assertTrue(job.isScaled());
        assertTrue(Math.min(job.outputWidth(), job.outputHeight()) <= 1080, job.toString());
        assertEquals(30.0, job.outputFrameRate(), 0.01);
    }

    @Test
    void phoneVideosShrinkALot() {
        MediaInfo src = TestMedia.phone4kHevc();
        Plan balanced = planner.compress(src, CompressionRequest.of(CompressionPreset.BALANCED));
        long bitrate = balanced.job().video().bitrate();
        assertTrue(bitrate > 8_000_000 && bitrate < 30_000_000, "bitrate " + bitrate);
        assertTrue(balanced.reductionPercent() > 40);

        Plan small = planner.compress(src, CompressionRequest.of(CompressionPreset.SMALL_FILE));
        assertEquals(1080, Math.min(small.job().outputWidth(), small.job().outputHeight()));
        // The source is rotated by 90°: the output is portrait.
        assertTrue(small.job().outputHeight() > small.job().outputWidth());
        assertEquals(30.0, small.job().outputFrameRate(), 0.01);
    }

    @Test
    void hdrIsToneMappedForH264Only() {
        MediaInfo hdr = TestMedia.video("hdr.mov", 100_000_000, 20, "hevc", 1920, 1080, 30, 39_000_000, "aac",
                128_000, 2, "arib-std-b67", 0);
        Plan h264 = planner.compress(hdr, CompressionRequest.of(CompressionPreset.BALANCED));
        assertTrue(h264.job().toneMapHdr());
        assertTrue(h264.has(PlanWarning.HDR_TONE_MAPPED));
        Plan hevc = planner.compress(hdr, CompressionRequest.builder(CompressionPreset.BALANCED)
                .codec(VideoCodec.H265).build());
        assertFalse(hevc.job().toneMapHdr());
    }

    @Test
    void webmForcesWebCodecs() {
        MediaInfo src = TestMedia.example720p();
        Plan plan = planner.compress(src, CompressionRequest.builder(CompressionPreset.BALANCED)
                .container(Container.WEBM).build());
        assertEquals(VideoCodec.VP9, plan.job().video().codec());
        assertEquals(AudioCodec.OPUS, plan.job().audio().codec());
    }

    @Test
    void lightToolsCopyStreams() {
        MediaInfo src = TestMedia.example720p();
        assertTrue(planner.mute(src).job().video().isCopy());
        assertTrue(planner.mute(src).job().audio().isNone());

        Plan mkv = planner.convert(src, Container.MKV);
        assertTrue(mkv.job().video().isCopy());
        assertTrue(mkv.job().audio().isCopy());
        assertEquals(src.sizeBytes(), mkv.estimatedBytes(), src.sizeBytes() * 0.05);

        Plan webm = planner.convert(src, Container.WEBM);
        assertTrue(webm.job().video().isEncode());
        assertEquals(VideoCodec.VP9, webm.job().video().codec());
        assertEquals(AudioCodec.OPUS, webm.job().audio().codec());

        Plan rotate = planner.rotate(src, 90, true);
        assertTrue(rotate.job().rotationByMetadata());
        assertTrue(rotate.job().video().isCopy());
        assertEquals(90, rotate.job().rotation());

        Plan fastTrim = planner.trim(src, new TimeRange(2, 12), false);
        assertTrue(fastTrim.job().video().isCopy());
        assertEquals(10.0, fastTrim.job().outputDuration(), 1e-9);
        Plan preciseTrim = planner.trim(src, new TimeRange(2, 12), true);
        assertTrue(preciseTrim.job().video().isEncode());
    }

    @Test
    void mkvRotationNeedsReencoding() {
        MediaInfo mkv = TestMedia.video("clip.mkv", 3_900_000, 23.0, "h264", 1280, 720, 30, 1_220_000, "aac",
                128_000, 2, null, 0);
        Plan rotate = planner.rotate(mkv, 270, true);
        assertFalse(rotate.job().rotationByMetadata());
        assertTrue(rotate.job().video().isEncode());
        assertEquals(Container.MKV, rotate.job().container());
    }

    @Test
    void audioExtraction() {
        MediaInfo src = TestMedia.example720p();
        Plan m4a = planner.extractAudio(src, AudioFileFormat.M4A, 0, true, 0);
        assertTrue(m4a.job().audio().isCopy());
        assertTrue(m4a.job().video().isNone());
        assertTrue(m4a.estimatedBytes() > 300_000 && m4a.estimatedBytes() < 450_000, "" + m4a.estimatedBytes());

        Plan mp3 = planner.extractAudio(src, AudioFileFormat.MP3, 192_000, true, 0);
        assertTrue(mp3.job().audio().isEncode());
        assertEquals(AudioCodec.MP3, mp3.job().audio().codec());
        assertEquals("mp3", mp3.job().outputExtension());
    }

    @Test
    void resizeAndFrameRate() {
        MediaInfo src = TestMedia.phone4kHevc();
        Plan p = planner.resize(src, 1080);
        assertEquals(1080, p.job().outputWidth()); // portrait: 1080 x 1920
        assertEquals(1920, p.job().outputHeight());
        assertTrue(p.estimatedBytes() < src.sizeBytes());

        Plan odd = planner.resize(TestMedia.example720p(), 853, 479);
        assertEquals(0, odd.job().outputWidth() % 2);
        assertEquals(0, odd.job().outputHeight() % 2);

        Plan fps = planner.changeFrameRate(src, 30);
        assertEquals(30.0, fps.job().outputFrameRate(), 1e-9);
        assertTrue(fps.estimatedBytes() < src.sizeBytes());
    }

    @Test
    void previewIsAFiveSecondExcerpt() {
        MediaInfo src = TestMedia.example720p();
        Job job = planner.compress(src, CompressionRequest.of(CompressionPreset.BALANCED)).job();
        double start = JobPlanner.defaultPreviewStart(job, 5);
        Job preview = JobPlanner.preview(job, start, 5);
        assertEquals(5.0, preview.trim().duration(), 1e-9);
        assertEquals(9.0, preview.trim().start(), 1e-9);
        assertEquals(job.video().bitrate(), preview.video().bitrate());
    }

    @Test
    void frameRateHalving() {
        assertEquals(30, JobPlanner.reducedFrameRate(60), 1e-9);
        assertEquals(29.97, JobPlanner.reducedFrameRate(59.94), 1e-9);
        assertEquals(25, JobPlanner.reducedFrameRate(50), 1e-9);
        assertEquals(30, JobPlanner.reducedFrameRate(120), 1e-9);
        assertEquals(24, JobPlanner.reducedFrameRate(24), 1e-9);
    }

    @Test
    void lowFrameRates() {
        assertEquals(15, JobPlanner.lowFrameRate(30), 1e-9);
        assertEquals(15, JobPlanner.lowFrameRate(60), 1e-9);
        assertEquals(14.985, JobPlanner.lowFrameRate(59.94), 1e-9);
        assertEquals(12.5, JobPlanner.lowFrameRate(25), 1e-9);
        assertEquals(12, JobPlanner.lowFrameRate(24), 1e-9);
        assertEquals(15, JobPlanner.lowFrameRate(120), 1e-9);
        assertEquals(20, JobPlanner.lowFrameRate(20), 1e-9);
        assertEquals(15, JobPlanner.lowFrameRate(15), 1e-9);
        assertEquals(10, JobPlanner.lowFrameRate(10), 1e-9);
    }

    /** Sources of many shapes, as phones and cameras record them. */
    private static List<MediaInfo> variedSources() {
        return List.of(
                TestMedia.example720p(),
                TestMedia.phone4kHevc(),
                TestMedia.video("long.mp4", 600_000_000, 600, "h264", 1920, 1080, 30, 7_800_000, "aac", 192_000, 2,
                        null, 0),
                TestMedia.video("pal.mkv", 90_000_000, 120, "h264", 1280, 720, 25, 5_800_000, "opus", 96_000, 6,
                        null, 0),
                TestMedia.video("mono.mp4", 20_000_000, 45, "h264", 640, 480, 24, 3_500_000, "aac", 48_000, 1,
                        null, 0),
                TestMedia.video("silent.mp4", 30_000_000, 30, "h264", 1920, 1080, 60, 8_000_000, null, 0, 0,
                        null, 0),
                TestMedia.video("tiny.3gp", 400_000, 20, "h263", 176, 144, 15, 140_000, "aac", 24_000, 1,
                        null, 0));
    }

    @Test
    void theSmallestPossibleSizeCanReallyBeMade() {
        for (MediaInfo src : variedSources()) {
            for (boolean hardware : new boolean[] {false, true}) {
                CompressionRequest.Builder req = CompressionRequest.builder(CompressionPreset.TARGET_SIZE)
                        .hardware(hardware);
                Plan tooSmall = planner.compress(src, req.targetBytes(10_000).build());
                assertFalse(tooSmall.feasible(), src.fileName());
                long minimum = tooSmall.minimumBytes();
                assertTrue(minimum > 10_000, src.fileName());
                // Exactly the size shown, and everything above it, must be accepted...
                for (long target = minimum; target < Math.min(minimum * 3, src.sizeBytes()); target += 7_000) {
                    Plan plan = planner.compress(src, req.targetBytes(target).build());
                    assertTrue(plan.feasible(), src.fileName() + " " + hardware + " target " + target
                            + " minimum " + minimum + " " + plan.warnings());
                    assertEquals(minimum, plan.minimumBytes(), src.fileName());
                    assertTrue(plan.estimatedBytes() <= target, src.fileName() + " " + plan.job());
                }
                // ...and a size clearly below it refused, saying it is too small.
                Plan below = planner.compress(src, req.targetBytes(minimum * 9 / 10).build());
                assertFalse(below.feasible(), src.fileName());
                assertTrue(below.has(PlanWarning.TARGET_TOO_SMALL), src.fileName());
            }
        }
    }

    @Test
    void theSmallestSizeIsShownRoundedUp() {
        assertEquals(270_000, JobPlanner.roundUpForInput(265_001));
        assertEquals(270_000, JobPlanner.roundUpForInput(270_000));
        assertEquals(2_700_000, JobPlanner.roundUpForInput(2_610_000));
        assertEquals(1_000_000, JobPlanner.roundUpForInput(995_000));
        assertEquals(101_000_000, JobPlanner.roundUpForInput(100_200_000));
    }

    @Test
    void tinyTargetsUseFewerFramesASmallerPictureAndMonoSound() {
        // 30 seconds of 1080p into half a megabyte: at 240p and 30 fps the picture
        // would smear and break up, so fewer frames and a smaller picture are used.
        MediaInfo src = TestMedia.video("clip.mp4", 30_000_000, 30, "h264", 1920, 1080, 30, 7_800_000, "aac",
                128_000, 2, null, 0);
        Plan plan = planner.compress(src, CompressionRequest.targetSize(500_000));
        assertTrue(plan.feasible(), plan.warnings().toString());
        Job job = plan.job();
        assertEquals(15.0, job.outputFrameRate(), 1e-9);
        assertTrue(Math.min(job.outputWidth(), job.outputHeight()) < 240, job.toString());
        assertEquals(1, job.audio().channels());
        assertEquals(JobPlanner.MIN_AUDIO_BITRATE, job.audio().bitrate());
        double quality = QualityModel.normalizedBpp(job.video().bitrate(), job.outputWidth(), job.outputHeight(),
                job.outputFrameRate());
        assertTrue(quality >= QualityModel.BPP_SMOOTH, "quality " + quality);

        // A roomier budget keeps 30 fps, 240p and stereo sound as before.
        Job roomy = planner.compress(src, CompressionRequest.targetSize(1_000_000)).job();
        assertEquals(0, roomy.outputFrameRate(), 1e-9);
        assertEquals(240, Math.min(roomy.outputWidth(), roomy.outputHeight()));
        assertEquals(0, roomy.audio().channels());

        // What the person chose in the advanced settings is kept.
        Job fixed = planner.compress(src, CompressionRequest.builder(CompressionPreset.TARGET_SIZE)
                .targetBytes(500_000).frameRate(24.0).shortSide(360).audioBitrate(64_000L).build()).job();
        assertEquals(24.0, fixed.outputFrameRate(), 1e-9);
        assertEquals(360, Math.min(fixed.outputWidth(), fixed.outputHeight()));
        assertEquals(0, fixed.audio().channels());
        assertEquals(64_000, fixed.audio().bitrate());
    }

    @Test
    void portraitPhoneVideosShrinkAlongTheirShortSide() {
        MediaInfo src = TestMedia.video("IMG_1.mp4", 40_000_000, 40, "h264", 1080, 1920, 30, 7_800_000, "aac",
                128_000, 2, null, 0);
        Job job = planner.compress(src, CompressionRequest.targetSize(600_000)).job();
        assertTrue(job.outputHeight() > job.outputWidth(), job.toString());
        assertTrue(job.outputWidth() <= 180, job.toString());
    }

    @Test
    void bitmapSubtitlesAreDroppedOutsideMkv() {
        MediaInfo src = TestMedia.withSubtitles(TestMedia.example720p(), "hdmv_pgs_subtitle");
        Plan mp4 = planner.convert(src, Container.MP4);
        assertTrue(mp4.has(PlanWarning.SUBTITLES_DROPPED));
        Plan mkv = planner.convert(src, Container.MKV);
        assertFalse(mkv.has(PlanWarning.SUBTITLES_DROPPED));
        assertTrue(mkv.job().keepSubtitles());
    }

    @Test
    void overshootingEncodersGetOneCorrectedPass() {
        MediaInfo src = TestMedia.example720p();
        Job job = planner.compress(src, CompressionRequest.of(CompressionPreset.BALANCED)).job();
        long estimate = job.estimatedBytes();

        // Close to the estimate, or only slightly above it: nothing to correct.
        assertEquals(null, JobPlanner.correctedForSize(job, estimate));
        assertEquals(null, JobPlanner.correctedForSize(job, Math.round(estimate * 1.1)));

        // Three times too big, as the Android emulator's encoder did: a much lower bitrate.
        Job corrected = JobPlanner.correctedForSize(job, estimate * 3);
        assertTrue(corrected != null);
        assertTrue(corrected.video().bitrate() < job.video().bitrate() * 0.4,
                corrected.video().bitrate() + " vs " + job.video().bitrate());
        assertTrue(corrected.video().bitrate() >= job.video().bitrate() * 0.25, "never below a quarter");
        assertEquals(estimate, corrected.estimatedBytes(), "the goal stays what the person saw");
        assertEquals(job.video().codec(), corrected.video().codec());
        assertEquals(job.outputWidth(), corrected.outputWidth());

        // Moderately too big: a moderate correction.
        Job mild = JobPlanner.correctedForSize(job, Math.round(estimate * 1.3));
        assertTrue(mild != null);
        assertTrue(mild.video().bitrate() > corrected.video().bitrate());
        assertTrue(mild.video().bitrate() <= job.video().bitrate() * 0.9);

        // Only compression is corrected; copies and other tools are left alone.
        Job trim = planner.trim(src, new TimeRange(1, 5), false).job();
        assertEquals(null, JobPlanner.correctedForSize(trim, trim.estimatedBytes() * 3 + 1_000_000));
    }

    @Test
    void volumeChangeReencodesCopiedAudio() {
        MediaInfo src = TestMedia.example720p();
        Plan convert = planner.convert(src, Container.MKV);
        assertTrue(convert.job().audio().isCopy(), "precondition: audio is copied");

        Plan louder = JobPlanner.withAudioVolume(convert, 1.5);
        assertEquals(1.5, louder.job().audioVolume(), 1e-9);
        assertTrue(louder.job().changesVolume());
        assertTrue(louder.job().audio().isEncode(), "the sound has to be re-encoded to change it");
        assertTrue(louder.job().estimatedBytes() > 0);
        assertTrue(louder.job().video().isCopy(), "the picture is still copied");

        // Out-of-range values are clamped; 100 % leaves the plan as it was.
        assertEquals(Job.MAX_AUDIO_VOLUME, JobPlanner.withAudioVolume(convert, 5).job().audioVolume(), 1e-9);
        assertEquals(0.0, JobPlanner.withAudioVolume(convert, -1).job().audioVolume(), 1e-9);
        assertTrue(JobPlanner.withAudioVolume(convert, 1.0) == convert);
        assertEquals(1.0, JobPlanner.withAudioVolume(louder, 1.0).job().audioVolume(), 1e-9);

        // Encoded audio stays encoded with the same settings; only the volume changes.
        Plan balanced = planner.compress(src, CompressionRequest.of(CompressionPreset.BALANCED));
        Plan quieter = JobPlanner.withAudioVolume(balanced, 0.5);
        assertEquals(0.5, quieter.job().audioVolume(), 1e-9);
        if (balanced.job().audio().isEncode()) {
            assertEquals(balanced.job().audio().bitrate(), quieter.job().audio().bitrate());
        }

        // Volume survives the 5-second preview excerpt.
        assertEquals(0.5, JobPlanner.preview(quieter.job(), 1, 5).audioVolume(), 1e-9);
    }

    @Test
    void extractedAudioCanBeMadeLouder() {
        MediaInfo src = TestMedia.example720p();
        Plan m4a = planner.extractAudio(src, AudioFileFormat.M4A, 0, true, 0);
        Plan louder = JobPlanner.withAudioVolume(m4a, 2.0);
        assertTrue(louder.job().audio().isEncode());
        assertEquals(AudioCodec.AAC, louder.job().audio().codec());
        assertEquals(2.0, louder.job().audioVolume(), 1e-9);
    }

    @Test
    void onlyTargetSizeAsksForAStrictBitrate() {
        MediaInfo src = TestMedia.example720p();
        for (CompressionPreset preset : CompressionPreset.values()) {
            CompressionRequest req = preset == CompressionPreset.TARGET_SIZE
                    ? CompressionRequest.targetSize(src.sizeBytes() / 3) : CompressionRequest.of(preset);
            assertEquals(preset == CompressionPreset.TARGET_SIZE, planner.compress(src, req).job().strictSize(),
                    preset.name());
        }
    }

    @Test
    void sizeLimitsAreWholeMegabytes() {
        for (SizeLimit limit : SizeLimit.values()) {
            assertEquals(limit.megabytes() * 1_000_000L, limit.bytes());
            assertTrue(limit.megabytes() >= 10 && limit.megabytes() <= 100, limit.name());
            assertTrue(limit.titleKey().startsWith("sizeLimit."));
        }
    }
}
