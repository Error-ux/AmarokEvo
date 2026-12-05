package deltazero.amarok.ui;

import android.content.res.ColorStateList;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.widget.GridLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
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
import deltazero.amarok.utils.SecurityUtil;

public class SecurityAuthActivity extends AppCompatActivity {

    private PasswordAuthFragment passwordAuthFragment;
    private BiometricPrompt biometricPrompt;
    private BiometricPrompt.PromptInfo biometricPromptInfo;

    private TextView tvTitle, tvSubtitle;
    private View dotsContainer;
    private View[] dots;
    private GridLayout pinKeypad;
    private HexPatternView hexPatternView;
    private MaterialButton btnSwitchMode, btnPasswordFallback, btnBioKey;

    private final StringBuilder pinBuffer = new StringBuilder();
    private boolean isPatternMode = false;
    private final Handler handler = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0);
        else
            overridePendingTransition(0, 0);

        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_security_auth);

        tvTitle = findViewById(R.id.auth_tv_title);
        tvSubtitle = findViewById(R.id.auth_tv_subtitle);
        dotsContainer = findViewById(R.id.auth_dots_container);
        pinKeypad = findViewById(R.id.auth_pin_keypad);
        hexPatternView = findViewById(R.id.auth_hex_pattern);
        btnSwitchMode = findViewById(R.id.auth_btn_switch_mode);
        btnPasswordFallback = findViewById(R.id.auth_btn_password_fallback);
        btnBioKey = findViewById(R.id.auth_key_bio);

        dots = new View[]{
                findViewById(R.id.auth_dot_0),
                findViewById(R.id.auth_dot_1),
                findViewById(R.id.auth_dot_2),
                findViewById(R.id.auth_dot_3),
                findViewById(R.id.auth_dot_4),
                findViewById(R.id.auth_dot_5)
        };

        setupPinKeypad();
        setupHexPattern();
        setupBiometrics();

        passwordAuthFragment = new PasswordAuthFragment().setOnVerifiedCallback(isSucceeded -> {
            if (isSucceeded) onSuccess();
        });

        btnPasswordFallback.setOnClickListener(v -> {
            if (!passwordAuthFragment.isAdded()) {
                passwordAuthFragment.show(getSupportFragmentManager(), "pwd_fallback");
            }
        });

        boolean hasPattern = PrefMgr.getAmarokPatternHash() != null;
        boolean hasPinOrDyn = PrefMgr.getAmarokPassword() != null
                || PrefMgr.isDynamicLockEnabled()
                || PrefMgr.getDecoyPasscode() != null;

        isPatternMode = hasPattern && !hasPinOrDyn;
        btnSwitchMode.setVisibility(hasPattern ? View.VISIBLE : View.GONE);
        btnSwitchMode.setOnClickListener(v -> {
            isPatternMode = !isPatternMode;
            applyModeUi();
        });

        applyModeUi();

        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                onFail();
            }
        });
    }

    private void applyModeUi() {
        pinBuffer.setLength(0);
        updateDots(false);
        hexPatternView.clearPattern();

        if (isPatternMode) {
            dotsContainer.setVisibility(View.GONE);
            pinKeypad.setVisibility(View.GONE);
            hexPatternView.setVisibility(View.VISIBLE);
            tvTitle.setText(R.string.pattern_lock);
            tvSubtitle.setText(PrefMgr.getEnableInvisPattern()
                    ? "Stealth invisible pattern active"
                    : getString(R.string.draw_pattern_prompt));
            tvSubtitle.setTextColor(getColor(R.color.midnight_on_surface_variant));
            btnSwitchMode.setText("Use PIN");
        } else {
            dotsContainer.setVisibility(View.VISIBLE);
            pinKeypad.setVisibility(View.VISIBLE);
            hexPatternView.setVisibility(View.GONE);
            tvTitle.setText("Unlock amarokEvo");
            tvSubtitle.setText(PrefMgr.isDynamicLockEnabled()
                    ? "Enter Vault PIN or Dynamic Master Code"
                    : "Enter Vault PIN to unlock");
            tvSubtitle.setTextColor(getColor(R.color.midnight_on_surface_variant));
            btnSwitchMode.setText("Use Pattern");
        }
    }

    private void setupPinKeypad() {
        int[] keyIds = {
                R.id.auth_key_0, R.id.auth_key_1, R.id.auth_key_2,
                R.id.auth_key_3, R.id.auth_key_4, R.id.auth_key_5,
                R.id.auth_key_6, R.id.auth_key_7, R.id.auth_key_8, R.id.auth_key_9
        };
        for (int digit = 0; digit < keyIds.length; digit++) {
            final String dStr = String.valueOf(digit);
            findViewById(keyIds[digit]).setOnClickListener(v -> {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                onDigitPressed(dStr);
            });
        }
        findViewById(R.id.auth_key_backspace).setOnClickListener(v -> {
            v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
            if (pinBuffer.length() > 0) {
                pinBuffer.deleteCharAt(pinBuffer.length() - 1);
                updateDots(false);
            }
        });
        btnBioKey.setOnClickListener(v -> biometricAuthenticate());
    }

    private void onDigitPressed(String d) {
        if (pinBuffer.length() >= 6) return;
        pinBuffer.append(d);
        updateDots(false);
        checkPinBuffer();
    }

    private void checkPinBuffer() {
        String entered = pinBuffer.toString();

        // Check Duress wipe PIN
        String duressHash = PrefMgr.getDuressPasscode();
        if (entered.length() >= 4 && duressHash != null && HashUtil.verifyHash(entered, duressHash)) {
            PrefMgr.executeWipe(this);
            Toast.makeText(this, "Vault wiped successfully", Toast.LENGTH_LONG).show();
            onSuccess();
            return;
        }

        // Check Decoy Vault PIN
        String decoyHash = PrefMgr.getDecoyPasscode();
        if (entered.length() >= 4 && decoyHash != null && HashUtil.verifyHash(entered, decoyHash)) {
            if (HashUtil.isLegacyHash(decoyHash)) {
                PrefMgr.setDecoyPasscode(HashUtil.calculateHash(entered));
            }
            SecurityUtil.setDecoyMode(true);
            onSuccess();
            return;
        }

        // Check Dynamic Master Lock 4-digit rotating code
        if (DynamicMasterLock.isValidCode(entered)) {
            SecurityUtil.setDecoyMode(false);
            onSuccess();
            return;
        }

        // Check Master Password / PIN (3-6 digits)
        String passwordHash = PrefMgr.getAmarokPassword();
        if (entered.length() >= 3 && passwordHash != null && HashUtil.verifyHash(entered, passwordHash)) {
            if (HashUtil.isLegacyHash(passwordHash)) {
                PrefMgr.setAmarokPassword(HashUtil.calculateHash(entered));
            }
            SecurityUtil.setDecoyMode(false);
            onSuccess();
            return;
        }

        if (pinBuffer.length() >= 6) {
            updateDots(true);
            tvSubtitle.setText(R.string.password_incorrect);
            tvSubtitle.setTextColor(getColor(R.color.midnight_error));
            handler.postDelayed(() -> {
                pinBuffer.setLength(0);
                updateDots(false);
                tvSubtitle.setText(R.string.unlock_required);
                tvSubtitle.setTextColor(getColor(R.color.midnight_on_surface_variant));
            }, 650);
        }
    }

    private void updateDots(boolean error) {
        int filledColor = getColor(error ? R.color.midnight_error : R.color.midnight_primary);
        int emptyColor = getColor(R.color.midnight_outline_variant);
        for (int i = 0; i < dots.length; i++) {
            boolean filled = i < pinBuffer.length();
            dots[i].setBackgroundTintList(ColorStateList.valueOf(filled ? filledColor : emptyColor));
            dots[i].setScaleX(filled ? 1.15f : 0.85f);
            dots[i].setScaleY(filled ? 1.15f : 0.85f);
        }
    }

    private void setupHexPattern() {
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
                if (stored != null && HashUtil.verifyHash(serialized, stored)) {
                    SecurityUtil.setDecoyMode(false);
                    onSuccess();
                } else {
                    hexPatternView.setErrorState(true);
                    tvSubtitle.setText("Incorrect pattern. Try again.");
                    tvSubtitle.setTextColor(getColor(R.color.midnight_error));
                    handler.postDelayed(() -> {
                        hexPatternView.clearPattern();
                        tvSubtitle.setText(R.string.draw_pattern_prompt);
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
                    public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                        // Fall back quietly to PIN / pattern entry
                    }

                    @Override
                    public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                        SecurityUtil.setDecoyMode(false);
                        onSuccess();
                    }
                });

        biometricPromptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(getString(R.string.unlock_required))
                .setNegativeButtonText(getString(R.string.cancel))
                .build();
    }

    @Override
    protected void onResume() {
        if (!SecurityUtil.isUnlockRequired()) {
            finish();
            return;
        }
        super.onResume();
        boolean bioReady = PrefMgr.getEnableAmarokBiometricAuth()
                && BiometricManager.from(this).canAuthenticate(
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                                | BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                == BiometricManager.BIOMETRIC_SUCCESS;
        btnBioKey.setVisibility(bioReady ? View.VISIBLE : View.INVISIBLE);
        if (bioReady) {
            biometricAuthenticate();
        }
    }

    protected void onSuccess() {
        SecurityUtil.unlock();
        finish();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, android.R.anim.fade_out);
        else
            overridePendingTransition(0, android.R.anim.fade_out);
    }

    protected void onFail() {
        finishAffinity();
    }

    private void biometricAuthenticate() {
        if (biometricPrompt != null && biometricPromptInfo != null) {
            biometricPrompt.authenticate(biometricPromptInfo);
        }
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}