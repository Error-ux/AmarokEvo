package deltazero.amarok.applock;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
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
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import deltazero.amarok.PrefMgr;
import deltazero.amarok.R;
import deltazero.amarok.utils.HashUtil;

/**
 * Secure FLAG_SECURE lock screen shown whenever a user opens a locked app.
 * Supports BiometricPrompt + Amarok PIN/Password and prevents bypass via the Back button.
 */
public class AppLockPromptActivity extends AppCompatActivity {
    public static final String EXTRA_TARGET_PACKAGE = "extra_target_package";

    private String targetPackage;
    private TextInputLayout tilPasscode;
    private TextInputEditText etPasscode;
    private BiometricPrompt biometricPrompt;
    private BiometricPrompt.PromptInfo promptInfo;
    private boolean unlocked = false;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setContentView(R.layout.activity_applock_prompt);

        targetPackage = getIntent().getStringExtra(EXTRA_TARGET_PACKAGE);
        if (targetPackage == null || targetPackage.isEmpty()) {
            finish();
            return;
        }

        ImageView ivAppIcon = findViewById(R.id.applock_prompt_iv_icon);
        TextView tvAppName = findViewById(R.id.applock_prompt_tv_app_name);
        TextView tvSubtitle = findViewById(R.id.applock_prompt_tv_subtitle);
        tilPasscode = findViewById(R.id.applock_prompt_til_passcode);
        etPasscode = findViewById(R.id.applock_prompt_et_passcode);
        MaterialButton btnUnlock = findViewById(R.id.applock_prompt_btn_unlock);
        MaterialButton btnBiometric = findViewById(R.id.applock_prompt_btn_biometric);
        MaterialButton btnCancel = findViewById(R.id.applock_prompt_btn_cancel);

        // Load locked app metadata
        try {
            PackageManager pm = getPackageManager();
            ApplicationInfo appInfo = pm.getApplicationInfo(targetPackage, 0);
            CharSequence label = pm.getApplicationLabel(appInfo);
            Drawable icon = pm.getApplicationIcon(appInfo);
            tvAppName.setText(label);
            ivAppIcon.setImageDrawable(icon);
        } catch (Exception e) {
            tvAppName.setText(targetPackage);
            ivAppIcon.setImageResource(R.drawable.lock_black_24dp);
        }

        tvSubtitle.setText("Protected by Amarok AppLock");

        etPasscode.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                tilPasscode.setError(null);
                tilPasscode.setErrorEnabled(false);
            }
        });
        etPasscode.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                verifyPasscode();
                return true;
            }
            return false;
        });

        btnUnlock.setOnClickListener(v -> verifyPasscode());
        btnCancel.setOnClickListener(v -> navigateHome());

        boolean biometricCapable = PrefMgr.isAppLockBiometricEnabled()
                && BiometricManager.from(this).canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                == BiometricManager.BIOMETRIC_SUCCESS;

        if (biometricCapable) {
            btnBiometric.setVisibility(View.VISIBLE);
            setupBiometrics();
            btnBiometric.setOnClickListener(v -> triggerBiometric());
            triggerBiometric();
        } else {
            btnBiometric.setVisibility(View.GONE);
        }

        // Pressing Back always exits to Home so the locked app cannot be bypassed
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                navigateHome();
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
                        // Fall back quietly to passcode entry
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

    private void verifyPasscode() {
        Editable text = etPasscode.getText();
        String entered = text != null ? text.toString() : "";
        String storedHash = PrefMgr.getAmarokPassword();

        if (storedHash == null || HashUtil.verifyHash(entered, storedHash)) {
            if (storedHash != null && HashUtil.isLegacyHash(storedHash)) {
                PrefMgr.setAmarokPassword(HashUtil.calculateHash(entered));
            }
            onUnlockSuccess();
        } else {
            tilPasscode.setError(getString(R.string.password_incorrect));
            etPasscode.setText("");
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
        if (!unlocked) {
            AppLockManager.clearPendingPrompt(targetPackage);
        }
        super.onDestroy();
    }
}
