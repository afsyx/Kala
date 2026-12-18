package org.ezancr.app;

import android.annotation.SuppressLint;
import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.location.Location;
import android.net.Uri;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.DisplayCutout;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.webkit.ConsoleMessage;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import org.ezancr.app.core.JsonYazici;

import java.util.Locale;

/**
 * Tek Activity: tam ekran, çevrimdışı bir WebView barındırır.
 *
 *  - İçerik {@link AssetServer} ile assets/ klasöründen, sahte yerel HTTPS kökeninden sunulur.
 *  - Ağ yüklemesi kapalı, dış gezinme engelli, yazı ölçeği sabit (%100).
 *  - Kenardan kenara çizim; sistem çubuğu + kamera kesiği boşlukları CSS değişkeni olarak JS'e aktarılır.
 *  - Geri: önce JS'e sorulur (window.app.onBack()); JS işlemezse uygulama arka plana alınır (moveTaskToBack).
 *  - Konum (tek seferlik, {@link KonumBulucu}) ve SAF ile JSON içe aktarım; sonuçlar JS'e olay olarak gider.
 */
public final class MainActivity extends Activity implements View.OnApplyWindowInsetsListener,
        android.content.SharedPreferences.OnSharedPreferenceChangeListener, KiblePusulasi.Cikis,
        KonumBulucu.Sonuc, android.webkit.ValueCallback<String>, Runnable, java.util.function.Consumer<Boolean> {

    private static final String TAG = "EzanShell";
    /** JS geri sorusuna bu süre içinde yanıt gelmezse uygulama kapanır (asılı sayfa koruması). */
    private static final long BACK_TIMEOUT_MS = 1500;
    private static final int REQ_KONUM = 1;
    private static final int REQ_BILDIRIM = 3;
    private static final int REQ_TAKIP_ON = 4;
    private static final int REQ_TAKIP_ARKA = 5;
    private static final int REQ_SES_DOSYA = 6;
    /** Uygulama öne geldiğinde konuma göre kullanımda bundan kısa aralıkla yeniden konum alınmaz. */
    private static final long TAKIP_ON_PLAN_ARALIK_MS = 2 * 60 * 1000L;

    private final Handler main = new Handler(Looper.getMainLooper());

    private WebView webView;
    private AssetServer assetServer;
    private OnBackInvokedCallback backCallback;

    private boolean pageReady;
    private boolean backPending;
    private boolean lightSystemBars;
    private KonumBulucu konumBulucu;
    /** Konuma göre kullanım için ayrı bulucu (tek seferlik "Konumdan bul" isteğini iptal etmesin). */
    private KonumBulucu takipBulucu;
    private volatile KiblePusulasi pusula;

    /** Son güvenli alan değerleri, CSS px. Köprü iş parçacığından okunur. */
    private volatile String insetsJson = "{\"top\":0,\"right\":0,\"bottom\":0,\"left\":0}";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Uygulama.baslat(this);
        konumBulucu = new KonumBulucu(this);
        takipBulucu = new KonumBulucu(this);
        Ayar.p(this).registerOnSharedPreferenceChangeListener(this);
        pusula = new KiblePusulasi(this, this);
        assetServer = new AssetServer(getAssets());
        lightSystemBars = !isSystemDark();
        setupWindow();
        createWebView();
        registerBack();
        webView.loadUrl(AssetServer.START_URL);
    }

    // ---------------------------------------------------------------- Pencere / kenardan kenara

    @SuppressWarnings("deprecation")
    private void setupWindow() {
        Window w = getWindow();
        w.getDecorView(); // DecorView'ı şimdi kur; aksi halde getInsetsController() setContentView öncesi null'a düşer
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
        }
        // API 35+'te etkisizdir (zorunlu kenardan kenara), altında çubukları saydam yapar.
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            w.setStatusBarContrastEnforced(false);
            w.setNavigationBarContrastEnforced(false);
        }
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.layoutInDisplayCutoutMode = Build.VERSION.SDK_INT >= 30
                    ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                    : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            w.setAttributes(lp);
        }
        applySystemBarTheme(lightSystemBars);
    }

    /**
     * Durum/gezinme çubuğu simge kontrastı.
     * @param lightBackground true: açık zemin → koyu simgeler; false: koyu zemin → açık simgeler
     */
    @SuppressWarnings("deprecation")
    void applySystemBarTheme(boolean lightBackground) {
        lightSystemBars = lightBackground;
        Window w = getWindow();
        // Pencere zemini de temaya ve ana renge uysun (WebView yeniden çizilirken ters renkli parlama olmasın):
        // uygulamanın o anki zemini (core Renk paleti; ortak.js temaUygula ile aynı değer).
        int[] palet = org.ezancr.app.core.Renk.palet(Ayar.p(this).getString("renk", "yesil"));
        w.getDecorView().setBackgroundColor(0xFF000000 | (lightBackground ? palet[2] : palet[4]));
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(lightBackground ? mask : 0, mask);
            }
        } else {
            int flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            if (lightBackground) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            w.getDecorView().setSystemUiVisibility(flags);
        }
    }

    boolean animasyonKapali() {
        ContentResolver cr = getContentResolver();
        return Settings.Global.getFloat(cr, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
                || Settings.Global.getFloat(cr, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f) == 0f;
    }

    boolean isSystemDark() {
        int night = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    // ---------------------------------------------------------------- WebView

    @SuppressLint({"SetJavaScriptEnabled", "JavascriptInterface"})
    @SuppressWarnings("deprecation")
    private void createWebView() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG);
        webView = new WebView(this);
        webView.setBackgroundColor(Color.TRANSPARENT); // pencere arka planı görünsün, beyaz parlama olmasın
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        if (Build.VERSION.SDK_INT >= 29) {
            webView.setForceDarkAllowed(false); // koyu tema CSS ile yönetilir
        }

        WebSettings s = webView.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);           // ayarlar için localStorage (sonraki adımlar)
        s.setBlockNetworkLoads(true);
        s.setTextZoom(100);                     // Sistem fontScale arayüzü bozmasın
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);
        s.setAllowUniversalAccessFromFileURLs(false);
        s.setGeolocationEnabled(false);         // konum yerel katmandan gelecek
        s.setSupportZoom(false);
        s.setBuiltInZoomControls(false);
        s.setDisplayZoomControls(false);
        s.setSupportMultipleWindows(false);
        s.setJavaScriptCanOpenWindowsAutomatically(false);
        s.setMediaPlaybackRequiresUserGesture(true);
        s.setSaveFormData(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setSafeBrowsingEnabled(false);        // Güvenli Tarama ağa çıkar; içerik zaten yerel

        webView.addJavascriptInterface(new AppBridge(this), "Android");

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public WebResourceResponse shouldInterceptRequest(WebView view, WebResourceRequest request) {
                return assetServer.handle(request);
            }

            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                boolean local = AssetServer.isLocal(request.getUrl());
                if (!local && BuildConfig.DEBUG) Log.w(TAG, "Dış gezinme engellendi: " + request.getUrl());
                return !local;
            }

            @Override
            public void onPageStarted(WebView view, String url, android.graphics.Bitmap favicon) {
                pageReady = false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                pageReady = true;
                pushInsets();
            }

            @Override
            public boolean onRenderProcessGone(WebView view, RenderProcessGoneDetail detail) {
                // Çizim süreci öldüyse uygulamayı çökertme; WebView'ı bırak ve Activity'yi yeniden kur.
                if (BuildConfig.DEBUG) Log.e(TAG, "WebView çizim süreci sonlandı (crash=" + detail.didCrash() + ")");
                if (webView != null) {
                    ((android.view.ViewGroup) webView.getParent()).removeView(webView);
                    webView.destroy();
                    webView = null;
                }
                recreate();
                return true;
            }
        });

        if (BuildConfig.DEBUG) webView.setWebChromeClient(new WebChromeClient() {
            @Override
            public boolean onConsoleMessage(ConsoleMessage m) {
                Log.d(TAG, "js: " + m.message() + " (" + m.sourceId() + ":" + m.lineNumber() + ")");
                return true;
            }
        });

        webView.setOnApplyWindowInsetsListener(this);

        setContentView(webView);
        webView.requestApplyInsets();
    }

    @Override
    public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
        updateInsets(insets);
        return insets;
    }

    @Override
    public void onSharedPreferenceChanged(android.content.SharedPreferences sp, String k) {
        if ("ilce".equals(k) || (k != null && k.startsWith("konum_"))) {
            emit("ayar", new JsonYazici().nesne().a("anahtar", k).nesneBitir().toString());
        }
    }

    // ---------------------------------------------------------------- Güvenli alan (insets)

    @SuppressWarnings("deprecation")
    private void updateInsets(WindowInsets in) {
        int t;
        int r;
        int b;
        int l;
        int k = 0; // klavye (IME) yüksekliği: kenardan kenara pencerede WebView yeniden boyutlanmaz (API 30+)
        if (Build.VERSION.SDK_INT >= 30) {
            Insets i = in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            t = i.top;
            r = i.right;
            b = i.bottom;
            l = i.left;
            k = Math.max(0, in.getInsets(WindowInsets.Type.ime()).bottom - b);
        } else {
            t = in.getSystemWindowInsetTop();
            r = in.getSystemWindowInsetRight();
            b = in.getSystemWindowInsetBottom();
            l = in.getSystemWindowInsetLeft();
            if (Build.VERSION.SDK_INT >= 28) {
                DisplayCutout c = in.getDisplayCutout();
                if (c != null) {
                    t = Math.max(t, c.getSafeInsetTop());
                    r = Math.max(r, c.getSafeInsetRight());
                    b = Math.max(b, c.getSafeInsetBottom());
                    l = Math.max(l, c.getSafeInsetLeft());
                }
            }
        }
        // Fiziksel px → CSS px: WebView'de devicePixelRatio = ekran yoğunluğu (density).
        float d = getResources().getDisplayMetrics().density;
        String json = String.format(Locale.ROOT,
                "{\"top\":%.2f,\"right\":%.2f,\"bottom\":%.2f,\"left\":%.2f,\"klavye\":%.2f}",
                t / d, r / d, b / d, l / d, k / d);
        if (!json.equals(insetsJson)) {
            insetsJson = json;
            pushInsets();
        }
    }

    String insetsJson() {
        return insetsJson;
    }

    private void pushInsets() {
        appCall("_nativeInsets", insetsJson);
    }

    private void appCall(String fn, String arg) {
        if (webView != null && pageReady) {
            webView.evaluateJavascript("window.app&&window.app." + fn + "&&window.app." + fn + "(" + arg + ")", null);
        }
    }

    // ---------------------------------------------------------------- Geri hareketi

    private void registerBack() {
        if (Build.VERSION.SDK_INT >= 33) {
            backCallback = this::handleBack;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback);
        }
    }

    /** API 33 altı (API 33+'te OnBackInvokedCallback devrededir ve bu çağrılmaz). */
    @Override
    @SuppressWarnings("deprecation")
    @SuppressLint({"GestureBackNavigation", "MissingSuperCall"})
    public void onBackPressed() {
        handleBack();
    }

    @Override
    public void veri(String json) {
        emit("kible", json);
    }

    private void handleBack() {
        if (backPending) {
            return; // önceki soru yanıtlanmadı; ikinci basışı yut
        }
        if (webView == null || !pageReady) {
            arkaPlanaAl();
            return;
        }
        backPending = true;
        webView.evaluateJavascript(
                "(function(){try{return !!(window.app&&window.app.onBack&&window.app.onBack());}"
                        + "catch(e){return false;}})()", this);
        main.postDelayed(this, BACK_TIMEOUT_MS);
    }

    @Override
    public void onReceiveValue(String value) {
        if (!backPending) return;
        backPending = false;
        main.removeCallbacks(this);
        if (!"true".equals(value)) arkaPlanaAl();
    }

    @Override
    public void run() {
        if (!backPending) return;
        backPending = false;
        if (BuildConfig.DEBUG) Log.w(TAG, "JS geri sorusu zaman aşımına uğradı; arka plana alınıyor");
        arkaPlanaAl();
    }

    /**
     * Kök ekranda Geri: uygulama kapatılmaz, arka plana alınır (Android 12+ varsayılanına benzer; sıcak yeniden
     * açılış, geri sayım durumu korunur). Kullanıcı kararı bekleniyor: finish() da seçilebilir.
     */
    private void arkaPlanaAl() {
        if (!moveTaskToBack(true)) {
            finish();
        }
    }

    // ---------------------------------------------------------------- Olaylar (yerel → JS)

    /** JS'e olay gönderir: window.app._nativeEvent(tür, veri). json geçerli bir JSON değeri olmalı. */
    void emit(String type, String json) {
        runOnUiThread(() -> appCall("_nativeEvent", "'" + type + "'," + json));
    }

    // ---------------------------------------------------------------- Özel ses dosyası seçici (SAF)

    /** Özel ses dosyası seçici (SAF; yeni izin gerektirmez). Sonuç: olay "sesEkleme". */
    void sesDosyasiSec() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("audio/*");
        try {
            startActivityForResult(i, REQ_SES_DOSYA);
        } catch (ActivityNotFoundException e) {
            emit("sesEkleme", "{\"ok\":false,\"hata\":\"Bu cihazda dosya seçici bulunamadı.\"}");
        }
    }

    private void arkaIs(Uri sesUri, Location loc, boolean eski) {
        new Thread(() -> {
            if (sesUri != null) {
                emit("sesEkleme", Sesler.ozelEkle(this, sesUri));
            } else {
                String yakin = Uygulama.servis().enYakinJson(loc.getLatitude(), loc.getLongitude());
                // Konum yalnız bu yanıtta, bellekte kullanılır; saklanmaz.
                emit("konum", "{\"durum\":\"tamam\",\"eski\":" + eski + ",\"enYakin\":" + yakin + "}");
            }
        }, "kala-arka").start();
    }

    @Override
    @SuppressWarnings("deprecation")
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_SES_DOSYA) return;
        final Uri uri = resultCode == RESULT_OK && data != null ? data.getData() : null;
        if (uri == null) {
            emit("sesEkleme", "{\"iptal\":true}");
            return;
        }
        arkaIs(uri, null, false);
    }

    // ---------------------------------------------------------------- Konum

    boolean konumIzniVar() {
        return checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                || checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    void konumBul() {
        if (konumIzniVar()) {
            konumuAl();
        } else {
            requestPermissions(new String[] {
                    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_KONUM);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_BILDIRIM) {
            boolean verildi = Bildirimler.izinVar(this);
            emit("bildirimIzni", "{\"durum\":\"" + (verildi ? "verildi" : "reddedildi") + "\"}");
            if (verildi) Zamanlayici.tazele(this, "bildirim-izni");
            return;
        }
        if (requestCode == REQ_TAKIP_ON || requestCode == REQ_TAKIP_ARKA) {
            emit("konumIzni", "{\"tur\":\"" + (requestCode == REQ_TAKIP_ON ? "on" : "arka") + "\",\"durum\":"
                    + KonumTakibi.durumJson(this) + "}");
            return;
        }
        if (requestCode != REQ_KONUM) return;
        if (konumIzniVar()) {
            konumuAl();
        } else {
            emit("konum", "{\"durum\":\"reddedildi\"}");
        }
    }

    private void konumuAl() {
        emit("konum", "{\"durum\":\"araniyor\"}");
        konumBulucu.bul(0, this);
    }

    @Override
    public void tamam(int istek, Location l, String durum, boolean eski) {
        if (istek == 0) {
            if (l == null) {
                emit("konum", new JsonYazici().nesne().a("durum", durum).nesneBitir().toString());
                return;
            }
            arkaIs(null, l, eski);
            return;
        }
        if (l == null || eski) {
            takipSonucu(l == null ? durum : "zaman-asimi");
            return;
        }
        Zamanlayici.konumOnPlan(this, l, istek == 2, this);
    }

    @Override
    public void accept(Boolean degisti) {
        takipSonucu(degisti ? "degisti" : "ayni");
    }

    // ---------------------------------------------------------------- Konuma göre kullanım

    /**
     * "on": ön plan konum izni; "arka": arka plan konum izni (Android 10: sistem penceresinde "Her zaman izin ver";
     * Android 11+: sistem uygulamanın konum izni ekranını açar). Sonuç: olay "konumIzni" → {tur, durum}.
     */
    void konumIzniIste(String tur) {
        if ("arka".equals(tur)) {
            if (Build.VERSION.SDK_INT >= 29 && KonumTakibi.onPlanIzni(this) && !KonumTakibi.arkaPlanIzni(this)) {
                requestPermissions(new String[] {Manifest.permission.ACCESS_BACKGROUND_LOCATION}, REQ_TAKIP_ARKA);
            } else {
                onRequestPermissionsResult(REQ_TAKIP_ARKA, new String[0], new int[0]);
            }
        } else if (!KonumTakibi.onPlanIzni(this)) {
            // Android 10: arka plan aynı pencerede ("Her zaman izin ver" seçeneği). 11+'da birlikte istenemez; arka
            // plan ön plan izninin ardından ayrıca istenir (sistem konum ekranı).
            requestPermissions(Build.VERSION.SDK_INT == 29 ? new String[] {
                    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
                    Manifest.permission.ACCESS_BACKGROUND_LOCATION} : new String[] {
                    Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_TAKIP_ON);
        } else {
            onRequestPermissionsResult(REQ_TAKIP_ON, new String[0], new int[0]);
        }
    }

    /**
     * Konuma göre kullanım açıkken tek seferlik güncel konum alır ve uygular (zorla: özellik yeni açıldı, histerezis
     * yok). Sonuç: olay "konumTakip" → {sonuc: "degisti"|"ayni"|"kapali"|"zaman-asimi"|"izin-yok", durum}.
     */
    void takipGuncelle(boolean zorla) {
        if (!KonumTakibi.acik(Ayar.p(this))) {
            takipSonucu("kapali");
            return;
        }
        if (!KonumTakibi.onPlanIzni(this)) {
            takipSonucu("izin-yok");
            return;
        }
        takipBulucu.bul(zorla ? 2 : 1, this);
    }

    private void takipSonucu(String sonuc) {
        emit("konumTakip", "{\"sonuc\":\"" + sonuc + "\",\"durum\":" + KonumTakibi.durumJson(this) + "}");
    }

    // ---------------------------------------------------------------- Uyarı izinleri

    /** Yalnız kullanıcı bir uyarıyı ya da kalıcı bildirimi açtığında çağrılır (ilk açılışta asla). */
    void bildirimIzniIste() {
        if (Bildirimler.izinVar(this)) {
            emit("bildirimIzni", "{\"durum\":\"verildi\"}");
        } else if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, REQ_BILDIRIM);
        } else {
            // İzin var ama kullanıcı uygulamanın bildirimlerini sistem ayarlarından kapatmış.
            emit("bildirimIzni", "{\"durum\":\"reddedildi\"}");
        }
    }

    boolean pilKisitli() {
        android.os.PowerManager pm = getSystemService(android.os.PowerManager.class);
        return pm != null && !pm.isIgnoringBatteryOptimizations(getPackageName());
    }

    void ayarEkraniAc(String tur) {
        Uri pkg = Uri.parse("package:" + getPackageName());
        Intent i;
        if ("bildirim".equals(tur)) {
            i = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        } else if ("kesin".equals(tur) && Build.VERSION.SDK_INT >= 31) {
            i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg);
        } else if ("tamEkran".equals(tur) && Build.VERSION.SDK_INT >= 34) {
            i = new Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg);
        } else if ("uygulama".equals(tur)) {
            i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg);
        } else if ("konum".equals(tur)) {
            i = new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS);
        } else if ("pil".equals(tur)) {
            i = new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS);
        } else {
            return;
        }
        try {
            startActivity(i);
        } catch (ActivityNotFoundException e) {
            try {
                startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg));
            } catch (ActivityNotFoundException e2) {
                if (BuildConfig.DEBUG) Log.w(TAG, "Ayar ekranı açılamadı: " + tur);
            }
        }
    }

    // ---------------------------------------------------------------- Kıble pusulası

    /** Sensör kaydını beklemeden seçilen konumun kıble açısını köprüye döndürür. */
    String kibleBaslat(double enlem, double boylam) {
        KiblePusulasi mevcut = pusula;
        if (mevcut == null) return "{\"sensor\":\"yok\"}";
        return mevcut.baslat(enlem, boylam);
    }

    void kibleDurdur() {
        if (pusula != null) pusula.durdur();
    }

    // ---------------------------------------------------------------- Yaşam döngüsü

    @Override
    protected void onResume() {
        super.onResume();
        if (pusula != null) {
            pusula.devam(); // Kıble sekmesi açıkken arka plandan dönüldü
        }
        if (webView != null) {
            webView.onResume();
            applySystemBarTheme(lightSystemBars);
            // Ekrana dönülünce JS anında yeniden hesaplasın.
            appCall("_nativeResume", "");
        }
        // Konuma göre kullanım: öne gelince güncel konum (arka plan izni yoksa tek güncelleme yolu budur).
        android.content.SharedPreferences ap = Ayar.p(this);
        if (KonumTakibi.acik(ap) && KonumTakibi.onPlanIzni(this)) {
            long son;
            try {
                son = Long.parseLong(ap.getString(KonumTakibi.SON, "0"));
            } catch (NumberFormatException e) {
                son = 0;
            }
            if (Math.abs(System.currentTimeMillis() - son) > TAKIP_ON_PLAN_ARALIK_MS) takipGuncelle(false);
        }
        // Uygulama her öne geldiğinde plan doğrulanır (ör. izin değişti, OEM alarmı sildi). İdempotent, ucuz.
        Zamanlayici.tazele(this, "acilis");
    }

    @Override
    protected void onPause() {
        Sesler.dinlemeyiDurdur(); // ses seçicideki ön dinleme uygulama arka plana geçince kesin durur
        if (pusula != null) {
            pusula.duraklat(); // arka planda sensör dinlenmez (pil)
        }
        if (webView != null) {
            webView.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        // Tema rengine göre launcher ikonunu uygulamadan çıkarken sessizce güncelle. Görevin üstünde başka
        // uygulamanın ekranı varsa (izin penceresi/konum izni ekranı, sistem ayarı, dosya seçici) çıkılmamıştır:
        // alias değişimi başlatıcının görevi kapatmasına ve o ekranın da kaybolmasına yol açar; sonraki çıkışa kalır.
        if (!ustteBaskaEkranVar()) IkonDegistirici.uygula(this);
    }

    @SuppressWarnings("deprecation") // RecentTaskInfo.id: API 29 öncesinde taskId yok
    private boolean ustteBaskaEkranVar() {
        try {
            android.app.ActivityManager am = getSystemService(android.app.ActivityManager.class);
            if (am == null) return false;
            for (android.app.ActivityManager.AppTask g : am.getAppTasks()) {
                android.app.ActivityManager.RecentTaskInfo bilgi = g.getTaskInfo();
                if (bilgi == null || bilgi.id != getTaskId()) continue;
                android.content.ComponentName ust = bilgi.topActivity;
                return ust != null && !getPackageName().equals(ust.getPackageName());
            }
        } catch (RuntimeException e) {
            return false;
        }
        return false;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (webView != null) {
            webView.requestApplyInsets();
            appCall("_nativeConfig", "{\"systemDark\":" + isSystemDark() + "}");
        }
        if ("sistem".equals(Ayar.p(this).getString("widget", "sistem")) && Widgetlar.sayi(this) > 0) {
            Zamanlayici.tazele(this, "sistem-tema");
        }
    }

    @Override
    protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        if (konumBulucu != null) {
            konumBulucu.kapat();
        }
        if (takipBulucu != null) {
            takipBulucu.kapat();
        }
        Ayar.p(this).unregisterOnSharedPreferenceChangeListener(this);
        if (pusula != null) {
            pusula.kapat();
            pusula = null;
        }
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(backCallback);
        }
        if (webView != null) {
            webView.removeJavascriptInterface("Android");
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
