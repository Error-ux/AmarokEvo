package deltazero.amarok.applock;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.CircularProgressIndicator;
import com.google.android.material.textfield.TextInputEditText;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import deltazero.amarok.AmarokActivity;
import deltazero.amarok.PrefMgr;
import deltazero.amarok.R;
import deltazero.amarok.ui.SetPasswordFragment;
import deltazero.amarok.utils.AppExecutors;
import deltazero.amarok.utils.AppInfoUtil;
import deltazero.amarok.utils.AppInfoUtil.AppInfo;

import android.content.Context;
import deltazero.amarok.utils.HashUtil;

/**
 * Material 3 AppLock Manager allowing users to toggle AppLock, grant required permissions,
 * pick relock grace policies, and lock/unlock installed applications.
 */
public class AppLockConfigActivity extends AmarokActivity {

    public static void start(@NonNull Context context) {
        Intent intent = new Intent(context, AppLockConfigActivity.class);
        context.startActivity(intent);
    }

    private MaterialSwitch swMasterEnable;
    private MaterialSwitch swBiometric;
    private TextView tvStatusSummary;
    private TextView tvRelockPolicy;
    private MaterialCardView cardPermissions;
    private MaterialButton btnGrantUsage;
    private MaterialButton btnGrantOverlay;
    private MaterialButton btnGrantA11y;
    private MaterialButton btnSetPasscode;
    private Chip chipShowSystem;
    private TextInputEditText etSearch;
    private CircularProgressIndicator progressBar;
    private RecyclerView recyclerView;

