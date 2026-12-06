package io.github.m1omg.shrink.desktop.engine;

import io.github.m1omg.shrink.desktop.util.Platform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FfmpegProcessTest {

    @Test
    void findsTheLibrariesNextToTheBundledPrograms(@TempDir Path dir) throws Exception {
        Path bundled = Files.createDirectories(dir.resolve("ffmpeg-7.1-linux-x86_64"));
        Files.createFile(bundled.resolve("ffmpeg"));
        Files.createFile(bundled.resolve("ffprobe"));
        Files.createFile(bundled.resolve("libavutil.so.59"));
        String ffmpeg = bundled.resolve("ffmpeg").toString();

        assertEquals(bundled, FfmpegProcess.libraryFolder(List.of(ffmpeg, "-i", "in.mp4", "out.mp4")));
        assertEquals(bundled, FfmpegProcess.libraryFolder(List.of(bundled.resolve("ffprobe").toString(), "-v", "error")));
        // Run with a lower priority.
        assertEquals(bundled, FfmpegProcess.libraryFolder(List.of("/usr/bin/nice", "-n", "10", ffmpeg, "-i", "x")));
    }

    @Test
    void leavesOtherProgramsAlone(@TempDir Path dir) throws Exception {
        Path system = Files.createDirectories(dir.resolve("bin"));
        Files.createFile(system.resolve("ffmpeg"));
        assertNull(FfmpegProcess.libraryFolder(List.of(system.resolve("ffmpeg").toString(), "-version")));
        assertNull(FfmpegProcess.libraryFolder(List.of("ffmpeg", "-version")));
        assertNull(FfmpegProcess.libraryFolder(List.of()));
    }

    @Test
    void putsTheFolderFirstAndKeepsTheRest() {
        Map<String, String> env = new HashMap<>();
        Path cache = Path.of("/cache/ffmpeg");
        Path other = Path.of("/other");
        FfmpegProcess.addLibraryFolder(env, cache);
        assertEquals(cache.toString(), env.get("LD_LIBRARY_PATH"));
        FfmpegProcess.addLibraryFolder(env, other);
        assertEquals(other + File.pathSeparator + cache, env.get("LD_LIBRARY_PATH"));
    }

    @Test
    void theStartedProgramGetsTheLibraryPathOnLinux(@TempDir Path dir) throws Exception {
        Files.createFile(dir.resolve("ffmpeg"));
        Files.createFile(dir.resolve("libavutil.so.59"));
        String path = FfmpegProcess.builder(List.of(dir.resolve("ffmpeg").toString())).environment().get("LD_LIBRARY_PATH");
        if (Platform.isLinux()) {
            assertEquals(dir.toString(), path == null ? null : path.split(File.pathSeparator)[0]);
        }
    }
}
