package deltazero.amarok.ui;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.chip.Chip;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.google.android.material.progressindicator.LinearProgressIndicator;

import java.util.Arrays;
import java.util.Calendar;
import java.util.Locale;

import deltazero.amarok.AmarokActivity;
import deltazero.amarok.PrefMgr;
import deltazero.amarok.R;
import deltazero.amarok.utils.DynamicMasterLock;

/**
 * Interactive configurator for the time-derived rotating Dynamic Master Lock PIN engine.
 */
public class DynamicMasterLockActivity extends AmarokActivity {

    private static final String[] DIGIT_SYMBOLS = {"H₁", "H₂", "M₁", "M₂"};

    private TextView tvRotationBadge;
    private TextView tvLivePin;
    private TextView tvFormulaReadout;
    private TextView tvOffset;
    private LinearProgressIndicator progressRotation;
    private MaterialSwitch swEnable;
    private MaterialButton[] slotButtons;

    private int[] workingOrder;
    private int workingOp;
    private int workingOffset;

    private final Handler ticker = new Handler(Looper.getMainLooper());
    private final Runnable tickRunnable = new Runnable() {
        @Override
        public void run() {
            updateLivePreview();
            ticker.postDelayed(this, 1000L);
        }
    };

    public static void start(@NonNull Context context) {
        context.startActivity(new Intent(context, DynamicMasterLockActivity.class));
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_dynamic_master_lock);
        applyEdgeToEdgeInsets(findViewById(R.id.dyn_root));

        MaterialToolbar toolbar = findViewById(R.id.dyn_toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        tvRotationBadge = findViewById(R.id.dyn_tv_rotation_badge);
        tvLivePin = findViewById(R.id.dyn_tv_live_pin);
        tvFormulaReadout = findViewById(R.id.dyn_tv_formula_readout);
        tvOffset = findViewById(R.id.dyn_tv_offset);
        progressRotation = findViewById(R.id.dyn_progress_rotation);
        swEnable = findViewById(R.id.dyn_sw_enable);

        slotButtons = new MaterialButton[]{
                findViewById(R.id.dyn_slot_0),
                findViewById(R.id.dyn_slot_1),
                findViewById(R.id.dyn_slot_2),
                findViewById(R.id.dyn_slot_3)
        };

        workingOrder = DynamicMasterLock.parseOrder(PrefMgr.getDynamicLockOrder());
        workingOp = PrefMgr.getDynamicLockOp();
        workingOffset = PrefMgr.getDynamicLockOffset();

        swEnable.setChecked(PrefMgr.isDynamicLockEnabled());

        for (int i = 0; i < 4; i++) {
            final int slot = i;
            slotButtons[i].setOnClickListener(v -> {
                workingOrder[slot] = (workingOrder[slot] + 1) % 4;
                syncControls();
                updateLivePreview();
            });
        }

        Chip presetStd = findViewById(R.id.dyn_preset_standard);
        Chip presetInt = findViewById(R.id.dyn_preset_interleave);
        Chip presetRev = findViewById(R.id.dyn_preset_reverse);
        Chip presetCross = findViewById(R.id.dyn_preset_cross);

        presetStd.setOnClickListener(v -> applyPreset(new int[]{0, 1, 2, 3}));
        presetInt.setOnClickListener(v -> applyPreset(new int[]{2, 1, 0, 3}));
        presetRev.setOnClickListener(v -> applyPreset(new int[]{3, 2, 1, 0}));
        presetCross.setOnClickListener(v -> applyPreset(new int[]{1, 3, 0, 2}));

        Chip opNone = findViewById(R.id.dyn_op_none);
        Chip opAdd = findViewById(R.id.dyn_op_add);
        Chip opSub = findViewById(R.id.dyn_op_sub);
        Chip opMul = findViewById(R.id.dyn_op_mul);

        opNone.setOnClickListener(v -> { workingOp = DynamicMasterLock.OP_NONE; updateLivePreview(); });
        opAdd.setOnClickListener(v -> { workingOp = DynamicMasterLock.OP_ADD; updateLivePreview(); });
        opSub.setOnClickListener(v -> { workingOp = DynamicMasterLock.OP_SUB; updateLivePreview(); });
        opMul.setOnClickListener(v -> { workingOp = DynamicMasterLock.OP_MUL; updateLivePreview(); });

        findViewById(R.id.dyn_btn_offset_minus).setOnClickListener(v -> {
            workingOffset = Math.max(0, workingOffset - 1);
            syncControls();
            updateLivePreview();
        });
        findViewById(R.id.dyn_btn_offset_plus).setOnClickListener(v -> {
            workingOffset = Math.min(9999, workingOffset + 1);
            syncControls();
            updateLivePreview();
        });
        tvOffset.setOnClickListener(v -> showOffsetInputDialog());

        findViewById(R.id.dyn_btn_save).setOnClickListener(v -> {
            PrefMgr.setDynamicLockEnabled(swEnable.isChecked());
            PrefMgr.setDynamicLockOrder(DynamicMasterLock.serializeOrder(workingOrder));
            PrefMgr.setDynamicLockOp(workingOp);
            PrefMgr.setDynamicLockOffset(workingOffset);
            Toast.makeText(this, "Dynamic Master formula saved", Toast.LENGTH_SHORT).show();
            finish();
        });

        syncOpChips();
        syncControls();
        updateLivePreview();
    }

