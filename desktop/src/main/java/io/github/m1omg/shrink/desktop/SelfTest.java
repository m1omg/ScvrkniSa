package io.github.m1omg.shrink.desktop;

import io.github.m1omg.shrink.core.AppInfo;
import io.github.m1omg.shrink.core.model.CompressionPreset;
import io.github.m1omg.shrink.core.model.MediaInfo;
import io.github.m1omg.shrink.core.model.VideoCodec;
import io.github.m1omg.shrink.core.plan.CompressionRequest;
import io.github.m1omg.shrink.core.plan.EncodingDefaults;
import io.github.m1omg.shrink.core.plan.JobPlanner;
import io.github.m1omg.shrink.core.plan.Plan;
import io.github.m1omg.shrink.core.store.Settings;
import io.github.m1omg.shrink.desktop.engine.Engine;
import io.github.m1omg.shrink.desktop.engine.EngineException;
import io.github.m1omg.shrink.desktop.engine.FfmpegLocator;
import io.github.m1omg.shrink.desktop.engine.FfmpegRunner;
import io.github.m1omg.shrink.desktop.engine.FfmpegTools;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/**
 * {@code Shrink --self-test}: checks, without opening a window, that this
 * installation works on this computer. It unpacks the FFmpeg that comes with
 * Shrink!, makes a one-second test video and compresses it the way the app does.
 * The package tests run it on several Linux distributions; it also helps with
 * bug reports.
 */
final class SelfTest {

    private SelfTest() {
    }

    /** Returns the exit code: 0 when everything worked. */
    static int run(PrintStream out) {
        out.println(AppInfo.NAME + " " + AppInfo.version() + " on " + System.getProperty("os.name") + " "
                + System.getProperty("os.arch") + ", Java " + Runtime.version());
        Path dir = null;
        try {
            dir = Files.createTempDirectory("shrink-self-test-");
            FfmpegTools tools = FfmpegLocator.locate(Settings.FfmpegMode.BUNDLED, "", dir.resolve("cache"));
            out.println(tools);
            String hardware = tools.hardwareEncoder(VideoCodec.H264);
            out.println("Hardware H.264 encoder: " + (hardware == null ? "none" : hardware));

            Path clip = dir.resolve("test.mp4");
            FfmpegRunner.capture(List.of(tools.ffmpeg().toString(), "-v", "error", "-y",
                    "-f", "lavfi", "-i", "testsrc2=size=640x360:rate=30",
                    "-f", "lavfi", "-i", "sine=frequency=440:sample_rate=48000",
                    "-t", "1", "-c:v", tools.softwareEncoder(VideoCodec.H264), "-pix_fmt", "yuv420p",
                    "-c:a", "aac", "-ac", "2", clip.toString()), 120);
            Engine engine = new Engine(tools);
            MediaInfo source = engine.probe(clip);
            JobPlanner planner = new JobPlanner(EncodingDefaults.standard());
            Plan plan = planner.compress(source, CompressionRequest.targetSize(source.sizeBytes() / 2));
            Engine.Result result = engine.run(plan.job(), clip, dir.resolve("small.mp4"), null, null);
            MediaInfo made = engine.probe(result.output());
            if (!made.hasVideo() || !made.hasAudio() || made.durationSeconds() < 0.5) {
                throw new EngineException("The test video came out broken: " + made);
            }
            out.println("Compressed a test video from " + source.sizeBytes() + " to " + result.sizeBytes()
                    + " bytes with " + result.encoder() + ".");
            out.println("OK");
            return 0;
        } catch (EngineException e) {
            out.println("FAILED: " + e.getMessage());
            if (e.details() != null && !e.details().isBlank()) {
                out.println(e.details());
            }
            return 1;
        } catch (Exception e) {
            out.println("FAILED: " + e);
            return 1;
        } finally {
            deleteTree(dir);
        }
    }

    private static void deleteTree(Path dir) {
        if (dir == null) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            paths.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                    // A leftover in the temporary folder does no harm.
                }
            });
        } catch (IOException ignored) {
            // Same.
        }
    }
}
