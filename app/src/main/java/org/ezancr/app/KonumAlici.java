package org.ezancr.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;

/**
 * Konuma göre kullanımda LocationManager'ın PendingIntent ile teslim ettiği seyrek konumlar ({@link KonumTakibi}).
 * Uygulama kapalıyken de çalışır; iş planlayıcı iş parçacığında yapılır (goAsync), onReceive hemen döner.
 */
public final class KonumAlici extends BroadcastReceiver {
    @Override
    @SuppressWarnings("deprecation")
    public void onReceive(Context c, Intent i) {
        if (!KonumTakibi.EYLEM.equals(i.getAction())) return;
        Location l = Build.VERSION.SDK_INT >= 33
                ? i.getParcelableExtra(LocationManager.KEY_LOCATION_CHANGED, Location.class)
                : (Location) i.getParcelableExtra(LocationManager.KEY_LOCATION_CHANGED);
        if (l == null) return; // sağlayıcı aç/kapa bildirimi vb.
        Zamanlayici.konum(c, l, goAsync());
    }
}
