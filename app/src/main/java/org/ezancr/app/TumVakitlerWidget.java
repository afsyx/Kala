package org.ezancr.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;

/** "Tüm Vakitler" widget'ı. Kurulumu {@link Widgetlar}, yenilemeyi {@link Zamanlayici} yapar. */
public class TumVakitlerWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        Zamanlayici.tazele(c, "widget", -1, goAsync());
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle yeni) {
        Zamanlayici.tazele(c, "widget-boyut", -1, goAsync());
    }

    @Override
    public void onDisabled(Context c) {
        // Son widget kaldırıldı: geçiş alarmları gerekmiyorsa planlayıcı iptal eder.
        Zamanlayici.tazele(c, "widget-kalkti", -1, goAsync());
    }
}
