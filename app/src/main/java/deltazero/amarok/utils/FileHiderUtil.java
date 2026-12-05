package deltazero.amarok.utils;

import static deltazero.amarok.filehider.ObfuscateFileHider.FILENAME_FULL_PROCESS_MARK;
import static deltazero.amarok.filehider.ObfuscateFileHider.FILENAME_HEADER_PROCESS_MARK;
import static deltazero.amarok.filehider.ObfuscateFileHider.FILENAME_NO_PROCESS_MARK;

import android.util.Log;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;

public class FileHiderUtil {
    private static final Set<String> COMMON_TEXT_EXTENSIONS = Set.of(
            ".txt", ".md", ".lrc", ".json", ".xml", ".csv", ".log", ".ini", ".conf", ".yaml", ".yml"
    );
    private static final long ASSUME_IS_TEXT_FILE_SIZE_THRESHOLD_KB = 5L * 1024L;

    public static String stripEnding(String str, String suffix) {
        if (str == null || suffix == null || str.isEmpty() || suffix.isEmpty()) {
            return str == null ? "" : str;
        }
        if (str.endsWith(suffix)) {
            return str.substring(0, str.length() - suffix.length());
        }
        return str;
    }

    public static String stripStart(String str, String prefix) {
        if (str == null || prefix == null || str.isEmpty() || prefix.isEmpty()) {
            return str == null ? "" : str;
        }
        if (str.startsWith(prefix)) {
            return str.substring(prefix.length());
        }
        return str;
    }

    public static boolean checkIsMarkInFilename(String filename) {
        if (filename == null || filename.isEmpty()) return false;
        if (filename.startsWith(".")) {
            filename = filename.substring(1);
        }
        return filename.endsWith(FILENAME_NO_PROCESS_MARK)
                || filename.endsWith(FILENAME_HEADER_PROCESS_MARK)
                || filename.endsWith(FILENAME_FULL_PROCESS_MARK);
    }

    /**
     * Remove leading-dot & full obfuscation mark from the filename.
     */
    public static String stripFilenameExtras(String filename) {
        if (filename == null || filename.isEmpty()) return "";
        if (filename.startsWith(".")) {
            filename = filename.substring(1);
        }
        // Strip longer suffixes first so "!amk1"/"!amk2" are matched cleanly before "!amk"
        filename = stripEnding(filename, FILENAME_FULL_PROCESS_MARK);
        filename = stripEnding(filename, FILENAME_HEADER_PROCESS_MARK);
        filename = stripEnding(filename, FILENAME_NO_PROCESS_MARK);
        return filename;
    }

    /**
     * Get file size in KB without int overflow or intermediate String allocation.
     */
    public static long getFileSizeKB(Path p) {
        if (p == null) return 0L;
        return p.toFile().length() / 1024L;
    }

    public static boolean checkIsTextFile(String filename) {
        if (filename == null) return false;
        int idx = filename.lastIndexOf('.');
        if (idx == -1) return false;
        return COMMON_TEXT_EXTENSIONS.contains(filename.substring(idx).toLowerCase(Locale.ROOT));
    }

    public static boolean checkIsTextFileEnhanced(Path path) {
        if (path == null || path.getFileName() == null) return false;
        String type;
        try {
            type = Files.probeContentType(path);
        } catch (Exception e) {
            Log.w("FileHider", String.format("%s: Failed to check is text: ", path.getFileName()), e);
            return false;
        }
        if (type == null) {
            return checkIsTextFile(path.getFileName().toString())
                    || getFileSizeKB(path) <= ASSUME_IS_TEXT_FILE_SIZE_THRESHOLD_KB;
        }
        return type.startsWith("text/")
                || type.contains("lrc")
                || type.contains("json")
                || type.contains("xml")
                || type.contains("html");
    }
}
