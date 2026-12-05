package deltazero.amarok.utils;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Calendar;
import java.util.Locale;

import deltazero.amarok.PrefMgr;

/**
 * Time-derived rotating 4-digit Dynamic Master Lock engine.
 * Combines digits of current local HH:mm according to a user-selected permutation
 * and applies an arithmetic transform modulo 10000.
 */
public final class DynamicMasterLock {

    public static final int OP_NONE = 0;
    public static final int OP_ADD = 1;
    public static final int OP_SUB = 2;
    public static final int OP_MUL = 3;

    public static final int[] DEFAULT_ORDER = new int[]{2, 1, 0, 3}; // M1 H2 H1 M2
    private static final String[] DIGIT_LABELS = {"H₁", "H₂", "M₁", "M₂"};

    private DynamicMasterLock() {}

    @NonNull
    public static int[] parseOrder(@Nullable String csv) {
        if (csv != null && !csv.trim().isEmpty()) {
            String[] parts = csv.trim().split(",");
            if (parts.length == 4) {
                try {
                    int[] out = new int[4];
                    for (int i = 0; i < 4; i++) {
                        int val = Integer.parseInt(parts[i].trim());
                        if (val < 0 || val > 3) return DEFAULT_ORDER.clone();
                        out[i] = val;
                    }
                    return out;
                } catch (NumberFormatException ignored) {}
            }
        }
        return DEFAULT_ORDER.clone();
    }

    @NonNull
    public static String serializeOrder(@NonNull int[] order) {
        if (order.length != 4) return "2,1,0,3";
        return order[0] + "," + order[1] + "," + order[2] + "," + order[3];
    }

    @NonNull
    public static String getOrderSymbolicLabel(@NonNull int[] order) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 4 && i < order.length; i++) {
            int idx = order[i];
            sb.append((idx >= 0 && idx < DIGIT_LABELS.length) ? DIGIT_LABELS[idx] : "H₁");
        }
        return sb.toString();
    }

    @NonNull
    public static String computeBaseDigits(@NonNull Calendar cal, @NonNull int[] order) {
        int hour = cal.get(Calendar.HOUR_OF_DAY);
        int minute = cal.get(Calendar.MINUTE);
        int[] digits = new int[]{
                hour / 10,
                hour % 10,
                minute / 10,
                minute % 10
        };
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) {
            int idx = (order.length == 4 && order[i] >= 0 && order[i] <= 3) ? order[i] : i;
            sb.append(digits[idx]);
        }
        return sb.toString();
    }

    @NonNull
    public static String computeCode(@NonNull Calendar cal, @NonNull int[] order, int op, int offset) {
        String baseStr = computeBaseDigits(cal, order);
        int baseVal = Integer.parseInt(baseStr);
        int result = switch (op) {
            case OP_ADD -> baseVal + offset;
            case OP_SUB -> baseVal - offset;
            case OP_MUL -> baseVal * Math.max(1, offset);
            default -> baseVal;
        };
        int wrapped = ((result % 10000) + 10000) % 10000;
        return String.format(Locale.US, "%04d", wrapped);
    }

    @NonNull
    public static String computeCurrentCode() {
        Calendar now = Calendar.getInstance();
        int[] order = parseOrder(PrefMgr.getDynamicLockOrder());
        int op = PrefMgr.getDynamicLockOp();
        int offset = PrefMgr.getDynamicLockOffset();
        return computeCode(now, order, op, offset);
    }

    @NonNull
    public static String formatFormulaPreview(@NonNull Calendar cal, @NonNull int[] order, int op, int offset) {
        String sym = getOrderSymbolicLabel(order);
        String baseDigits = computeBaseDigits(cal, order);
        return switch (op) {
            case OP_ADD -> String.format(Locale.US, "%s (%s) + %d", sym, baseDigits, offset);
            case OP_SUB -> String.format(Locale.US, "%s (%s) − %d", sym, baseDigits, offset);
            case OP_MUL -> String.format(Locale.US, "%s (%s) × %d", sym, baseDigits, Math.max(1, offset));
            default -> String.format(Locale.US, "%s (%s)", sym, baseDigits);
        };
    }

    public static boolean isValidCode(@Nullable String entered) {
        if (!PrefMgr.isDynamicLockEnabled() || entered == null || entered.length() != 4) {
            return false;
        }
        Calendar now = Calendar.getInstance();
        int[] order = parseOrder(PrefMgr.getDynamicLockOrder());
        int op = PrefMgr.getDynamicLockOp();
        int offset = PrefMgr.getDynamicLockOffset();
        if (entered.equals(computeCode(now, order, op, offset))) {
            return true;
        }
        // Grace window of 5 seconds after minute rollover to avoid mid-typing lockouts
        if (now.get(Calendar.SECOND) < 5) {
            Calendar prev = (Calendar) now.clone();
            prev.add(Calendar.MINUTE, -1);
            return entered.equals(computeCode(prev, order, op, offset));
        }
        return false;
    }

    public static int getSecondsRemainingInMinute(@NonNull Calendar cal) {
        return Math.max(1, 60 - cal.get(Calendar.SECOND));
    }

    @NonNull
    public static String getOpLabel(int op, int offset) {
        return switch (op) {
            case OP_ADD -> "+ " + offset;
            case OP_SUB -> "− " + offset;
            case OP_MUL -> "× " + Math.max(1, offset);
            default -> "None (Identity)";
        };
    }
}