    private void applyPreset(int[] order) {
        workingOrder = order.clone();
        syncControls();
        updateLivePreview();
    }

    private void syncOpChips() {
        ((Chip) findViewById(R.id.dyn_op_none)).setChecked(workingOp == DynamicMasterLock.OP_NONE);
        ((Chip) findViewById(R.id.dyn_op_add)).setChecked(workingOp == DynamicMasterLock.OP_ADD);
        ((Chip) findViewById(R.id.dyn_op_sub)).setChecked(workingOp == DynamicMasterLock.OP_SUB);
        ((Chip) findViewById(R.id.dyn_op_mul)).setChecked(workingOp == DynamicMasterLock.OP_MUL);
    }

    private void syncControls() {
        for (int i = 0; i < 4; i++) {
            slotButtons[i].setText(DIGIT_SYMBOLS[workingOrder[i]]);
        }
        tvOffset.setText(String.valueOf(workingOffset));

        ((Chip) findViewById(R.id.dyn_preset_standard)).setChecked(Arrays.equals(workingOrder, new int[]{0, 1, 2, 3}));
        ((Chip) findViewById(R.id.dyn_preset_interleave)).setChecked(Arrays.equals(workingOrder, new int[]{2, 1, 0, 3}));
        ((Chip) findViewById(R.id.dyn_preset_reverse)).setChecked(Arrays.equals(workingOrder, new int[]{3, 2, 1, 0}));
        ((Chip) findViewById(R.id.dyn_preset_cross)).setChecked(Arrays.equals(workingOrder, new int[]{1, 3, 0, 2}));
    }

    private void updateLivePreview() {
        Calendar now = Calendar.getInstance();
        int sec = now.get(Calendar.SECOND);
        int rem = DynamicMasterLock.getSecondsRemainingInMinute(now);
        tvRotationBadge.setText(String.format(Locale.US, "Time %02d:%02d · Rotates in %ds",
                now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), rem));
        progressRotation.setProgress(60 - sec);
        tvLivePin.setText(DynamicMasterLock.computeCode(now, workingOrder, workingOp, workingOffset));
        tvFormulaReadout.setText(DynamicMasterLock.formatFormulaPreview(now, workingOrder, workingOp, workingOffset));
    }

    private void showOffsetInputDialog() {
        EditText input = new EditText(this);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setText(String.valueOf(workingOffset));
        new MaterialAlertDialogBuilder(this)
                .setTitle("Offset value")
                .setMessage("Enter an integer offset (0 – 9999):")
                .setView(input)
                .setPositiveButton(R.string.confirm, (d, w) -> {
                    try {
                        int val = Integer.parseInt(input.getText().toString().trim());
                        workingOffset = Math.max(0, Math.min(9999, val));
                        syncControls();
                        updateLivePreview();
                    } catch (NumberFormatException ignored) {}
                })
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        ticker.post(tickRunnable);
    }

    @Override
    protected void onPause() {
        ticker.removeCallbacks(tickRunnable);
        super.onPause();
    }
}
