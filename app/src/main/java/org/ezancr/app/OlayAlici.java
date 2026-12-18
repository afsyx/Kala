package org.ezancr.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Planlayıcının tek alarmı (dışa kapalı). onReceive hemen döner: iş {@link Zamanlayici}'nın arka plan iş
 * parçacığında, {@code goAsync} ile yapılır.
 */
public final class OlayAlici extends BroadcastReceiver {
    /** Uyarı bildirimi kaydırılıp silindi: çalan kısa uyarı sesini kes. */
    static final String EYLEM_SES_KES = "org.ezancr.app.action.SES_KES";

    @Override
    public void onReceive(Context c, Intent i) {
        if (EYLEM_SES_KES.equals(i.getAction())) {
            Sesler.kisaDurdur("bildirim silindi");
            return;
        }
        if (!Zamanlayici.EYLEM_OLAY.equals(i.getAction())) return;
        long an = i.getLongExtra(Zamanlayici.EK_AN, -1);
        Zamanlayici.tazele(c, "alarm", an, goAsync());
    }
}
