package deltazero.amarok.applock;

import android.app.admin.DevicePolicyManager;
import android.content.ComponentName;
import android.content.Context;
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
import java.util.Map;
import java.util.Set;

import deltazero.amarok.AmarokActivity;
import deltazero.amarok.PrefMgr;
import deltazero.amarok.R;
import deltazero.amarok.receivers.AdminReceiver;
import deltazero.amarok.ui.SetPasswordFragment;
import deltazero.amarok.utils.AppExecutors;
import deltazero.amarok.utils.AppInfoUtil;
import deltazero.amarok.utils.AppInfoUtil.AppInfo;
import deltazero.amarok.utils.HashUtil;

/**
 * Material 3 AppLock Manager featuring Admin Guard toggle, 3x3 T9 dialer filter,
 * per-app unlock/autolock customizer, and permission onboarding.
 */
public class AppLockConfigActivity extends AmarokActivity {

    public static void start(@NonNull Context context) {
        context.startActivity(new Intent(context, AppLockConfigActivity.class));
    }

    private MaterialSwitch swMasterEnable;
    private MaterialSwitch swBiometric;
    private MaterialButton btnAdminGuard;
    private TextView tvStatusSummary;
    private TextView tvRelockPolicy;
    private TextView tvT9Display;
    private MaterialButton btnT9LockedOnly;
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
    private boolean lockedOnlyFilter = false;
    private String searchQuery = "";
    private final StringBuilder t9Digits = new StringBuilder();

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
        refreshAdminGuardBadge();
        updateHeaderSummary();
    }

    private void initViews() {
        MaterialToolbar toolbar = findViewById(R.id.applock_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        swMasterEnable = findViewById(R.id.applock_sw_master);
        swBiometric = findViewById(R.id.applock_sw_biometric);
        btnAdminGuard = findViewById(R.id.applock_btn_admin_guard);
        tvStatusSummary = findViewById(R.id.applock_tv_summary);
        tvRelockPolicy = findViewById(R.id.applock_tv_relock_value);
        tvT9Display = findViewById(R.id.applock_t9_display);
        btnT9LockedOnly = findViewById(R.id.t9_btn_1);
        cardPermissions = findViewById(R.id.applock_card_permissions);
        btnGrantUsage = findViewById(R.id.applock_btn_usage);
        btnGrantOverlay = findViewById(R.id.applock_btn_overlay);
        btnGrantA11y = findViewById(R.id.applock_btn_a11y);
        btnSetPasscode = findViewById(R.id.applock_btn_set_passcode);
        chipShowSystem = findViewById(R.id.applock_chip_system);
        etSearch = findViewById(R.id.applock_et_search);
        progressBar = findViewById(R.id.applock_progress);
        recyclerView = findViewById(R.id.applock_rv_apps);

        btnAdminGuard.setOnClickListener(v -> toggleDeviceAdmin());

        swMasterEnable.setChecked(PrefMgr.isAppLockEnabled());
        swMasterEnable.setOnCheckedChangeListener((btn, checked) -> {
            if (checked && !PrefMgr.hasAnyVaultLockConfigured()) {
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
                startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())));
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

        setupT9Dialer();

        adapter = new AppLockAdapter(this::toggleAppLocked, app ->
                PerAppLockBottomSheet.newInstance(app.packageName(), app.label())
                        .setListener(rule -> adapter.notifyDataSetChanged())
                        .show(getSupportFragmentManager(), "per_app_rule"));
        recyclerView.setLayoutManager(new LinearLayoutManager(this));
        recyclerView.setAdapter(adapter);
    }

    private void setupT9Dialer() {
        btnT9LockedOnly.setOnClickListener(v -> {
            lockedOnlyFilter = !lockedOnlyFilter;
            updateT9Display();
            filterApps();
        });

        int[] digitIds = {
                R.id.t9_btn_2, R.id.t9_btn_3, R.id.t9_btn_4, R.id.t9_btn_5,
                R.id.t9_btn_6, R.id.t9_btn_7, R.id.t9_btn_8, R.id.t9_btn_9
        };
        for (int i = 0; i < digitIds.length; i++) {
            final char digitChar = (char) ('2' + i);
            findViewById(digitIds[i]).setOnClickListener(v -> {
                if (t9Digits.length() < 12) {
                    t9Digits.append(digitChar);
                    updateT9Display();
                    filterApps();
                }
            });
        }

        findViewById(R.id.t9_btn_1).setOnLongClickListener(v -> {
            lockedOnlyFilter = false;
            t9Digits.setLength(0);
            updateT9Display();
            filterApps();
            return true;
        });

        findViewById(R.id.applock_t9_backspace).setOnClickListener(v -> {
            if (t9Digits.length() > 0) {
                t9Digits.deleteCharAt(t9Digits.length() - 1);
                updateT9Display();
                filterApps();
            }
        });

        findViewById(R.id.applock_t9_clear).setOnClickListener(v -> {
            t9Digits.setLength(0);
            lockedOnlyFilter = false;
            updateT9Display();
            filterApps();
        });

        updateT9Display();
    }

    private void updateT9Display() {
        btnT9LockedOnly.setBackgroundTintList(getColorStateList(
                lockedOnlyFilter ? R.color.midnight_primary_container : R.color.midnight_surface_container_high));
        if (t9Digits.length() == 0 && !lockedOnlyFilter) {
            tvT9Display.setText("T9 Dialer Filter · Tap digits");
        } else {
            StringBuilder sb = new StringBuilder();
            if (lockedOnlyFilter) sb.append("[LOCKED] ");
            if (t9Digits.length() > 0) sb.append("T9: ").append(t9Digits);
            tvT9Display.setText(sb.toString().trim());
        }
    }

    private void refreshAdminGuardBadge() {
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        ComponentName comp = new ComponentName(this, AdminReceiver.class);
        boolean active = dpm != null && dpm.isAdminActive(comp);
        btnAdminGuard.setText(active ? "Admin Active" : "Admin Guard");
        btnAdminGuard.setBackgroundTintList(getColorStateList(
                active ? R.color.midnight_primary_container : R.color.midnight_surface_container));
    }

    private void toggleDeviceAdmin() {
        DevicePolicyManager dpm = (DevicePolicyManager) getSystemService(DEVICE_POLICY_SERVICE);
        ComponentName comp = new ComponentName(this, AdminReceiver.class);
        if (dpm != null && dpm.isAdminActive(comp)) {
            dpm.removeActiveAdmin(comp);
            Toast.makeText(this, "Device Admin Guard disabled", Toast.LENGTH_SHORT).show();
            refreshAdminGuardBadge();
        } else {
            Intent intent = new Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN);
            intent.putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, comp);
            intent.putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                    "Prevents unauthorized uninstall of amarokEvo while AppLock is protecting your apps.");
            try {
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(this, "Device Admin unsupported on this device", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void refreshPermissionCards() {
        boolean hasUsage = AppLockManager.hasUsageStatsPermission(this);
        boolean hasOverlay = AppLockManager.hasOverlayPermission(this);
        boolean hasLockSecret = PrefMgr.hasAnyVaultLockConfigured();

        btnGrantUsage.setEnabled(!hasUsage);
        btnGrantUsage.setText(hasUsage ? "Usage Access Granted" : "Grant Usage Access");

        btnGrantOverlay.setEnabled(!hasOverlay);
        btnGrantOverlay.setText(hasOverlay ? "Overlay Permission Granted" : "Grant Display Over Apps");

        btnSetPasscode.setVisibility(hasLockSecret ? View.GONE : View.VISIBLE);
        cardPermissions.setVisibility((hasUsage && hasOverlay && hasLockSecret) ? View.GONE : View.VISIBLE);

        if (hasUsage && PrefMgr.isAppLockEnabled()) {
            AppLockManager.syncMonitorService(this);
        }
    }

    private void updateHeaderSummary() {
        int lockedCount = PrefMgr.getLockedApps().size();
        boolean active = PrefMgr.isAppLockEnabled();
        tvStatusSummary.setText(String.format(
                Locale.getDefault(),
                "%s · %d %s protected",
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
                    adapter.notifyDataSetChanged();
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
        String t9 = t9Digits.toString();

        List<AppInfo> result = new ArrayList<>();
        List<AppInfo> unlockedList = new ArrayList<>();
        for (AppInfo app : raw) {
            if (selfPkg.equals(app.packageName())) continue;
            boolean isLocked = locked.contains(app.packageName());
            if (lockedOnlyFilter && !isLocked) continue;
            if (!t9.isEmpty() && !matchesT9(app.label(), t9) && !matchesT9(app.packageName(), t9)) {
                continue;
            }
            if (isLocked) {
                result.add(app);
            } else {
                unlockedList.add(app);
            }
        }
        result.addAll(unlockedList);

        AppExecutors.postToMain(() -> {
            if (isFinishing() || isDestroyed()) return;
            progressBar.setVisibility(View.GONE);
            adapter.refreshCaches();
            adapter.submitList(result);
        });
    }

    private static boolean matchesT9(@NonNull String text, @NonNull String digits) {
        StringBuilder mapped = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = Character.toLowerCase(text.charAt(i));
            mapped.append(charToT9Digit(c));
        }
        return mapped.toString().contains(digits);
    }

    private static char charToT9Digit(char c) {
        if (c >= 'a' && c <= 'c') return '2';
        if (c >= 'd' && c <= 'f') return '3';
        if (c >= 'g' && c <= 'i') return '4';
        if (c >= 'j' && c <= 'l') return '5';
        if (c >= 'm' && c <= 'o') return '6';
        if (c >= 'p' && c <= 's') return '7';
        if (c >= 't' && c <= 'v') return '8';
        if (c >= 'w' && c <= 'z') return '9';
        if (c >= '0' && c <= '9') return c;
        return ' ';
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

        interface OnCustomize {
            void onCustomize(AppInfo app);
        }

        private final OnToggle onToggle;
        private final OnCustomize onCustomize;
        private Set<String> lockedCache;
        private Map<String, PerAppLockRule> ruleMap;
        private int globalRelock;

        AppLockAdapter(OnToggle onToggle, OnCustomize onCustomize) {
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
            this.onCustomize = onCustomize;
            refreshCaches();
        }

        void refreshCaches() {
            lockedCache = PrefMgr.getLockedApps();
            ruleMap = PrefMgr.getAllPerAppLockRules();
            globalRelock = PrefMgr.getAppLockRelockMode();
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
            PerAppLockRule rule = ruleMap.get(app.packageName());
            if (rule == null) rule = new PerAppLockRule(app.packageName());

            holder.ivIcon.setImageDrawable(app.icon());
            holder.tvName.setText(app.label());
            holder.tvRuleSummary.setText(rule.getSummaryLine(globalRelock));

            holder.swLock.setOnCheckedChangeListener(null);
            holder.swLock.setChecked(isLocked);
            holder.swLock.setOnCheckedChangeListener((btn, checked) -> {
                if (checked) lockedCache.add(app.packageName());
                else lockedCache.remove(app.packageName());
                onToggle.onToggle(app, checked);
            });

            holder.btnTune.setOnClickListener(v -> onCustomize.onCustomize(app));
            holder.itemView.setOnClickListener(v -> holder.swLock.toggle());
        }

        static class VH extends RecyclerView.ViewHolder {
            final ImageView ivIcon;
            final TextView tvName;
            final TextView tvRuleSummary;
            final MaterialButton btnTune;
            final MaterialSwitch swLock;

            VH(@NonNull View itemView) {
                super(itemView);
                ivIcon = itemView.findViewById(R.id.applock_item_iv_icon);
                tvName = itemView.findViewById(R.id.applock_item_tv_name);
                tvRuleSummary = itemView.findViewById(R.id.applock_item_tv_pkg);
                btnTune = itemView.findViewById(R.id.applock_item_btn_tune);
                swLock = itemView.findViewById(R.id.applock_item_sw_lock);
            }
        }
    }
}
