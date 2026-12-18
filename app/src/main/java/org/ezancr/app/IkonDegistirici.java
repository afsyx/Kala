package org.ezancr.app;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.util.Log;

import org.ezancr.app.core.Renk;

/**
 * 6 hazır renk için tema uyumlu launcher ikonu ({@code activity-alias}).
 *
 * <p>Özel renkler ({@code #RRGGBB}) {@link Renk#enYakinHazir} ile en yakın hazır renge (nötrse {@code antrasit})
 * eşlenir. Renk seçilirken uygulamayı öldürmemek (ve HyperOS başlatıcı yeniden yüklemesini tetiklememek) için
 * {@link MainActivity#onStop()} içinde, yalnız hedef ikon gerçekten değiştiyse {@link PackageManager#DONT_KILL_APP}
 * ile uygulanır: önce yeni alias etkinleştirilir, sonra eskileri devre dışı bırakılır.
 */
final class IkonDegistirici {
    private static final String TAG = "KalaIkon";
    private static final String[][] ALIASLAR = {
        {"yesil", "org.ezancr.app.IconYesil"},
        {"mavi", "org.ezancr.app.IconMavi"},
        {"mor", "org.ezancr.app.IconMor"},
        {"bordo", "org.ezancr.app.IconBordo"},
        {"kehribar", "org.ezancr.app.IconKehribar"},
        {"antrasit", "org.ezancr.app.IconAntrasit"},
    };

    private IkonDegistirici() {}

    static void uygula(Context c) {
        try {
            String hedef = Renk.enYakinHazir(Ayar.p(c).getString("renk", "yesil"));
            PackageManager pm = c.getPackageManager();
            String pkg = c.getPackageName();
            boolean degisiklik = false;
            ComponentName hedefCn = null;
            for (String[] a : ALIASLAR) {
                ComponentName cn = new ComponentName(pkg, a[1]);
                int durum = pm.getComponentEnabledSetting(cn);
                boolean varsayilanEtkin = "yesil".equals(a[0]);
                boolean simdiEtkin = durum == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                        || (durum == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && varsayilanEtkin);
                boolean olmali = a[0].equals(hedef);
                if (olmali) hedefCn = cn;
                if (simdiEtkin != olmali) degisiklik = true;
            }
            if (!degisiklik || hedefCn == null) return;
            // Önce yeni alias'ı etkinleştir (hiçbir an sıfır launcher ikonu kalmasın).
            pm.setComponentEnabledSetting(hedefCn, PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                    PackageManager.DONT_KILL_APP);
            for (String[] a : ALIASLAR) {
                if (a[0].equals(hedef)) continue;
                ComponentName cn = new ComponentName(pkg, a[1]);
                pm.setComponentEnabledSetting(cn, PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP);
            }
            Log.i(TAG, "Launcher ikonu güncellendi: " + hedef);
        } catch (RuntimeException e) {
            Log.w(TAG, "Launcher ikonu güncellenemedi", e);
        }
    }
}
