package deltazero.amarok.utils;

import android.content.Context;
import android.util.Log;

import androidx.annotation.NonNull;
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
    private static final String TAG = "AutoHideUtil";

    public static class AutoHideWorker extends Worker {
        public AutoHideWorker(@NonNull Context context, @NonNull WorkerParameters workerParams) {
            super(context, workerParams);
        }

        @NonNull
        @Override
        public Result doWork() {
            Log.i(TAG, "Auto hide triggered. Start hiding.");
            Hider.hide(getApplicationContext());
            return Result.success();
        }
    }

    public static void setAutoHide(Context context) {
        if (!PrefMgr.getEnableAutoHide() || Hider.getState() == Hider.State.HIDDEN) return;
        Context appCtx = context.getApplicationContext();

        int delay = PrefMgr.getAutoHideDelay();
        if (delay <= 0) {
            Log.i(TAG, "Immediate auto hide triggered on screen off.");
            Hider.hide(appCtx);
            return;
        }

        Log.i(TAG, "Auto hide set. Delay: " + delay + " seconds.");
        WorkManager.getInstance(appCtx).enqueueUniqueWork(
                AUTO_HIDE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                new OneTimeWorkRequest.Builder(AutoHideWorker.class)
                        .setInitialDelay(delay, TimeUnit.SECONDS)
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
