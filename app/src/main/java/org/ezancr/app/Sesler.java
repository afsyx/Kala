package org.ezancr.app;

import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.Ringtone;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.OpenableColumns;
import android.util.Log;

import org.ezancr.app.core.JsonYazici;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Uyarı sesleri: sistemdeki bildirim, alarm ve zil seslerinin listesi ({@link RingtoneManager}), ad
 * çözümü, çalınabilir URI seçimi (seçilen → varsayılan bildirim → alarm → zil) ve çalma.
 * <ul>
 *   <li><b>Ses</b> türü normal bildirim gibidir: bildirim akışı ({@link AudioAttributes#USAGE_NOTIFICATION}), BİR KEZ,
 *       en çok {@link #KISA_MS}; son {@link #SONME_MS} yumuşak söner. Çalmadan hemen önce {@link #bildirimKarari} ile
 *       zil modu, Rahatsız Etmeyin ve görüşme denetlenir (uygulama sesi kendisi çaldığı için).</li>
 *   <li><b>Alarm</b> türü (AlarmServisi) alarm akışından ({@link AudioAttributes#USAGE_ALARM}) döngüde çalar.</li>
 *   <li>Ayarlardaki ön dinleme en çok {@link #KISA_MS}; Alarm seçiliyse alarm, değilse bildirim akışından.</li>
 * </ul>
 * Gömülü ses dosyası yoktur.
 */
final class Sesler {
    private Sesler() {}

    private static final String TAG = "EzanSes";
    /** Ses türü ve bildirim ön dinlemesi en çok bu kadar sürer; son {@link #SONME_MS} yumuşak sönme. */
    static final long KISA_MS = 2_000, SONME_MS = 350;
    /** Alarm modu ön dinlemesi en çok bu kadar sürer. */
    static final long ON_DINLEME_ALARM_MS = 5_000;
    private static final long TITRESIM_MS = 250;

    static final String OZEL_ONEK = "ozel:";
    static final int OZEL_EN_COK = 30;
    static final long OZEL_EN_BUYUK_BAYT = 10L * 1024 * 1024;
    private static int ozelSayac;

    static AudioAttributes alarmAkisi() {
        return akis(true);
    }

    /** alarm → USAGE_ALARM (alarm ses seviyesi); değilse USAGE_NOTIFICATION (bildirim ses seviyesi). */
    static AudioAttributes akis(boolean alarm) {
        return new AudioAttributes.Builder()
                .setUsage(alarm ? AudioAttributes.USAGE_ALARM : AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build();
    }

    // ---------------------------------------------------------------- "Bildirim gibi" kararı (Ses / Titreşim türü)

    /** Ses/Titreşim türünde o an ne yapılacağı. */
    static final int KARAR_HIC = 0, KARAR_SES = 1, KARAR_TITRESIM = 2;

    /**
     * Normal bildirimin uyduğu kurallar: Rahatsız Etmeyin açıksa hiçbir şey; zil modu Sessiz → hiçbir şey;
     * Titreşim → ses yerine titreşim; görüşme sürerken ses yok (titreşim kalır).
     *
     * @param istenen {@link Ayar#SES_SES} ya da {@link Ayar#SES_TITRESIM}
     */
    static int bildirimKarari(Context c, String istenen) {
        boolean ses = Ayar.SES_SES.equals(istenen);
        if (!ses && !Ayar.SES_TITRESIM.equals(istenen)) return KARAR_HIC;
        int f = c.getSystemService(NotificationManager.class).getCurrentInterruptionFilter();
        if (f != NotificationManager.INTERRUPTION_FILTER_ALL && f != NotificationManager.INTERRUPTION_FILTER_UNKNOWN) {
            return KARAR_HIC;
        }
        AudioManager am = c.getSystemService(AudioManager.class);
        int zil = am.getRingerMode();
        if (zil == AudioManager.RINGER_MODE_SILENT) return KARAR_HIC;
        if (zil == AudioManager.RINGER_MODE_VIBRATE || !ses) return KARAR_TITRESIM;
        return gorusmede(am) ? KARAR_TITRESIM : KARAR_SES;
    }

    static boolean gorusmede(AudioManager am) {
        int m = am.getMode();
        return m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION
                || m == AudioManager.MODE_RINGTONE;
    }

    /** Kısa tek titreşim (bildirim titreşimi gibi). */
    static void titret(Context c) {
        Vibrator v = c.getSystemService(Vibrator.class);
        if (v == null || !v.hasVibrator()) return;
        v.vibrate(VibrationEffect.createOneShot(TITRESIM_MS, VibrationEffect.DEFAULT_AMPLITUDE), akis(false));
        if (BuildConfig.DEBUG) Log.i(TAG, "Kısa titreşim");
    }

    // ---------------------------------------------------------------- Özel ses deposu (uygulama içi kopya)

    private static final class OzelSes {
        final String id, ad, dosya;
        OzelSes(String id, String ad, String dosya) { this.id = id; this.ad = ad; this.dosya = dosya; }
    }

    private static File ozelDizin(Context c) {
        return new File(c.getFilesDir(), "sesler");
    }

    private static List<OzelSes> ozelListeOku(Context c) {
        List<OzelSes> l = new ArrayList<>();
        File f = new File(ozelDizin(c), "liste.json");
        if (!f.isFile()) return l;
        try (FileInputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = in.read(buf)) > 0) b.write(buf, 0, n);
            JSONArray arr = new JSONArray(new String(b.toByteArray(), StandardCharsets.UTF_8));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject m = arr.optJSONObject(i);
                if (m == null) continue;
                String id = m.optString("id", null), ad = m.optString("ad", null), dosya = m.optString("dosya", null);
                if (id != null && ad != null && dosya != null) l.add(new OzelSes(id, ad, dosya));
            }
        } catch (IOException | JSONException e) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Özel ses listesi okunamadı", e);
        }
        return l;
    }

    private static void ozelListeYaz(Context c, List<OzelSes> l) throws IOException {
        File dir = ozelDizin(c);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Dizin oluşturulamadı");
        JsonYazici j = new JsonYazici().dizi();
        for (OzelSes o : l) {
            j.nesne().a("id", o.id).a("ad", o.ad).a("dosya", o.dosya).nesneBitir();
        }
        j.diziBitir();
        File tmp = new File(dir, "liste.json.tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) {
            out.write(j.toString().getBytes(StandardCharsets.UTF_8));
        }
        File hedef = new File(dir, "liste.json");
        if (!tmp.renameTo(hedef)) {
            if (hedef.exists() && !hedef.delete()) throw new IOException("Eski liste silinemedi");
            if (!tmp.renameTo(hedef)) throw new IOException("Liste taşınamadı");
        }
    }

    private static String ozelHata(String mesaj) {
        return new JsonYazici().nesne().a("ok", false).a("hata", mesaj).nesneBitir().toString();
    }

    /** Kullanıcının seçtiği ses dosyasını uygulama içine kopyalar ve doğrular. Sonuç JSON. */
    static synchronized String ozelEkle(Context c, Uri kaynak) {
        Context ac = c.getApplicationContext();
        List<OzelSes> mevcut = ozelListeOku(ac);
        if (mevcut.size() >= OZEL_EN_COK) {
            return ozelHata("En fazla " + OZEL_EN_COK + " özel ses eklenebilir.");
        }
        String hamAd = null;
        long boyut = -1;
        try (Cursor cur = ac.getContentResolver().query(kaynak,
                new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int iAd = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int iBoyut = cur.getColumnIndex(OpenableColumns.SIZE);
                if (iAd >= 0) hamAd = cur.getString(iAd);
                if (iBoyut >= 0 && !cur.isNull(iBoyut)) boyut = cur.getLong(iBoyut);
            }
        } catch (RuntimeException e) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Dosya bilgisi okunamadı", e);
        }
        if (boyut > OZEL_EN_BUYUK_BAYT) {
            return ozelHata("Dosya çok büyük (en fazla 10 MB).");
        }

        String uzanti = "audio";
        String ad = hamAd == null ? "" : hamAd.trim();
        int nokta = ad.lastIndexOf('.');
        if (nokta > 0 && nokta < ad.length() - 1) {
            String u = ad.substring(nokta + 1).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            if (!u.isEmpty() && u.length() <= 8) uzanti = u;
            ad = ad.substring(0, nokta).trim();
        }
        if (ad.length() > 60) ad = ad.substring(0, 60).trim();
        if (ad.isEmpty()) ad = "Özel ses";

        File dir = ozelDizin(ac);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return ozelHata("Ses klasörü oluşturulamadı.");
        }
        String id = "s" + System.currentTimeMillis() + "_" + (++ozelSayac);
        File gecici = new File(dir, id + ".tmp");
        try (InputStream in = ac.getContentResolver().openInputStream(kaynak)) {
            if (in == null) return ozelHata("Dosya açılamadı.");
            try (FileOutputStream out = new FileOutputStream(gecici)) {
                byte[] buf = new byte[8192];
                long toplam = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    toplam += n;
                    if (toplam > OZEL_EN_BUYUK_BAYT) {
                        gecici.delete();
                        return ozelHata("Dosya çok büyük (en fazla 10 MB).");
                    }
                    out.write(buf, 0, n);
                }
            }
        } catch (IOException | SecurityException e) {
            gecici.delete();
            return ozelHata("Dosya okunamadı: " + e.getMessage());
        }

        MediaPlayer test = new MediaPlayer();
        try {
            test.setDataSource(gecici.getAbsolutePath());
            test.prepare();
        } catch (Exception e) {
            gecici.delete();
            return ozelHata("Bu dosya geçerli bir ses dosyası değil.");
        } finally {
            test.release();
        }

        String dosyaAdi = id + "." + uzanti;
        File hedef = new File(dir, dosyaAdi);
        if (!gecici.renameTo(hedef)) {
            gecici.delete();
            return ozelHata("Ses dosyası kaydedilemedi.");
        }
        mevcut.add(new OzelSes(id, ad, dosyaAdi));
        try {
            ozelListeYaz(ac, mevcut);
        } catch (IOException e) {
            hedef.delete();
            return ozelHata("Ses listesi güncellenemedi.");
        }
        if (BuildConfig.DEBUG) Log.i(TAG, "Özel ses eklendi: " + id + " (" + ad + ")");
        return new JsonYazici().nesne().a("ok", true).a("uri", OZEL_ONEK + id).a("ad", ad).nesneBitir().toString();
    }

    /** Eklenen özel sesi siler; bu sesi kullanan vakit ayarlarını da temizler. */
    static synchronized boolean ozelSil(Context c, String uri) {
        if (uri == null || !uri.startsWith(OZEL_ONEK)) return false;
        Context ac = c.getApplicationContext();
        String id = uri.substring(OZEL_ONEK.length());
        List<OzelSes> l = ozelListeOku(ac);
        OzelSes bulunan = null;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id.equals(id)) {
                bulunan = l.remove(i);
                break;
            }
        }
        if (bulunan == null) return false;
        new File(ozelDizin(ac), bulunan.dosya).delete();
        try {
            ozelListeYaz(ac, l);
        } catch (IOException e) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Özel ses listesi yazılamadı", e);
        }
        SharedPreferences p = Ayar.p(ac);
        SharedPreferences.Editor ed = p.edit();
        boolean degisti = false;
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            if (uri.equals(e.getValue()) && (e.getKey().startsWith(Ayar.SES_URI_ON)
                    || e.getKey().startsWith(Ayar.ALARM_URI_ON))) {
                ed.remove(e.getKey());
                degisti = true;
            }
        }
        if (degisti) ed.apply();
        if (uri.equals(dinlenenUri)) dinlemeyiDurdur();
        if (BuildConfig.DEBUG) Log.i(TAG, "Özel ses silindi: " + uri);
        return true;
    }

    private static OzelSes ozelBul(Context c, String uri) {
        if (uri == null || !uri.startsWith(OZEL_ONEK)) return null;
        String id = uri.substring(OZEL_ONEK.length());
        for (OzelSes o : ozelListeOku(c.getApplicationContext())) if (o.id.equals(id)) return o;
        return null;
    }

    static File ozelDosya(Context c, String uri) {
        OzelSes o = ozelBul(c, uri);
        if (o == null) return null;
        File f = new File(ozelDizin(c.getApplicationContext()), o.dosya);
        return f.isFile() ? f : null;
    }

    static String ozelAd(Context c, String uri) {
        OzelSes o = ozelBul(c, uri);
        return o == null ? "" : o.ad;
    }

    // ---------------------------------------------------------------- Ses dosyası seçimi

    /** Sistem sesleri süreç boyunca önbellekte; her öğe {uri, ad}. */
    private static volatile List<String[]> onbBildirim, onbAlarm, onbZil;
    private static volatile Set<String> bildirimUriKumesi;

    private static List<String[]> sistemOku(Context c, int tur) {
        List<String[]> l = new ArrayList<>();
        Cursor cur = null;
        try {
            RingtoneManager rm = new RingtoneManager(c);
            rm.setType(tur);
            cur = rm.getCursor();
            while (cur != null && cur.moveToNext()) {
                Uri u = rm.getRingtoneUri(cur.getPosition());
                String us = u == null ? null : u.toString();
                if (us == null || us.length() > 200) continue;
                String a = cur.getString(RingtoneManager.TITLE_COLUMN_INDEX);
                l.add(new String[] {us, a == null ? "" : a});
            }
        } catch (RuntimeException e) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Ses listesi okunamadı: " + tur, e);
        } finally {
            if (cur != null) cur.close();
        }
        return l;
    }

    private static List<String[]> bildirimSesleri(Context c) {
        List<String[]> l = onbBildirim;
        if (l == null) {
            l = sistemOku(c.getApplicationContext(), RingtoneManager.TYPE_NOTIFICATION);
            Set<String> s = new HashSet<>();
            for (String[] x : l) s.add(x[0]);
            bildirimUriKumesi = s;
            onbBildirim = l;
        }
        return l;
    }

    private static List<String[]> alarmSesleri(Context c) {
        List<String[]> l = onbAlarm;
        if (l == null) onbAlarm = l = sistemOku(c.getApplicationContext(), RingtoneManager.TYPE_ALARM);
        return l;
    }

    private static List<String[]> zilSesleri(Context c) {
        List<String[]> l = onbZil;
        if (l == null) onbZil = l = sistemOku(c.getApplicationContext(), RingtoneManager.TYPE_RINGTONE);
        return l;
    }

    /** Ses modunda seçilebilecek bir ses mi (varsayılan, özel ses veya sistem bildirim sesi)? */
    static boolean bildirimSesiMi(Context c, String uri) {
        if (uri == null || uri.isEmpty() || uri.startsWith(OZEL_ONEK)) return true;
        bildirimSesleri(c);
        Set<String> s = bildirimUriKumesi;
        return s != null && s.contains(uri);
    }

    private static int[] turler(boolean alarm) {
        return alarm
                ? new int[] {RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE, RingtoneManager.TYPE_NOTIFICATION}
                : new int[] {RingtoneManager.TYPE_NOTIFICATION, RingtoneManager.TYPE_ALARM, RingtoneManager.TYPE_RINGTONE};
    }

    /** Sistemin varsayılan sesinin gerçek URI'si ({@code alarm} ise önce alarm, değilse önce bildirim). */
    static Uri varsayilan(Context c, boolean alarm) {
        for (int t : turler(alarm)) {
            try {
                Uri u = RingtoneManager.getActualDefaultRingtoneUri(c, t);
                if (u != null) return u;
            } catch (RuntimeException e) {
                if (BuildConfig.DEBUG) Log.w(TAG, "Varsayılan ses okunamadı: " + t, e);
            }
        }
        return null;
    }

    /** Çalınacak sistem URI adayları sırayla: seçilen (varsa), varsayılan, sonra ayar kısayolları. */
    static List<Uri> adaylar(Context c, String secilen, boolean alarm) {
        List<Uri> l = new ArrayList<>();
        if (secilen != null && !secilen.startsWith(OZEL_ONEK)) {
            if (alarm || bildirimSesiMi(c, secilen)) {
                try {
                    l.add(Uri.parse(secilen));
                } catch (RuntimeException e) {
                    // bozuk kayıt: varsayılana düşülür
                }
            }
        }
        Uri v = varsayilan(c, alarm);
        if (v != null) l.add(v);
        for (int t : turler(alarm)) l.add(RingtoneManager.getDefaultUri(t));
        return l;
    }

    private static MediaPlayer mpKur(Context c, String yol, Uri uri, boolean dongu, boolean alarm) {
        MediaPlayer m = new MediaPlayer();
        try {
            m.setAudioAttributes(akis(alarm));
            if (yol != null) m.setDataSource(yol);
            else m.setDataSource(c, uri);
            m.setLooping(dongu);
            m.prepare();
            if (BuildConfig.DEBUG) Log.i(TAG, "Çalınacak ses: " + (yol != null ? yol : uri) + (alarm ? " (alarm akışı)" : " (bildirim akışı)"));
            return m;
        } catch (Exception e) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Ses çalınamadı: " + (yol != null ? yol : uri) + " (" + e + ")");
            m.release();
            return null;
        }
    }

    /**
     * Adaylardan ilk çalınabileni hazırlanmış bir {@link MediaPlayer} olarak döndürür; hiçbiri hazırlanamazsa null.
     */
    static MediaPlayer hazirla(Context c, String secilen, boolean dongu, boolean alarm) {
        if (secilen != null && secilen.startsWith(OZEL_ONEK)) {
            File f = ozelDosya(c, secilen);
            if (f != null) {
                MediaPlayer m = mpKur(c, f.getAbsolutePath(), null, dongu, alarm);
                if (m != null) return m;
            }
        }
        for (Uri u : adaylar(c, secilen, alarm)) {
            MediaPlayer m = mpKur(c, null, u, dongu, alarm);
            if (m != null) return m;
        }
        return null;
    }

    /**
     * Sesin görünen adı; okunamazsa "". Önce RingtoneManager URI'sindeki "title" parametresi, sonra MediaStore başlığı
     * ({@link Ringtone} nesnesi kurulmaz: her biri boşta bir oynatıcı açıyor).
     */
    static String ad(Context c, Uri u) {
        if (u == null) return "";
        try {
            if (RingtoneManager.isDefault(u)) u = RingtoneManager.getActualDefaultRingtoneUri(c,
                    RingtoneManager.getDefaultType(u));
            if (u == null) return "";
            String t = u.getQueryParameter("title");
            if (t != null && !t.isEmpty()) return t;
            try (Cursor cur = c.getContentResolver().query(u,
                    new String[] {android.provider.MediaStore.MediaColumns.TITLE}, null, null, null)) {
                if (cur != null && cur.moveToFirst()) {
                    t = cur.getString(0);
                    if (t != null) return t;
                }
            }
        } catch (RuntimeException e) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Ses adı okunamadı: " + u + " (" + e + ")");
        }
        return "";
    }

    /** Ayarlarda gösterilecek ad: seçili sesin adı ya da "Varsayılan". */
    static String seciliAd(Context c, String secilen, boolean alarm) {
        String varsayilanAd = Dil.t(c, 75);
        if (secilen == null || secilen.isEmpty()) return varsayilanAd;
        if (secilen.startsWith(OZEL_ONEK)) {
            String a = ozelAd(c, secilen);
            return a.isEmpty() ? varsayilanAd : a;
        }
        if (!alarm && !bildirimSesiMi(c, secilen)) return varsayilanAd;
        String a = ad(c, Uri.parse(secilen));
        return a.isEmpty() ? varsayilanAd : a;
    }

    /**
     * {"varsayilan":"<ad>","ozel":[{"uri","ad"}],"gruplar":[{"ad","sesler":[{"uri","ad"}]}]}.
     * Ses modunda (alarm=false) yalnız Bildirim sesleri ve eklenen sesler döner (Alarm ve Zil gizlenir).
     */
    static String listeJson(Context c, boolean alarm) {
        JsonYazici j = new JsonYazici().nesne();
        j.a("varsayilan", ad(c, varsayilan(c, alarm)));
        j.ad("ozel").dizi();
        for (OzelSes o : ozelListeOku(c.getApplicationContext())) {
            j.nesne().a("uri", OZEL_ONEK + o.id).a("ad", o.ad).nesneBitir();
        }
        j.diziBitir();

        j.ad("gruplar").dizi();
        Set<String> gorulen = new HashSet<>();
        if (alarm) {
            grupYaz(j, Dil.t(c, 74), alarmSesleri(c), gorulen);
            grupYaz(j, Dil.t(c, 74), zilSesleri(c), gorulen);
            grupYaz(j, Dil.t(c, 69), bildirimSesleri(c), gorulen);
        } else {
            grupYaz(j, Dil.t(c, 69), bildirimSesleri(c), gorulen);
        }
        j.diziBitir();
        return j.nesneBitir().toString();
    }

    private static void grupYaz(JsonYazici j, String ad, List<String[]> sesler, Set<String> gorulen) {
        j.nesne().a("ad", ad).ad("sesler").dizi();
        for (String[] s : sesler) {
            if (!gorulen.add(s[0])) continue;
            j.nesne().a("uri", s[0]).a("ad", s[1]).nesneBitir();
        }
        j.diziBitir().nesneBitir();
    }

    // ---------------------------------------------------------------- Kısa çalma: Ses türü ve ön dinleme

    private static final Handler ANA = new Handler(Looper.getMainLooper());
    /** Çalan kısa ses (uyarı ya da ön dinleme); yoksa null. Erişim {@code Sesler.class} kilidiyle. */
    @android.annotation.SuppressLint("StaticFieldLeak") // Kisa.c her zaman uygulama bağlamı (uyariSesi, dinle)
    private static Kisa kisa;

    /** Tek kısa çalış: bir kez, en çok {@code sureMs}, sonda sönme; bitince oynatıcı ve ses odağı bırakılır. */
    private static final class Kisa implements Runnable, MediaPlayer.OnCompletionListener {
        final MediaPlayer m;
        final Context c;
        final String ad;
        final long sureMs;
        final Runnable bitti;
        final CountDownLatch bitis = new CountDownLatch(1);
        final AudioFocusRequest odak;
        final long baslangic = SystemClock.uptimeMillis();
        boolean bitmis;

        Kisa(Context c, MediaPlayer m, boolean alarm, long sureMs, String ad, Runnable bitti) {
            this.c = c;
            this.m = m;
            this.ad = ad;
            this.sureMs = sureMs;
            this.bitti = bitti;
            odak = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(akis(alarm)).build();
        }

        @Override
        public void run() {
            long kalan = baslangic + sureMs - SystemClock.uptimeMillis();
            if (kalan <= 0) {
                bitir(BuildConfig.DEBUG ? (sureMs / 1000) + " sn doldu" : "");
                return;
            }
            float v = Math.min(1f, kalan / (float) SONME_MS);
            try {
                m.setVolume(v * v, v * v);
            } catch (IllegalStateException e) {
                return;
            }
            ANA.postDelayed(this, 40);
        }

        @Override
        public void onCompletion(MediaPlayer mp) {
            bitir(BuildConfig.DEBUG ? "kendiliğinden bitti" : "");
        }

        void basla() {
            c.getSystemService(AudioManager.class).requestAudioFocus(odak);
            m.setOnCompletionListener(this);
            m.start();
            if (BuildConfig.DEBUG) Log.i(TAG, ad + " başladı");
            ANA.postDelayed(this, Math.max(0, sureMs - SONME_MS));
        }

        /** Herhangi bir iş parçacığından; bir kez etkili. */
        void bitir(String neden) {
            synchronized (Sesler.class) {
                if (bitmis) return;
                bitmis = true;
                if (kisa == this) kisa = null;
            }
            ANA.removeCallbacks(this);
            try {
                m.stop();
            } catch (IllegalStateException e) {
                // zaten durmuş
            }
            m.release();
            c.getSystemService(AudioManager.class).abandonAudioFocusRequest(odak);
            if (BuildConfig.DEBUG) Log.i(TAG, ad + " durdu: " + neden + " (" + (SystemClock.uptimeMillis() - baslangic) + " ms)");
            bitis.countDown();
            if (bitti != null) ANA.post(bitti);
        }
    }

    private static void kisaBaslat(Context c, String secilen, boolean alarm, long sureMs, String ad, Runnable bitti) {
        kisaDurdur(BuildConfig.DEBUG ? "yenisi başladı" : "");
        MediaPlayer m = hazirla(c, secilen, false, alarm);
        if (m == null) {
            if (BuildConfig.DEBUG) Log.w(TAG, "Hiçbir ses çalınamadı");
            if (bitti != null) ANA.post(bitti);
            return;
        }
        Kisa k = new Kisa(c, m, alarm, sureMs, ad, bitti);
        synchronized (Sesler.class) {
            kisa = k;
        }
        k.basla();
    }

    /** Kısa sesi (uyarı ya da ön dinleme) hemen keser; çalan yoksa bir şey yapmaz. */
    static void kisaDurdur(String neden) {
        Kisa k;
        synchronized (Sesler.class) {
            k = kisa;
        }
        if (k != null) k.bitir(neden);
    }

    /**
     * Ses türü uyarı: seçilen ses bildirim akışında bir kez (en çok 2 sn). Çağıran (planlayıcının iş parçacığı)
     * yayını {@link #kisaBekle} ile bitene kadar açık tutar; böylece süreç ses bitmeden sonlandırılmaz.
     */
    static void uyariSesi(Context c, String secilen) {
        kisaBaslat(c.getApplicationContext(), secilen, false, KISA_MS, BuildConfig.DEBUG ? "Uyarı sesi" : "", null);
    }

    /** Çalan kısa ses bitene kadar (en çok {@code enCokMs}) bekler. Ana iş parçacığından çağrılmaz. */
    static void kisaBekle(long enCokMs) {
        Kisa k;
        synchronized (Sesler.class) {
            k = kisa;
        }
        if (k == null) return;
        try {
            k.bitis.await(enCokMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---------------------------------------------------------------- Ön dinleme (Ayarlar; ana iş parçacığı)

    /** Çalan ön dinlemenin kimliği (yoksa null); yeni dinleme eskisinin "bitti"sini yanlışlıkla temizlemesin diye. */
    private static volatile Object dinlenen;
    private static volatile String dinlenenUri;

    /**
     * {@code uri} ("" = varsayılan ses) ön dinleme: Alarm ise en çok 5 sn alarm akışından, değilse en çok 2 sn
     * bildirim akışından. Çalan varsa önce durur. Bitince/durunca {@code bitti}.
     */
    static void dinle(Context c, String uri, boolean alarm, Runnable bitti) {
        Context ac = c.getApplicationContext();
        dinlemeyiDurdur();
        Object bu = new Object();
        dinlenen = bu;
        dinlenenUri = uri;
        long sure = alarm ? ON_DINLEME_ALARM_MS : KISA_MS;
        kisaBaslat(ac, uri == null || uri.isEmpty() ? null : uri, alarm, sure,
                BuildConfig.DEBUG ? "Ön dinleme (" + (alarm ? "alarm" : "bildirim") + " akışı)" : "", () -> {
                    if (dinlenen == bu) {
                        dinlenen = null;
                        dinlenenUri = null;
                    }
                    if (bitti != null) bitti.run();
                });
    }

    /** Ön dinlemeyi keser (sayfadan çıkınca, uygulama arka plana geçince). Çalan yoksa bir şey yapmaz. */
    static void dinlemeyiDurdur() {
        if (dinlenen != null) {
            dinlenen = null;
            dinlenenUri = null;
            kisaDurdur(BuildConfig.DEBUG ? "ön dinleme kapatıldı" : "");
        }
    }

    static boolean dinleniyor() {
        return dinlenen != null;
    }
}
