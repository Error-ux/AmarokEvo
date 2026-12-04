package deltazero.amarok.utils;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import deltazero.amarok.PrefMgr;
import deltazero.amarok.StealthRule;
import deltazero.amarok.receivers.StealthSchedulerReceiver;

public class StealthScheduler {
    private static final String TAG = "StealthScheduler";

    /**
     * Generates distinct, collision-resistant request codes for a rule's start and end alarms.
     */
    public static int startRequestCode(String ruleId) {
        return (ruleId.hashCode() & 0x3FFFFFFF) * 2;
    }

    public static int endRequestCode(String ruleId) {
        return (ruleId.hashCode() & 0x3FFFFFFF) * 2 + 1;
    }

    public static void updateAlarms(Context context) {
        Context appCtx = context.getApplicationContext();
        AlarmManager alarmManager = (AlarmManager) appCtx.getSystemService(Context.ALARM_SERVICE);
        if (alarmManager == null) return;

        List<StealthRule> rules = PrefMgr.getStealthRules();
        Set<String> previouslyScheduledIds = PrefMgr.getScheduledRuleIds();
        Set<String> currentIds = new HashSet<>();
        for (StealthRule r : rules) {
            if (r.id != null) currentIds.add(r.id);
        }

        // Cancel orphaned alarms from rules that were deleted
        for (String oldId : previouslyScheduledIds) {
            if (!currentIds.contains(oldId)) {
                cancelAlarmsForRuleId(appCtx, alarmManager, oldId);
                Log.i(TAG, "Cancelled orphaned alarms for deleted rule: " + oldId);
            }
        }

        Log.i(TAG, "Updating alarms. Total rules: " + rules.size());
        Set<String> activeScheduledIds = new HashSet<>();

        for (StealthRule rule : rules) {
            if (rule.id == null) continue;
            PendingIntent startPI = buildPendingIntent(appCtx, rule.id, StealthSchedulerReceiver.ACTION_TRIGGER_HIDE, startRequestCode(rule.id));
            PendingIntent endPI = buildPendingIntent(appCtx, rule.id, StealthSchedulerReceiver.ACTION_TRIGGER_UNHIDE, endRequestCode(rule.id));

            alarmManager.cancel(startPI);
            alarmManager.cancel(endPI);

            if (rule.enabled) {
                long nextStartMillis = getNextTriggerTimeMillis(rule.startHour, rule.startMinute, rule.weekdays);
                scheduleAlarm(alarmManager, nextStartMillis, startPI);
                Log.i(TAG, "Scheduled START alarm for rule " + rule.name + " (" + rule.id + ") at " + formatMillis(nextStartMillis));

                long nextEndMillis = getNextTriggerTimeMillis(rule.endHour, rule.endMinute, rule.weekdays);
                scheduleAlarm(alarmManager, nextEndMillis, endPI);
                Log.i(TAG, "Scheduled END alarm for rule " + rule.name + " (" + rule.id + ") at " + formatMillis(nextEndMillis));
                activeScheduledIds.add(rule.id);
            } else {
                Log.i(TAG, "Rule " + rule.name + " is disabled, alarms cancelled.");
            }
        }

        PrefMgr.setScheduledRuleIds(activeScheduledIds);
    }

    private static void cancelAlarmsForRuleId(Context context, AlarmManager alarmManager, String ruleId) {
        PendingIntent startPI = buildPendingIntent(context, ruleId, StealthSchedulerReceiver.ACTION_TRIGGER_HIDE, startRequestCode(ruleId));
        PendingIntent endPI = buildPendingIntent(context, ruleId, StealthSchedulerReceiver.ACTION_TRIGGER_UNHIDE, endRequestCode(ruleId));
        alarmManager.cancel(startPI);
        alarmManager.cancel(endPI);
        startPI.cancel();
        endPI.cancel();
    }

    private static PendingIntent buildPendingIntent(Context context, String ruleId, String action, int requestCode) {
        Intent intent = new Intent(context, StealthSchedulerReceiver.class);
        intent.setAction(action);
        intent.putExtra(StealthSchedulerReceiver.EXTRA_RULE_ID, ruleId);
        return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE
        );
    }

    private static void scheduleAlarm(AlarmManager alarmManager, long triggerAtMillis, PendingIntent pendingIntent) {
        try {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
        } catch (SecurityException e) {
            // Fallback for Android 12+ if SCHEDULE_EXACT_ALARM is not granted
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent);
        }
    }

    public static long getNextTriggerTimeMillis(int hour, int minute, boolean[] weekdays) {
        return getNextTriggerTimeMillis(Calendar.getInstance(), hour, minute, weekdays);
    }

    public static long getNextTriggerTimeMillis(Calendar now, int hour, int minute, boolean[] weekdays) {
        Calendar target = (Calendar) now.clone();
        target.set(Calendar.HOUR_OF_DAY, hour);
        target.set(Calendar.MINUTE, minute);
        target.set(Calendar.SECOND, 0);
        target.set(Calendar.MILLISECOND, 0);

        boolean hasActiveDay = false;
        if (weekdays != null && weekdays.length == 7) {
            for (boolean day : weekdays) {
                if (day) {
                    hasActiveDay = true;
                    break;
                }
            }
        }

        boolean[] activeWeekdays = hasActiveDay
                ? weekdays
                : new boolean[]{true, true, true, true, true, true, true};

        for (int i = 0; i < 8; i++) {
            int dayOfWeek = target.get(Calendar.DAY_OF_WEEK); // 1 = Sun .. 7 = Sat
            int arrayIndex = dayOfWeek - 1;
            if (activeWeekdays[arrayIndex] && target.after(now)) {
                return target.getTimeInMillis();
            }
            target.add(Calendar.DAY_OF_YEAR, 1);
        }

        return target.getTimeInMillis();
    }

    private static String formatMillis(long millis) {
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(millis);
        return String.format(Locale.US, "%04d-%02d-%02d %02d:%02d:%02d",
                cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH) + 1,
                cal.get(Calendar.DAY_OF_MONTH),
                cal.get(Calendar.HOUR_OF_DAY),
                cal.get(Calendar.MINUTE),
                cal.get(Calendar.SECOND)
        );
    }
}
