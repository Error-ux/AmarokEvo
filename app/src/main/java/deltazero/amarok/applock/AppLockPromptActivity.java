package deltazero.amarok.applock;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.WindowManager;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.core.view.WindowCompat;

import com.google.android.material.button.MaterialButton;

import java.util.List;

import deltazero.amarok.PrefMgr;
import deltazero.amarok.R;
import deltazero.amarok.ui.views.HexPatternView;
import deltazero.amarok.utils.DynamicMasterLock;
import deltazero.amarok.utils.HashUtil;

/**
 * Per-app configurable Midnight Violet M3 lock screen supporting 6-digit PIN,
 * Dynamic Master Lock, 7-node Hex Pattern, and BiometricPrompt.
 */
public class AppLockPromptActivity extends AppCompatActivity {
    public static final String EXTRA_TARGET_PACKAGE = "extra_target_package";

    private String targetPackage;
    private PerAppLockRule appRule;

    private TextView tvSubtitle;
    private View dotsContainer;
    private View[] dots;
    private GridLayout keypad;
    private HexPatternView hexPatternView;
    private MaterialButton btnSwitchMode;
    private MaterialButton btnBioKey;

    private BiometricPrompt biometricPrompt;
    private BiometricPrompt.PromptInfo promptInfo;
    private boolean unlocked = false;
    private boolean patternMode = false;
    private final StringBuilder pinBuffer = new StringBuilder();
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);

        targetPackage = getIntent().getStringExtra(EXTRA_TARGET_PACKAGE);
        if (targetPackage == null || targetPackage.isEmpty()) {
            finish();
            return;
        }

        appRule = PrefMgr.getPerAppLockRule(targetPackage);
        if (appRule.blurPreview || PrefMgr.getBlockScreenshots()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        }
        if (appRule.hideFromRecents) {
            ActivityManager am = (ActivityManager) getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) {
                List<ActivityManager.AppTask> tasks = am.getAppTasks();
                if (!tasks.isEmpty()) {
                    tasks.get(0).setExcludeFromRecents(true);
                }
            }
        }

        setContentView(R.layout.activity_applock_prompt);

        ImageView ivAppIcon = findViewById(R.id.applock_prompt_iv_icon);
        TextView tvAppName = findViewById(R.id.applock_prompt_tv_app_name);
        tvSubtitle = findViewById(R.id.applock_prompt_tv_subtitle);
        dotsContainer = findViewById(R.id.applock_prompt_dots_container);
        keypad = findViewById(R.id.applock_prompt_keypad);
        hexPatternView = findViewById(R.id.applock_prompt_hex_pattern);
        btnSwitchMode = findViewById(R.id.applock_prompt_btn_switch_mode);
        btnBioKey = findViewById(R.id.al_key_bio);

        dots = new View[]{
                findViewById(R.id.applock_dot_0),
                findViewById(R.id.applock_dot_1),
                findViewById(R.id.applock_dot_2),
                findViewById(R.id.applock_dot_3),
                findViewById(R.id.applock_dot_4),
                findViewById(R.id.applock_dot_5)
        };

        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo appInfo = pm.getApplicationInfo(targetPackage, 0);
            tvAppName.setText(pm.getApplicationLabel(appInfo));
            Drawable icon = pm.getApplicationIcon(appInfo);
            ivAppIcon.setImageDrawable(icon);
        } catch (Exception e) {
            tvAppName.setText(targetPackage);
            ivAppIcon.setImageResource(R.drawable.lock_black_24dp);
        }

        setupKeypad();
        setupPattern();

        boolean hasPattern = PrefMgr.getAmarokPatternHash() != null;
        if (PerAppLockRule.METHOD_PATTERN.equals(appRule.method) && hasPattern) {
            patternMode = true;
        } else if (PerAppLockRule.METHOD_GLOBAL.equals(appRule.method)
                && hasPattern && PrefMgr.getAmarokPassword() == null && !PrefMgr.isDynamicLockEnabled()) {
            patternMode = true;
        }

        btnSwitchMode.setVisibility(hasPattern ? View.VISIBLE : View.GONE);
        btnSwitchMode.setOnClickListener(v -> {
            patternMode = !patternMode;
            applyModeUi();
        });

        findViewById(R.id.applock_prompt_btn_cancel).setOnClickListener(v -> navigateHome());

        boolean biometricCapable = (PrefMgr.isAppLockBiometricEnabled()
                || PerAppLockRule.METHOD_BIOMETRIC.equals(appRule.method))
                && BiometricManager.from(this).canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                                | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                == BiometricManager.BIOMETRIC_SUCCESS;

        if (biometricCapable) {
            btnBioKey.setVisibility(View.VISIBLE);
            setupBiometrics();
            btnBioKey.setOnClickListener(v -> triggerBiometric());
            triggerBiometric();
        } else {
            btnBioKey.setVisibility(View.INVISIBLE);
        }

        applyModeUi();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                navigateHome();
            }
        });
    }

    private void applyModeUi() {
        pinBuffer.setLength(0);
        updateDots(false);
        hexPatternView.clearPattern();

        if (patternMode) {
            dotsContainer.setVisibility(View.GONE);
            keypad.setVisibility(View.GONE);
            hexPatternView.setVisibility(View.VISIBLE);
            tvSubtitle.setText("Draw Hex Pattern to unlock");
            tvSubtitle.setTextColor(getColor(R.color.midnight_on_surface_variant));
            btnSwitchMode.setText("Use PIN");
        } else {
            dotsContainer.setVisibility(View.VISIBLE);
            keypad.setVisibility(View.VISIBLE);
            hexPatternView.setVisibility(View.GONE);
            String label = PerAppLockRule.METHOD_DYNAMIC.equals(appRule.method)
                    ? "Enter Dynamic Master Code"
                    : "Protected by amarokEvo AppLock";
            tvSubtitle.setText(label);
            tvSubtitle.setTextColor(getColor(R.color.midnight_on_surface_variant));
            btnSwitchMode.setText("Use Pattern");
        }
    }

    private void setupKeypad() {
        int[] keyIds = {
                R.id.al_key_0, R.id.al_key_1, R.id.al_key_2,
                R.id.al_key_3, R.id.al_key_4, R.id.al_key_5,
                R.id.al_key_6, R.id.al_key_7, R.id.al_key_8, R.id.al_key_9
        };
        for (int d = 0; d < keyIds.length; d++) {
            final String dStr = String.valueOf(d);
            findViewById(keyIds[d]).setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                if (pinBuffer.length() < 6) {
                    pinBuffer.append(dStr);
                    updateDots(false);
                    checkPasscodeBuffer();
                }
            });
        }
        findViewById(R.id.al_key_backspace).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (pinBuffer.length() > 0) {
                pinBuffer.deleteCharAt(pinBuffer.length() - 1);
                updateDots(false);
            }
        });
    }

    private void checkPasscodeBuffer() {
        String entered = pinBuffer.toString();

        // Accept Dynamic Master Lock if app uses DYNAMIC method OR global dynamic lock is enabled
        boolean allowDynamic = PerAppLockRule.METHOD_DYNAMIC.equals(appRule.method)
                || PrefMgr.isDynamicLockEnabled();
        if (allowDynamic && entered.length() == 4) {
            java.util.Calendar now = java.util.Calendar.getInstance();
            int[] order = DynamicMasterLock.parseOrder(PrefMgr.getDynamicLockOrder());
            String code = DynamicMasterLock.computeCode(now, order,
                    PrefMgr.getDynamicLockOp(), PrefMgr.getDynamicLockOffset());
            if (entered.equals(code)) {
                onUnlockSuccess();
                return;
            }
        }

        String storedHash = PrefMgr.getAmarokPassword();
        if (entered.length() >= 3 && storedHash != null && HashUtil.verifyHash(entered, storedHash)) {
            if (HashUtil.isLegacyHash(storedHash)) {
                PrefMgr.setAmarokPassword(HashUtil.calculateHash(entered));
            }
            onUnlockSuccess();
            return;
        }

        if (storedHash == null && !allowDynamic) {
            onUnlockSuccess();
            return;
        }

        if (pinBuffer.length() >= 6) {
            updateDots(true);
            tvSubtitle.setText(R.string.password_incorrect);
            tvSubtitle.setTextColor(getColor(R.color.midnight_error));
            handler.postDelayed(() -> {
                pinBuffer.setLength(0);
                updateDots(false);
                tvSubtitle.setText("Protected by amarokEvo AppLock");
                tvSubtitle.setTextColor(getColor(R.color.midnight_on_surface_variant));
            }, 650);
        }
    }

    private void updateDots(boolean error) {
        int filled = getColor(error ? R.color.midnight_error : R.color.midnight_primary);
        int empty = getColor(R.color.midnight_outline_variant);
        for (int i = 0; i < dots.length; i++) {
            boolean on = i < pinBuffer.length();
            dots[i].setBackgroundTintList(ColorStateList.valueOf(on ? filled : empty));
        }
    }

    private void setupPattern() {
        hexPatternView.setInvisMode(PrefMgr.getEnableInvisPattern());
        hexPatternView.setOnPatternListener(new HexPatternView.OnPatternListener() {
            @Override
            public void onPatternStart() {
                handler.removeCallbacksAndMessages(null);
            }

            @Override
            public void onPatternComplete(@NonNull List<Integer> nodes) {
                String serialized = HexPatternView.serializePattern(nodes);
                String stored = PrefMgr.getAmarokPatternHash();
                if (stored == null || HashUtil.verifyHash(serialized, stored)) {
                    onUnlockSuccess();
                } else {
                    hexPatternView.setErrorState(true);
                    tvSubtitle.setText("Incorrect pattern");
                    tvSubtitle.setTextColor(getColor(R.color.midnight_error));
                    handler.postDelayed(() -> {
                        hexPatternView.clearPattern();
                        tvSubtitle.setText("Draw Hex Pattern to unlock");
                        tvSubtitle.setTextColor(getColor(R.color.midnight_on_surface_variant));
                    }, 650);
                }
            }
        });
    }

    private void setupBiometrics() {
        biometricPrompt = new BiometricPrompt(
                this,
                ContextCompat.getMainExecutor(this),
                new BiometricPrompt.AuthenticationCallback() {
                    @Override
                    public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                        onUnlockSuccess();
                    }

                    @Override
                    public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                        // Fall back quietly
                    }
                }
        );
        promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Protected App")
                .setSubtitle("Verify your identity to continue")
                .setNegativeButtonText("Use Passcode")
                .build();
    }

    private void triggerBiometric() {
        if (biometricPrompt != null && promptInfo != null) {
            biometricPrompt.authenticate(promptInfo);
        }
    }

    private void onUnlockSuccess() {
        unlocked = true;
        AppLockManager.markPackageUnlocked(targetPackage);
        finish();
    }

    private void navigateHome() {
        AppLockManager.clearPendingPrompt(targetPackage);
        Intent home = new Intent(Intent.ACTION_MAIN);
        home.addCategory(Intent.CATEGORY_HOME);
        home.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(home);
        finish();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (!unlocked) {
            AppLockManager.clearPendingPrompt(targetPackage);
        }
        super.onDestroy();
    }
}
