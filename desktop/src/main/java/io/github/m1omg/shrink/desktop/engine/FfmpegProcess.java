package io.github.m1omg.shrink.desktop.engine;

import io.github.m1omg.shrink.desktop.util.Platform;

import java.io.File;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

/**
 * Starts FFmpeg's programs. The FFmpeg that comes with Shrink! keeps its
 * libraries next to the programs. On Linux only the programs themselves look
 * there: a library that needs another library (libavutil needs libdrm, for
 * example) looks only in the system's folders and fails on a system that does
 * not have it. So on Linux the programs' folder goes first in the library path.
 */
final class FfmpegProcess {

    private FfmpegProcess() {
    }

    /** A process builder for an FFmpeg command, which may start with {@code nice -n 10}. */
    static ProcessBuilder builder(List<String> command) {
        ProcessBuilder pb = new ProcessBuilder(command);
        if (Platform.isLinux()) {
            Path folder = libraryFolder(command);
            if (folder != null) {
                addLibraryFolder(pb.environment(), folder);
            }
        }
        return pb;
    }

    static void addLibraryFolder(Map<String, String> environment, Path folder) {
        String current = environment.get("LD_LIBRARY_PATH");
        environment.put("LD_LIBRARY_PATH", current == null || current.isEmpty()
                ? folder.toString() : folder + File.pathSeparator + current);
    }

    /** The folder of the command's ffmpeg or ffprobe program if FFmpeg's libraries are in it. */
    static Path libraryFolder(List<String> command) {
        for (String part : command) {
            Path program;
            try {
                program = Paths.get(part);
            } catch (InvalidPathException e) {
                continue;
            }
            Path name = program.getFileName();
            Path folder = program.toAbsolutePath().getParent();
            if (name == null || folder == null
                    || !(name.toString().equals("ffmpeg") || name.toString().equals("ffprobe"))) {
                continue;
            }
            try (DirectoryStream<Path> libraries = Files.newDirectoryStream(folder, "libavutil.so*")) {
                return libraries.iterator().hasNext() ? folder : null;
            } catch (IOException e) {
                return null;
            }
        }
        return null;
    }
}
