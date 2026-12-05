package deltazero.amarok.utils;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.work.Data;
import androidx.work.ExistingWorkPolicy;
import androidx.work.OneTimeWorkRequest;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import androidx.work.Worker;
import androidx.work.WorkerParameters;

import java.util.List;
import java.util.concurrent.TimeUnit;

import deltazero.amarok.Hider;
import deltazero.amarok.PrefMgr;

public class AutoHideUtil {
    private static final String AUTO_HIDE_WORK_NAME = "deltazero.amarok.AUTO_HIDE_WORK";
    private static final String KEY_INCLUDE_APPS = "includeApps";
    private static final String KEY_INCLUDE_FILES = "includeFiles";
    private static final String TAG = "AutoHideUtil";

    public static class AutoHideWorker extends Worker {
        public AutoHideWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
            super(context, workerParams);
        }

        @NonNull
        @Override
        public Result doWork() {
            boolean apps = getInputData().getBoolean(KEY_INCLUDE_APPS, true);
            boolean files = getInputData().getBoolean(KEY_INCLUDE_FILES, true);
            Log.i(TAG, "Auto hide triggered. Start hiding (apps=" + apps + ", files=" + files + ").");
            Hider.hide(getApplicationContext(), apps, files);
            return Result.success();
        }
    }

    public static void setAutoHide(Context context) {
        if (!PrefMgr.getEnableAutoHide() || Hider.getState() == Hider.State.HIDDEN) return;
        scheduleDelayedHide(context, PrefMgr.getAutoHideDelay(), true, true);
    }

    public static void scheduleDelayedHide(Context context, int delaySec, boolean includeApps, boolean includeFiles) {
        Context appCtx = context.getApplicationContext();
        if (delaySec <= 0) {
            Log.i(TAG, "Immediate auto hide triggered on screen off.");
            Hider.hide(appCtx, includeApps, includeFiles);
            return;
        }

        Log.i(TAG, "Auto hide set. Delay: " + delaySec + " seconds.");
        Data input = new Data.Builder()
                .putBoolean(KEY_INCLUDE_APPS, includeApps)
                .putBoolean(KEY_INCLUDE_FILES, includeFiles)
                .build();
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
                AUTO_HIDE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(AutoHideWorker.class)
                        .setInitialDelay(delaySec, TimeUnit.SECONDS)
                        .setInputData(input)
                        .build()
        );
    }

    /**
     * Cancels pending auto-hide work asynchronously without ever blocking the main thread.
     */
    public static void cancelAutoHide(Context context) {
        Context appCtx = context.getApplicationContext();
        AppExecutors.io().execute(() -> {
            try {
                WorkManager workManager = WorkManager.getInstance(appCtx);
                List<WorkInfo> workInfos = workManager.getWorkInfosForUniqueWork(AUTO_HIDE_WORK_NAME).get();
                if (workInfos == null || workInfos.isEmpty()) return;
                if (workInfos.get(0).getState() != WorkInfo.State.RUNNING) {
                    workManager.cancelUniqueWork(AUTO_HIDE_WORK_NAME);
                    Log.i(TAG, "Auto hide cancelled.");
                }
            } catch (Exception e) {
                Log.w(TAG, "Failed to inspect/cancel auto hide work", e);
            }
        });
    }
}
