package org.ezancr.app;

import android.app.Activity;
import android.appwidget.AppWidgetHost;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.util.SizeF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * YALNIZ DEBUG. İki widget'tan birini {@link AppWidgetHost} ile 1×1, 2×1, 4×1, 2×2, 4×2, 4×4 boyutlarında barındırır
 * (hücre = 73 dp, boyut = 73·n − 16 dp: dar başlatıcı ızgarası). Bağlama izni adb ile verilir:
 * {@code adb shell appwidget grantbind --package <paket> --user 0}.
 *
 * <pre>
 *   am start -n &lt;paket&gt;/org.ezancr.app.WidgetTestActivity --es tur tum|kalan --es tema acik|koyu|seffaf
 *            --es zemin acik|koyu [--es renk mavi] [--es sayac sistem|uygulama|kapali] [--ei hucre 73]
 *   am start -n … --ez temizle true      (test widget'larını sil ve kapan)
 * </pre>
 */
public final class WidgetTestActivity extends Activity {
    private static final int HOST_ID = 4711;
    private static final int[][] BOYUTLAR = {{1, 1}, {2, 1}, {4, 1}, {2, 2}, {4, 2}, {4, 4}};

    private AppWidgetHost host;
    private final List<Integer> idler = new ArrayList<>();

    @Override
    @android.annotation.SuppressLint("ApplySharedPref") // tazele'den önce diske yazılmış olmalı
    @SuppressWarnings("deprecation")
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        host = new AppWidgetHost(this, HOST_ID);
        host.deleteHost(); // önceki çalıştırmaların widget'ları
        if (getIntent().getBooleanExtra("temizle", false)) {
            Zamanlayici.tazele(this, "test-temizle");
            finish();
            return;
        }
        // tema verilmezse uygulamanın Ayarlar'da seçtiği görünüm kullanılır (ayarın widget'a yansıdığını görmek için).
        String tur = ext("tur", "tum"), zemin = ext("zemin", "acik");
        String tema = getIntent().getStringExtra("tema");
        android.content.SharedPreferences.Editor e = Ayar.p(this).edit();
        if (tema != null) e.putString("widget", tema);
        else tema = Ayar.p(this).getString("widget", "acik") + " (uygulama ayarı)";
        String renk = getIntent().getStringExtra("renk");
        if (renk != null) e.putString("renk", renk);
        String sayac = getIntent().getStringExtra("sayac");
        if (sayac != null) e.putString(Ayar.SAYAC, sayac);
        e.commit();
        int hucre = getIntent().getIntExtra("hucre", 73);

        boolean koyuZemin = "koyu".equals(zemin);
        LinearLayout liste = new LinearLayout(this);
        liste.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(12);
        liste.setPadding(pad, dp(36), pad, dp(48));
        TextView baslik = etiket((tur.equals("tum") ? "Tüm Vakitler" : "Sonraki Vakte Kalan") + " · " + tema
                + " · sayaç " + Ayar.sayac(Ayar.p(this)) + " · zemin " + zemin + " · hücre " + hucre + " dp", koyuZemin);
        liste.addView(baslik);

        ComponentName saglayici = new ComponentName(this, tur.equals("tum") ? TumVakitlerWidget.class : KalanWidget.class);
        AppWidgetManager m = AppWidgetManager.getInstance(this);
        AppWidgetProviderInfo info = null;
        for (AppWidgetProviderInfo i : m.getInstalledProviders()) if (i.provider.equals(saglayici)) info = i;

        LinearLayout satir = null;
        for (int[] bo : BOYUTLAR) {
            int en = hucre * bo[0] - 16, boy = hucre * bo[1] - 16;
            int id = host.allocateAppWidgetId();
            if (info == null || !m.bindAppWidgetIdIfAllowed(id, saglayici)) {
                host.deleteAppWidgetId(id);
                liste.addView(etiket("BAĞLANAMADI: adb shell appwidget grantbind --package " + getPackageName(),
                        koyuZemin));
                break;
            }
            idler.add(id);
            AppWidgetHostView hv = host.createView(this, id, info);
            Bundle o = new Bundle();
            o.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, en);
            o.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, en);
            o.putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, boy);
            o.putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, boy);
            if (Build.VERSION.SDK_INT >= 31) {
                hv.updateAppWidgetSize(o, Collections.singletonList(new SizeF(en, boy)));
            } else {
                m.updateAppWidgetOptions(id, o);
            }
            LinearLayout kutu = new LinearLayout(this);
            kutu.setOrientation(LinearLayout.VERTICAL);
            kutu.addView(etiket(bo[0] + "×" + bo[1] + " (" + en + "×" + boy + " dp)", koyuZemin));
            FrameLayout cerceve = new FrameLayout(this);
            cerceve.addView(hv, new FrameLayout.LayoutParams(dp(en), dp(boy)));
            kutu.addView(cerceve, new LinearLayout.LayoutParams(dp(en), dp(boy)));
            // 1×1 ve 2×1 yan yana; diğerleri alt alta.
            if (bo[1] == 1 && bo[0] <= 2) {
                if (satir == null) {
                    satir = new LinearLayout(this);
                    liste.addView(satir);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.setMargins(0, dp(6), dp(16), dp(6));
                satir.addView(kutu, lp);
            } else {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
                lp.setMargins(0, dp(6), 0, dp(6));
                liste.addView(kutu, lp);
            }
        }

        ScrollView sv = new ScrollView(this);
        sv.addView(liste);
        GradientDrawable duvar = new GradientDrawable(GradientDrawable.Orientation.TL_BR, koyuZemin
                ? new int[] {0xFF0B0F14, 0xFF1F2A36, 0xFF07090C}
                : new int[] {0xFFFFFFFF, 0xFFDDE8F2, 0xFFFFF6E0});
        sv.setBackground(duvar);
        setContentView(sv);
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        Zamanlayici.tazele(this, "test-widget");
    }

    private String ext(String k, String v) {
        String s = getIntent().getStringExtra(k);
        return s == null ? v : s;
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private TextView etiket(String s, boolean koyu) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(12);
        t.setTextColor(koyu ? 0xFFB0BEC5 : 0xFF455A64);
        t.setGravity(Gravity.START);
        t.setPadding(0, dp(2), 0, dp(2));
        t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return t;
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (host != null) host.startListening();
    }

    @Override
    protected void onStop() {
        if (host != null) host.stopListening();
        super.onStop();
    }
}
