package deltazero.amarok.ui;

import android.app.Activity;
import android.os.CountDownTimer;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.io.File;
import java.util.Set;

import deltazero.amarok.PrefMgr;
import deltazero.amarok.R;
import deltazero.amarok.utils.AppExecutors;
import deltazero.amarok.utils.FileTreeHelper;

public class EmergencyWipeDialog {

    public static void show(@NonNull Activity activity) {
        View view = LayoutInflater.from(activity).inflate(R.layout.dialog_emergency_wipe, null);
        TextView tvApps = view.findViewById(R.id.wipe_tv_apps);
        TextView tvFolders = view.findViewById(R.id.wipe_tv_folders);
        TextView tvCredentials = view.findViewById(R.id.wipe_tv_credentials);
        MaterialButton btnCancel = view.findViewById(R.id.wipe_btn_cancel);
        MaterialButton btnConfirm = view.findViewById(R.id.wipe_btn_confirm);

        Set<String> hiddenApps = PrefMgr.getHideApps();
        Set<String> vaultFolders = PrefMgr.getHideFilePath();
        tvApps.setText(hiddenApps.size() + " unlinked");
        tvFolders.setText(vaultFolders.size() + " purged");
        tvCredentials.setText(PrefMgr.hasAnyVaultLockConfigured() ? "Cleared" : "None set");

        AppExecutors.io().execute(() -> {
            long totalBytes = 0;
            for (String p : vaultFolders) {
                totalBytes += computeFolderSize(new File(p));
            }
            String formatted = FileTreeHelper.formatFileSize(totalBytes);
            AppExecutors.postToMain(() -> {
                if (!activity.isFinishing() && !activity.isDestroyed()) {
                    tvFolders.setText(vaultFolders.size() + " purged (" + formatted + ")");
                }
            });
        });

        AlertDialog dialog = new MaterialAlertDialogBuilder(activity)
                .setView(view)
                .setCancelable(true)
                .create();

        final CountDownTimer timer = new CountDownTimer(5000, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                long sec = (millisUntilFinished + 999) / 1000;
                btnConfirm.setText("Wipe vault (" + sec + "s)");
            }

            @Override
            public void onFinish() {
                btnConfirm.setEnabled(true);
                btnConfirm.setText(R.string.wipe_vault_cta);
            }
        };

        btnCancel.setOnClickListener(v -> {
            timer.cancel();
            dialog.dismiss();
            Toast.makeText(activity, "Wipe protocol aborted", Toast.LENGTH_SHORT).show();
        });

        btnConfirm.setOnClickListener(v -> {
            timer.cancel();
            dialog.dismiss();
            PrefMgr.executeWipe(activity);
            Toast.makeText(activity, "Self-destruct completed: Vault is empty", Toast.LENGTH_LONG).show();
            activity.finishAffinity();
        });

        dialog.setOnDismissListener(d -> timer.cancel());
        dialog.show();
        timer.start();
    }

    private static long computeFolderSize(File dir) {
        if (dir == null || !dir.exists()) return 0;
        if (!dir.isDirectory()) return dir.length();
        long sum = 0;
        File[] children = dir.listFiles();
        if (children != null) {
            for (File child : children) {
                sum += computeFolderSize(child);
            }
        }
        return sum;
    }
}
