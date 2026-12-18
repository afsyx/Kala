package org.ezancr.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.PathInterpolator;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.ezancr.app.core.Planlayici;
import org.ezancr.app.core.Renk;

/**
 * Tam ekran uyarı sayfası. Gösterim "Tam ekran" iken kilit ekranının üstünde
 * açılır, ekranı yakar. Tema renginden türeyen yumuşak ışıklı zemin; vakit adı, büyük saat, ince "x dk kaldı / Vakit
 * girdi" hapı, ilçe; altta başparmak erişiminde büyük "Kapat". Uygulamanın teması ("tema") ve ana rengiyle
 * ({@link Renk}) çizilir; WebView yok (anında açılsın).
 *
 * <p>İki kip: <b>alarm</b> ({@link AlarmServisi} çalarken; alarm susunca sayfa da kapanır) ve <b>bildirim</b> (Ses
 * türü Sessiz/Titreşim/Ses; sayfa en çok {@link #BILDIRIM_MS} açık kalır). Kapat, Geri ve ses tuşları sesi keser,
 * uyarı bildirimini kaldırır ve sayfayı kapatır.
 */
public final class AlarmEkrani extends Activity implements Runnable, View.OnClickListener, View.OnApplyWindowInsetsListener {
    static final String EK_ALARM = "alarm", EK_BILDIRIM = "bildirimId", EK_BITIS = "bitis";
    /** Bildirim kipinde sayfa en çok bu kadar açık kalır (ekranı boşuna açık tutmasın). */
    static final long BILDIRIM_MS = 60_000L;

    private TextView vakit, saat, durum, ilce;
    private final Handler ana = new Handler(Looper.getMainLooper());
    private boolean alarm;
    private float yogunluk;

    @Override
    public void run() {
        finish();
    }

    @Override
    public void onClick(View v) {
        kapat();
    }