    private AppInfoUtil appInfoUtil;
    private AppLockAdapter adapter;
    private boolean showSystemApps = false;
    private String searchQuery = "";

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_applock_config);
        applyEdgeToEdgeInsets(findViewById(android.R.id.content));

        appInfoUtil = new AppInfoUtil(getApplicationContext());
        initViews();
        loadInstalledApps();
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshPermissionCards();
        updateHeaderSummary();
    }

    private void initViews() {
        MaterialToolbar toolbar = findViewById(R.id.applock_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        swMasterEnable = findViewById(R.id.applock_sw_master);
        swBiometric = findViewById(R.id.applock_sw_biometric);
        tvStatusSummary = findViewById(R.id.applock_tv_summary);
        tvRelockPolicy = findViewById(R.id.applock_tv_relock_value);
        cardPermissions = findViewById(R.id.applock_card_permissions);
        btnGrantUsage = findViewById(R.id.applock_btn_usage);
        btnGrantOverlay = findViewById(R.id.applock_btn_overlay);
        btnGrantA11y = findViewById(R.id.applock_btn_a11y);
        btnSetPasscode = findViewById(R.id.applock_btn_set_passcode);
        chipShowSystem = findViewById(R.id.applock_chip_system);
        etSearch = findViewById(R.id.applock_et_search);
        progressBar = findViewById(R.id.applock_progress);
        recyclerView = findViewById(R.id.applock_rv_apps);

        swMasterEnable.setChecked(PrefMgr.isAppLockEnabled());
        swMasterEnable.setOnCheckedChangeListener((btn, checked) -> {
            if (checked && PrefMgr.getAmarokPassword() == null) {
                btn.setChecked(false);
                Toast.makeText(this, "Set an Amarok passcode first to enable AppLock", Toast.LENGTH_LONG).show();
                new SetPasswordFragment().setCallback(password -> {
                    if (password != null && !password.isEmpty()) {
                        PrefMgr.setAmarokPassword(HashUtil.calculateHash(password));
                        PrefMgr.setAppLockEnabled(true);
                        swMasterEnable.setChecked(true);
                        AppLockManager.syncMonitorService(this);
                        updateHeaderSummary();
                        refreshPermissionCards();
                    }
                }).show(getSupportFragmentManager(), "applock_set_pwd");
                return;
            }
            PrefMgr.setAppLockEnabled(checked);
            if (!checked) {
                AppLockManager.clearAllUnlocks();
            }
            AppLockManager.syncMonitorService(this);
            updateHeaderSummary();
        });

        swBiometric.setChecked(PrefMgr.isAppLockBiometricEnabled());
        swBiometric.setOnCheckedChangeListener((btn, checked) -> PrefMgr.setAppLockBiometricEnabled(checked));

        findViewById(R.id.applock_row_relock).setOnClickListener(v -> showRelockPolicyDialog());

        btnGrantUsage.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            } catch (Exception e) {
                Toast.makeText(this, "Unable to open Usage Access settings", Toast.LENGTH_SHORT).show();
            }
        });

        btnGrantOverlay.setOnClickListener(v -> {
            try {
                Intent intent = new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName()));
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(this, "Unable to open Overlay settings", Toast.LENGTH_SHORT).show();
            }
        });

        btnGrantA11y.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            } catch (Exception e) {
                Toast.makeText(this, "Unable to open Accessibility settings", Toast.LENGTH_SHORT).show();
            }
        });

        btnSetPasscode.setOnClickListener(v ->
                new SetPasswordFragment().setCallback(password -> {
                    if (password != null && !password.isEmpty()) {
                        PrefMgr.setAmarokPassword(HashUtil.calculateHash(password));
                        refreshPermissionCards();
                    }
                }).show(getSupportFragmentManager(), "applock_pwd"));

        chipShowSystem.setOnCheckedChangeListener((btn, checked) -> {
            showSystemApps = checked;
            filterApps();
        });

        etSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                searchQuery = s != null ? s.toString().trim() : "";
                filterApps();
            }
            @Override public void afterTextChanged(Editable s) {}
        });

        adapter = new AppLockAdapter(this::toggleAppLocked);
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);
    }

    private void refreshPermissionCards() {
        boolean hasUsage = AppLockManager.hasUsageStatsPermission(this);
        boolean hasOverlay = AppLockManager.hasOverlayPermission(this);
        boolean hasPassword = PrefMgr.getAmarokPassword() != null;

        btnGrantUsage.setEnabled(!hasUsage);
        btnGrantUsage.setText(hasUsage ? "Usage Access Granted" : "Grant Usage Access");

        btnGrantOverlay.setEnabled(!hasOverlay);
        btnGrantOverlay.setText(hasOverlay ? "Overlay Permission Granted" : "Grant Display Over Apps");

        btnSetPasscode.setVisibility(hasPassword ? View.GONE : View.VISIBLE);
        cardPermissions.setVisibility((hasUsage && hasOverlay && hasPassword) ? View.GONE : View.VISIBLE);

        if (hasUsage && PrefMgr.isAppLockEnabled()) {
            AppLockManager.syncMonitorService(this);
        }
    }

    private void updateHeaderSummary() {
        int lockedCount = PrefMgr.getLockedApps().size();
        boolean active = PrefMgr.isAppLockEnabled();
        tvStatusSummary.setText(String.format(
                Locale.getDefault(),
                "%s • %d %s protected",
                active ? "Active" : "Paused",
                lockedCount,
                lockedCount == 1 ? "app" : "apps"
        ));
        tvRelockPolicy.setText(formatRelockPolicy(PrefMgr.getAppLockRelockMode()));
    }

    private String formatRelockPolicy(int mode) {
        return switch (mode) {
            case PrefMgr.APPLOCK_RELOCK_IMMEDIATE -> "Immediately on leave";
            case PrefMgr.APPLOCK_RELOCK_30S -> "After 30 seconds";
            case PrefMgr.APPLOCK_RELOCK_60S -> "After 1 minute";
            case PrefMgr.APPLOCK_RELOCK_300S -> "After 5 minutes";
            default -> "When screen turns off";
        };
    }

    private void showRelockPolicyDialog() {
        String[] labels = {
                "When screen turns off (Recommended)",
                "Immediately on leave",
                "After 30 seconds",
                "After 1 minute",
                "After 5 minutes"
        };
        int[] values = {
                PrefMgr.APPLOCK_RELOCK_SCREEN_OFF,
                PrefMgr.APPLOCK_RELOCK_IMMEDIATE,
                PrefMgr.APPLOCK_RELOCK_30S,
                PrefMgr.APPLOCK_RELOCK_60S,
                PrefMgr.APPLOCK_RELOCK_300S
        };
        int current = PrefMgr.getAppLockRelockMode();
        int checked = 0;
        for (int i = 0; i < values.length; i++) {
            if (values[i] == current) {
                checked = i;
                break;
            }
        }
        new MaterialAlertDialogBuilder(this)
                .setTitle("AppLock Relock Policy")
                .setSingleChoiceItems(labels, checked, (dialog, which) -> {
                    PrefMgr.setAppLockRelockMode(values[which]);
                    AppLockManager.clearAllUnlocks();
                    updateHeaderSummary();
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void loadInstalledApps() {
        progressBar.setVisibility(View.VISIBLE);
        AppExecutors.io().execute(() -> {
            appInfoUtil.refresh();
            filterAppsSync();
        });
    }

    private void filterApps() {
        AppExecutors.io().execute(this::filterAppsSync);
    }

    private void filterAppsSync() {
        List<AppInfo> raw = appInfoUtil.getFilteredApps(
                searchQuery.isEmpty() ? null : searchQuery,
                showSystemApps,
                false
        );
        String selfPkg = getPackageName();
        Set<String> locked = PrefMgr.getLockedApps();

        // Exclude Amarok itself and sort locked apps to top
        List<AppInfo> result = new ArrayList<>();
        List<AppInfo> unlockedList = new ArrayList<>();
        for (AppInfo app : raw) {
            if (selfPkg.equals(app.packageName())) continue;
            if (locked.contains(app.packageName())) {
                result.add(app);
            } else {
                unlockedList.add(app);
            }
        }
        result.addAll(unlockedList);

        AppExecutors.postToMain(() -> {
            if (isFinishing() || isDestroyed()) return;
            progressBar.setVisibility(View.GONE);
            adapter.refreshLockedCache();
            adapter.submitList(result);
        });
    }

    private void toggleAppLocked(AppInfo app, boolean locked) {
        Set<String> lockedSet = PrefMgr.getLockedApps();
        if (locked) {
            lockedSet.add(app.packageName());
        } else {
            lockedSet.remove(app.packageName());
        }
        PrefMgr.setLockedApps(lockedSet);
        AppLockManager.syncMonitorService(this);
        updateHeaderSummary();
    }

    private static class AppLockAdapter extends ListAdapter<AppInfo, AppLockAdapter.VH> {
        interface OnToggle {
            void onToggle(AppInfo app, boolean locked);
        }

        private final OnToggle onToggle;
        private Set<String> lockedCache;

        AppLockAdapter(OnToggle onToggle) {
            super(new DiffUtil.ItemCallback<>() {
                @Override
                public boolean areItemsTheSame(@NonNull AppInfo o, @NonNull AppInfo n) {
                    return o.packageName().equals(n.packageName());
                }

                @Override
                public boolean areContentsTheSame(@NonNull AppInfo o, @NonNull AppInfo n) {
                    return o.packageName().equals(n.packageName()) && o.label().equals(n.label());
                }
            });
            this.onToggle = onToggle;
            refreshLockedCache();
        }

        void refreshLockedCache() {
            lockedCache = PrefMgr.getLockedApps();
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_applock_app, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            AppInfo app = getItem(position);
            boolean isLocked = lockedCache.contains(app.packageName());
            holder.ivIcon.setImageDrawable(app.icon());
            holder.tvName.setText(app.label());
            holder.tvPkg.setText(app.packageName());
            holder.swLock.setOnCheckedChangeListener(null);
            holder.swLock.setChecked(isLocked);
            holder.swLock.setOnCheckedChangeListener((btn, checked) -> {
                if (checked) lockedCache.add(app.packageName());
                else lockedCache.remove(app.packageName());
                onToggle.onToggle(app, checked);
            });
            holder.itemView.setOnClickListener(v -> holder.swLock.toggle());
        }

        static class VH extends RecyclerView.ViewHolder {
            final ImageView ivIcon;
            final TextView tvName;
            final TextView tvPkg;
            final MaterialSwitch swLock;

            VH(@NonNull View itemView) {
                super(itemView);
                ivIcon = itemView.findViewById(R.id.applock_item_iv_icon);
                tvName = itemView.findViewById(R.id.applock_item_tv_name);
                tvPkg = itemView.findViewById(R.id.applock_item_tv_pkg);
                swLock = itemView.findViewById(R.id.applock_item_sw_lock);
            }
        }
    }
}
