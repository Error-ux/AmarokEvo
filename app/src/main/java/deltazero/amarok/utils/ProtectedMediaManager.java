package deltazero.amarok.utils;

import static java.nio.charset.StandardCharsets.UTF_8;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.File;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import deltazero.amarok.filehider.ObfuscateFileHider;

/**
 * Manages reliable temporary playback sessions for protected (hidden/obfuscated) media files.
 * Supports async I/O preparation and playback leases so background audio/PiP stays playable
 * while strictly restoring protection afterward or on crash/kill/relock.
 */
public class ProtectedMediaManager {
    private static final String TAG = "ProtectedMediaManager";
    private static final String PREF_SESSIONS = "deltazero.amarok.temp_playback_sessions";
    private static final ConcurrentHashMap<String, AtomicInteger> activeLeases = new ConcurrentHashMap<>();
    private static final AtomicInteger globalPlaybackLeases = new AtomicInteger(0);

    public static boolean isProtected(@Nullable File file) {
        if (file == null || !file.exists()) return false;
        String name = file.getName();
        return name.startsWith(".") && FileHiderUtil.checkIsMarkInFilename(name);
    }

    public static boolean hasActivePlaybackLease() {
        if (globalPlaybackLeases.get() > 0) return true;
        for (AtomicInteger count : activeLeases.values()) {
            if (count.get() > 0) return true;
        }
        return false;
    }

    public static void acquireLease() {
        globalPlaybackLeases.incrementAndGet();
    }

    public static void releaseLease() {
        if (globalPlaybackLeases.decrementAndGet() < 0) {
            globalPlaybackLeases.set(0);
        }
    }

    public static void acquireLease(@Nullable File cleanFile) {
        if (cleanFile == null) return;
        activeLeases.computeIfAbsent(cleanFile.getAbsolutePath(), k -> new AtomicInteger(0)).incrementAndGet();
    }

    public static void releaseLease(@NonNull Context context, @Nullable File cleanFile) {
        if (cleanFile == null) return;
        String key = cleanFile.getAbsolutePath();
        AtomicInteger counter = activeLeases.get(key);
        if (counter != null && counter.decrementAndGet() <= 0) {
            activeLeases.remove(key);
            finishPlaybackAsync(context, cleanFile);
        }
    }

    /**
     * Asynchronous non-blocking prepare for UI callers (Viewers & mpvEx Player).
     */
    public static void prepareForPlaybackAsync(
            @NonNull Context context,
            @NonNull File file,
            @NonNull Consumer<File> onReadyMainThread
    ) {
        Context appCtx = context.getApplicationContext();
        AppExecutors.io().execute(() -> {
            File prepared = prepareForPlayback(appCtx, file);
            AppExecutors.postToMain(() -> onReadyMainThread.accept(prepared));
        });
    }

    public static void finishPlaybackAsync(@NonNull Context context, @Nullable File cleanFile) {
        if (cleanFile == null) return;
        Context appCtx = context.getApplicationContext();
        AppExecutors.io().execute(() -> finishPlayback(appCtx, cleanFile));
    }

    public static void restoreAllAsync(@NonNull Context context, boolean force) {
        Context appCtx = context.getApplicationContext();
        AppExecutors.io().execute(() -> restoreAll(appCtx, force));
    }

