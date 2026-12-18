package org.ezancr.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

/**
 * Sistem olaylarında tam yeniden planlama + widget/kalıcı bildirim tazeleme:
 * BOOT_COMPLETED, MY_PACKAGE_REPLACED, TIME_SET, TIMEZONE_CHANGED, LOCALE_CHANGED ve
 * SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (madde 5). onReceive hemen döner (goAsync).
 */
public final class SistemAlici extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String eylem = i.getAction();
        if (eylem == null) return;
        switch (eylem) {
            case Intent.ACTION_BOOT_COMPLETED:
            case Intent.ACTION_MY_PACKAGE_REPLACED:
            case Intent.ACTION_TIME_CHANGED:
            case Intent.ACTION_TIMEZONE_CHANGED:
            case Intent.ACTION_LOCALE_CHANGED:
            case "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED":
                Log.i(Zamanlayici.TAG, "Sistem olayı: " + eylem);
                Zamanlayici.tazele(c, eylem.substring(eylem.lastIndexOf('.') + 1), -1, goAsync());
                break;
            default:
                break;
        }
    }
}