    @Override
    @SuppressWarnings("deprecation")
    public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets ins) {
        int kenar = dp(24);
        v.setPadding(kenar + ins.getSystemWindowInsetLeft(), kenar + ins.getSystemWindowInsetTop(),
                kenar + ins.getSystemWindowInsetRight(), dp(20) + ins.getSystemWindowInsetBottom());
        return ins;
    }

    /** Bildirim kipi için tam ekran niyeti (Bildirimler.uyari). */
    static Intent niyet(Context c, Planlayici.Olay o, String ilceAdi, boolean alarm, int bildirimId) {
        return new Intent(c, AlarmEkrani.class)
                .putExtra(AlarmServisi.EK_VAKIT, o.vakit.ordinal())
                .putExtra(AlarmServisi.EK_AN, o.vakitAni.toInstant().toEpochMilli())
                .putExtra("bolge", o.vakitAni.getZone().getId())
                .putExtra(AlarmServisi.EK_DAKIKA, o.tur == Planlayici.Tur.ON_UYARI ? o.dakika : 0)
                .putExtra(AlarmServisi.EK_ILCE, ilceAdi)
                .putExtra(EK_ALARM, alarm)
                .putExtra(EK_BILDIRIM, bildirimId)
                .putExtra(EK_BITIS, System.currentTimeMillis() + BILDIRIM_MS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true);
            setTurnScreenOn(true);
        } else {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        if (gecersiz(getIntent())) { // uyarı bu arada sustu / süresi geçti (eski bildirime dokunuldu)
            finish();
            return;
        }
        kur();
        doldur(getIntent());
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::kapat);
        }
        if (b == null) giris();
    }

    /** Alarm kipinde alarm susmuşsa, bildirim kipinde süresi dolmuşsa sayfa açılmaz. */
    private boolean gecersiz(Intent i) {
        alarm = i.getBooleanExtra(EK_ALARM, false);
        if (alarm) {
            if (AlarmServisi.calan == null) return true;
            AlarmServisi.ekranKapat = this;
            ana.removeCallbacks(this);
            return false;
        }
        long kalan = i.getLongExtra(EK_BITIS, 0) - System.currentTimeMillis();
        if (kalan <= 0) return true;
        ana.removeCallbacks(this);
        ana.postDelayed(this, kalan);
        return false;
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        if (gecersiz(i)) {
            finish();
            return;
        }
        if (vakit != null) doldur(i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!alarm) return;
        if (AlarmServisi.calan == null) finish();
        else if (vakit != null) doldur(AlarmServisi.sonVeri() != null ? AlarmServisi.sonVeri() : getIntent());
    }

    @Override
    protected void onDestroy() {
        ana.removeCallbacks(this);
        if (AlarmServisi.ekranKapat == this) AlarmServisi.ekranKapat = null;
        super.onDestroy();
    }

    private void kapat() {
        if (alarm) {
            AlarmServisi.kapat(this, BuildConfig.DEBUG ? "tam ekran" : "");
        } else {
            Sesler.kisaDurdur(BuildConfig.DEBUG ? "tam ekran" : "");
            int id = getIntent().getIntExtra(EK_BILDIRIM, 0);
            if (id != 0) Bildirimler.nm(this).cancel(id);
        }
        finish();
    }

    @Override
    public boolean onKeyDown(int kod, KeyEvent e) {
        if (kod == KeyEvent.KEYCODE_VOLUME_UP || kod == KeyEvent.KEYCODE_VOLUME_DOWN
                || kod == KeyEvent.KEYCODE_VOLUME_MUTE) {
            kapat();
            return true;
        }
        return super.onKeyDown(kod, e);
    }

    @Override
    @SuppressWarnings("deprecation")
    @android.annotation.SuppressLint("GestureBackNavigation") // API 33+: OnBackInvokedCallback (onCreate)
    public void onBackPressed() {
        kapat();
    }

    // ---------------------------------------------------------------- Görünüm

    private View icerik, kapatDugme;

    private int dp(float v) {
        return Math.round(v * yogunluk);
    }

    private LinearLayout sutunKur() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        return l;
    }

    private TextView yazi(float sp, String aile, int stil, int renk, float aralik) {
        TextView t = new TextView(this);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(renk);
        t.setGravity(Gravity.CENTER);
        t.setTypeface(Typeface.create(aile, stil));
        t.setFontFeatureSettings("tnum");
        t.setIncludeFontPadding(false);
        if (aralik != 0f) t.setLetterSpacing(aralik);
        return t;
    }

    private static int saydam(int renk, int alfa) {
        return (renk & 0x00FFFFFF) | (alfa << 24);
    }

    /** Yumuşak ışık lekesi: merkezde {@code renk}, kenara doğru saydamlaşır. */
    private static GradientDrawable leke(int renk, int alfa, float x, float y, float yaricap) {
        GradientDrawable g = new GradientDrawable();
        g.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        g.setColors(new int[] {saydam(renk, alfa), saydam(renk, alfa / 3), saydam(renk, 0)});
        g.setGradientCenter(x, y);
        g.setGradientRadius(yaricap);
        return g;
    }

    /** Tema: Ayarlar'daki "tema" (sistem/açık/koyu) ve "renk" (hazır ya da #RRGGBB) — uygulamanın paleti. */
    private void kur() {
        SharedPreferences p = Ayar.p(this);
        String tema = p.getString("tema", "sistem");
        boolean koyu = "koyu".equals(tema) || (!"acik".equals(tema)
                && (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES);
        int[] r = Renk.palet(p.getString("renk", "yesil"));
        int vurgu = 0xFF000000 | (koyu ? r[1] : r[0]);
        int isik = 0xFF000000 | r[1]; // ışık lekesi: açık temada da rengin parlak tonu (koyu ton zemini bulandırır)
        int zemin = 0xFF000000 | (koyu ? r[4] : r[2]);
        int vurguMetni = 0xFF000000 | (koyu ? r[7] : r[6]);
        int ustYazi = 0xFF000000 | (koyu ? r[9] : r[8]);
        int metin = 0xFF000000 | (koyu ? Renk.KOYU_METIN : Renk.ACIK_METIN);
        int soluk = 0xFF000000 | (koyu ? Renk.KOYU_SOLUK : Renk.ACIK_SOLUK);

        Window w = getWindow();
        w.setStatusBarColor(0);
        w.setNavigationBarColor(0);
        int bayrak = 0;
        if (!koyu) bayrak |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;

        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        yogunluk = dm.density;
        float gen = dm.widthPixels, boy = dm.heightPixels;
        GradientDrawable taban = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {
                0xFF000000 | Renk.karistir(isik, zemin, koyu ? 0.16 : 0.40), zemin, zemin});
        LayerDrawable zeminCizim = new LayerDrawable(new android.graphics.drawable.Drawable[] {
                taban,
                leke(isik, koyu ? 0x66 : 0x99, 0.5f, 0.30f, Math.max(gen, boy) * 0.55f),
                leke(isik, koyu ? 0x2E : 0x55, 0.05f, 0.98f, gen * 0.9f)});

        FrameLayout kok = new FrameLayout(this);
        kok.setBackground(zeminCizim);

        LinearLayout sutun = sutunKur();
        int kenar = dp(24);
        sutun.setPadding(kenar, kenar, kenar, kenar);
        sutun.setOnApplyWindowInsetsListener(this);
        kok.addView(sutun, new FrameLayout.LayoutParams(-1, -1));

        sutun.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 4f));

        // İçerik: vakit adı → büyük saat → durum hapı → ilçe.
        LinearLayout orta = sutunKur();
        vakit = yazi(30, "sans-serif-medium", Typeface.NORMAL, vurguMetni, -0.02f);
        saat = yazi(92, "sans-serif", Typeface.BOLD, metin, -0.05f);
        durum = yazi(15, "sans-serif-medium", Typeface.NORMAL, vurguMetni, 0.02f);
        GradientDrawable hap = new GradientDrawable();
        hap.setColor(saydam(vurgu, koyu ? 0x24 : 0x1C));
        hap.setStroke(dp(1), saydam(vurgu, koyu ? 0x80 : 0x66));
        hap.setCornerRadius(dp(99));
        durum.setBackground(hap);
        durum.setPadding(dp(16), dp(7), dp(16), dp(7));
        ilce = yazi(14, "sans-serif", Typeface.NORMAL, soluk, 0f);

        ekle(orta, vakit, 0);
        ekle(orta, saat, 6);
        ekle(orta, durum, 18);
        ekle(orta, ilce, 14);
        sutun.addView(orta, new LinearLayout.LayoutParams(-1, -2));
        icerik = orta;

        sutun.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 6f));

        // Kapat: alt kısımda, başparmak erişiminde; geniş hap.
        Button k = new Button(this);
        k.setText(Dil.t(this, 28));
        k.setAllCaps(false);
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        k.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        k.setTextColor(ustYazi);
        k.setStateListAnimator(null);
        GradientDrawable kd = new GradientDrawable();
        kd.setColor(vurgu);
        kd.setCornerRadius(dp(32));
        k.setBackground(new RippleDrawable(ColorStateList.valueOf(saydam(ustYazi, 0x33)), kd, null));
        k.setElevation(dp(6));
        if (Build.VERSION.SDK_INT >= 28) {
            k.setOutlineSpotShadowColor(vurgu);
            k.setOutlineAmbientShadowColor(vurgu);
        }
        k.setOnClickListener(this);
        LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(-1, dp(64));
        kl.leftMargin = kl.rightMargin = dp(8);
        sutun.addView(k, kl);
        kapatDugme = k;

        setContentView(kok);
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            w.getDecorView().setSystemUiVisibility(bayrak);
        } else {
            kok.setSystemUiVisibility(bayrak | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        }
        k.requestFocus();
    }

    /** Yumuşak giriş: içerik %96'dan büyüyüp aşağıdan belirir, Kapat kısa gecikmeyle gelir (animasyon kapalıysa yok). */
    private void giris() {
        if (icerik == null || !android.animation.ValueAnimator.areAnimatorsEnabled()) return;
        PathInterpolator egri = new PathInterpolator(0.22f, 1f, 0.36f, 1f);
        icerik.setAlpha(0f);
        icerik.setTranslationY(dp(18));
        icerik.setScaleX(0.96f);
        icerik.setScaleY(0.96f);
        icerik.animate().alpha(1f).translationY(0).scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(egri).start();
        kapatDugme.setAlpha(0f);
        kapatDugme.setTranslationY(dp(14));
        kapatDugme.animate().alpha(1f).translationY(0).setStartDelay(90).setDuration(280).setInterpolator(egri).start();
    }

    private void doldur(Intent i) {
        vakit.setText(AlarmServisi.vakitAdi(i));
        saat.setText(AlarmServisi.saat(i));
        durum.setText(AlarmServisi.durum(this, i));
        String il = i.getStringExtra(AlarmServisi.EK_ILCE);
        ilce.setText(il == null ? "" : il);
        ilce.setVisibility(il == null ? View.GONE : View.VISIBLE);
    }

    private void ekle(LinearLayout kap, View v, int ustDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.topMargin = dp(ustDp);
        kap.addView(v, lp);
    }

    /** Ekran kilitli mi (tam ekran sayfa mı, bildirim mi gösterilecek — sistem karar verir; yalnız günlük için). */
    static boolean kilitli(android.content.Context c) {
        KeyguardManager k = c.getSystemService(KeyguardManager.class);
        return k != null && k.isKeyguardLocked();
    }
}
