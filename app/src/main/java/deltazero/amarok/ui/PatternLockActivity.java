package deltazero.amarok.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;

import java.util.List;

import deltazero.amarok.PrefMgr;
import deltazero.amarok.R;
import deltazero.amarok.ui.views.HexPatternView;
import deltazero.amarok.utils.HashUtil;

/**
 * Configures (draws + confirms) a 7-node hexagonal unlock pattern saved in PrefMgr.
 */
public class PatternLockActivity extends AppCompatActivity {

    public static final String EXTRA_MODE = "extra_mode";
    public static final int MODE_SETUP = 1;

    private HexPatternView hexPatternView;
    private TextView tvTitle;
    private TextView tvSubtitle;
    private MaterialButton btnSecondary;

    private String firstAttemptSerialized = null;
    private final Handler handler = new Handler(Looper.getMainLooper());

    public static void startSetup(@NonNull Activity activity, int requestCode) {
        Intent intent = new Intent(activity, PatternLockActivity.class);
        intent.putExtra(EXTRA_MODE, MODE_SETUP);
        // noinspection deprecation
        activity.startActivityForResult(intent, requestCode);
    }

    public static void startSetup(@NonNull Activity activity,
                                  @NonNull androidx.activity.result.ActivityResultLauncher<Intent> launcher) {
        Intent intent = new Intent(activity, PatternLockActivity.class);
        intent.putExtra(EXTRA_MODE, MODE_SETUP);
        launcher.launch(intent);
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_pattern_lock);

        MaterialToolbar toolbar = findViewById(R.id.pattern_toolbar);
        toolbar.setNavigationOnClickListener(v -> {
            setResult(RESULT_CANCELED);
            finish();
        });

        tvTitle = findViewById(R.id.pattern_tv_title);
        tvSubtitle = findViewById(R.id.pattern_tv_subtitle);
        hexPatternView = findViewById(R.id.pattern_hex_view);
        btnSecondary = findViewById(R.id.pattern_btn_secondary);

        tvTitle.setText("Set Hex Pattern");
        tvSubtitle.setText(R.string.draw_pattern_prompt);
        btnSecondary.setText("Reset");
        btnSecondary.setOnClickListener(v -> {
            firstAttemptSerialized = null;
            hexPatternView.clearPattern();
            tvSubtitle.setText(R.string.draw_pattern_prompt);
            tvSubtitle.setTextColor(getColor(R.color.midnight_on_surface_variant));
        });

        hexPatternView.setOnPatternListener(new HexPatternView.OnPatternListener() {
            @Override
            public void onPatternStart() {
                handler.removeCallbacksAndMessages(null);
            }

            @Override
            public void onPatternComplete(@NonNull List<Integer> nodes) {
                if (nodes.size() < 4) {
                    hexPatternView.setErrorState(true);
                    tvSubtitle.setText(R.string.pattern_too_short);
                    tvSubtitle.setTextColor(getColor(R.color.midnight_error));
                    handler.postDelayed(() -> hexPatternView.clearPattern(), 650);
                    return;
                }

                String serialized = HexPatternView.serializePattern(nodes);
                if (firstAttemptSerialized == null) {
                    firstAttemptSerialized = serialized;
                    hexPatternView.clearPattern();
                    tvSubtitle.setText(R.string.confirm_pattern_prompt);
                    tvSubtitle.setTextColor(getColor(R.color.midnight_primary));
                } else if (firstAttemptSerialized.equals(serialized)) {
                    PrefMgr.setAmarokPatternHash(HashUtil.calculateHash(serialized));
                    Toast.makeText(PatternLockActivity.this, "Hex pattern saved", Toast.LENGTH_SHORT).show();
                    setResult(RESULT_OK);
                    finish();
                } else {
                    hexPatternView.setErrorState(true);
                    tvSubtitle.setText(R.string.pattern_mismatch);
                    tvSubtitle.setTextColor(getColor(R.color.midnight_error));
                    handler.postDelayed(() -> hexPatternView.clearPattern(), 750);
                }
            }
        });
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