    @NonNull
    public static synchronized File prepareForPlayback(@NonNull Context context, @NonNull File file) {
        if (!isProtected(file)) {
            return file;
        }

        String rawName = file.getName();
        String mark = "";
        if (rawName.endsWith(ObfuscateFileHider.FILENAME_FULL_PROCESS_MARK)) {
            mark = ObfuscateFileHider.FILENAME_FULL_PROCESS_MARK;
        } else if (rawName.endsWith(ObfuscateFileHider.FILENAME_HEADER_PROCESS_MARK)) {
            mark = ObfuscateFileHider.FILENAME_HEADER_PROCESS_MARK;
        } else if (rawName.endsWith(ObfuscateFileHider.FILENAME_NO_PROCESS_MARK)) {
            mark = ObfuscateFileHider.FILENAME_NO_PROCESS_MARK;
        }

        String decodedName = FileTreeHelper.getDecodedItemName(file);
        File parent = file.getParentFile();
        File cleanFile = new File(parent, decodedName);

        boolean decodedOk = true;
        if (mark.equals(ObfuscateFileHider.FILENAME_HEADER_PROCESS_MARK)) {
            decodedOk = ObfuscateFileHider.processFileHeader(file.toPath());
        } else if (mark.equals(ObfuscateFileHider.FILENAME_FULL_PROCESS_MARK)) {
            decodedOk = ObfuscateFileHider.processWholeFile(file.toPath());
        }
        if (!decodedOk) {
            return file;
        }

        boolean renamed = file.renameTo(cleanFile);
        if (!renamed) {
            Log.e(TAG, "Failed to rename protected file to clean file: " + file.getAbsolutePath());
            if (mark.equals(ObfuscateFileHider.FILENAME_HEADER_PROCESS_MARK)) {
                ObfuscateFileHider.processFileHeader(file.toPath());
            } else if (mark.equals(ObfuscateFileHider.FILENAME_FULL_PROCESS_MARK)) {
                ObfuscateFileHider.processWholeFile(file.toPath());
            }
            return file;
        }

        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREF_SESSIONS, Context.MODE_PRIVATE);
        sp.edit().putString(cleanFile.getAbsolutePath(), mark + "|" + file.getAbsolutePath()).apply();
        Log.i(TAG, "Prepared protected file for playback: " + cleanFile.getAbsolutePath());
        return cleanFile;
    }

    public static synchronized void finishPlayback(@NonNull Context context, @Nullable File cleanFile) {
        if (cleanFile == null) return;
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREF_SESSIONS, Context.MODE_PRIVATE);
        String key = cleanFile.getAbsolutePath();
        String sessionData = sp.getString(key, null);
        if (sessionData == null) {
            return;
        }

        String[] parts = sessionData.split("\\|", 2);
        String mark = parts[0];
        String originalPath = parts.length > 1 ? parts[1] : null;

        if (cleanFile.exists()) {
            if (mark.equals(ObfuscateFileHider.FILENAME_HEADER_PROCESS_MARK)) {
                ObfuscateFileHider.processFileHeader(cleanFile.toPath());
            } else if (mark.equals(ObfuscateFileHider.FILENAME_FULL_PROCESS_MARK)) {
                ObfuscateFileHider.processWholeFile(cleanFile.toPath());
            }

            File targetProtectedFile;
            if (originalPath != null) {
                targetProtectedFile = new File(originalPath);
            } else {
                String encodedName = "." + Base64.encodeToString(cleanFile.getName().getBytes(UTF_8), ObfuscateFileHider.BASE64_TAG) + mark;
                targetProtectedFile = new File(cleanFile.getParentFile(), encodedName);
            }

            boolean renamed = cleanFile.renameTo(targetProtectedFile);
            if (renamed) {
                Log.i(TAG, "Restored file to protected state: " + targetProtectedFile.getAbsolutePath());
            } else {
                Log.e(TAG, "Failed to restore protected file name for: " + key);
            }
        }

        activeLeases.remove(key);
        sp.edit().remove(key).apply();
    }

    public static synchronized void restoreAll(@NonNull Context context) {
        restoreAll(context, true);
    }

    public static synchronized void restoreAll(@NonNull Context context, boolean force) {
        if (!force && globalPlaybackLeases.get() > 0) {
            return;
        }
        SharedPreferences sp = context.getApplicationContext().getSharedPreferences(PREF_SESSIONS, Context.MODE_PRIVATE);
        Map<String, ?> all = sp.getAll();
        if (all.isEmpty()) {
            wipeZipPreviewCache(context);
            return;
        }

        Log.i(TAG, "Watchdog: Restoring protected playback files (count=" + all.size() + ", force=" + force + ")");
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            String cleanPath = entry.getKey();
            if (!force) {
                AtomicInteger lease = activeLeases.get(cleanPath);
                if (lease != null && lease.get() > 0) {
                    continue;
                }
            }
            finishPlayback(context, new File(cleanPath));
        }

        // Also wipe any temporary zip preview extracts
        wipeZipPreviewCache(context);
    }

    public static void wipeZipPreviewCache(@NonNull Context context) {
        File previewDir = new File(context.getApplicationContext().getCacheDir(), "zip_preview");
        if (previewDir.exists()) {
            deleteRecursively(previewDir);
        }
    }

    private static void deleteRecursively(File f) {
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File child : children) {
                    deleteRecursively(child);
                }
            }
        }
        // noinspection ResultOfMethodCallIgnored
        f.delete();
    }
}
