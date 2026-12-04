package deltazero.amarok.receivers;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import deltazero.amarok.applock.AppLockManager;
import deltazero.amarok.utils.AutoHideUtil;
import deltazero.amarok.utils.SessionManager;

public class ScreenStatusReceiver extends BroadcastReceiver {
    private static final String TAG = "ScreenStatusReceiver";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        switch (intent.getAction()) {
            case Intent.ACTION_SCREEN_ON -> {
                Log.i(TAG, "Screen unlocked / turned on.");
                AutoHideUtil.cancelAutoHide(context);
                SessionManager sm = SessionManager.getInstance();
                if (sm != null) {
                    sm.onScreenOn(context);
                }
                AppLockManager.onScreenOn(context);
            }
            case Intent.ACTION_SCREEN_OFF -> {
                Log.i(TAG, "Screen locked / turned off.");
                SessionManager sm = SessionManager.getInstance();
                if (sm != null) {
                    sm.onScreenOff(context);
                }
                AppLockManager.onScreenOff(context);
                AutoHideUtil.setAutoHide(context);
            }
        }
    }
}
